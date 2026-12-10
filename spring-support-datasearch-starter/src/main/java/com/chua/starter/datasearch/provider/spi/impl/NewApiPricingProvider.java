package com.chua.starter.datasearch.provider.spi.impl;

import com.chua.starter.datasearch.provider.model.ProviderPricingRefresh;
import com.chua.starter.datasearch.provider.model.ProviderPricingRule;
import com.chua.starter.datasearch.provider.spi.ProviderPricingProvider;
import com.chua.starter.datasearch.provider.support.NewApiPricingSource;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * new-api / one-api 系中转站的定价实现。
 *
 * <p>这类站点没有 models.dev 公开目录，价格只存在于站点自己的 {@code /api/pricing}
 * （倍率口径，需按 {@code quota_per_unit} 换算成美元，见 {@link NewApiPricingSource}）。
 * 因此本实现的 {@link #query} 恒为空列表——<b>不产出静态规则</b>，价格只在
 * 「同步价格」时实时抓取；{@link #refresh} 先按站点指纹认人，认不出就返回
 * {@code unsupported}，把机会让给其它实现。</p>
 *
 * <p>站点指纹：{@code /api/status} 返回 {@code success=true} 且带 {@code data.version}。
 * 指纹按 host 缓存 5 分钟，避免一次同步里重复探测。</p>
 *
 * @author CH
 * @since 4.0.0.63
 */
@Slf4j
public class NewApiPricingProvider implements ProviderPricingProvider {

    /**
     * 站点信息端点
     */
    private static final String STATUS_PATH = "/api/status";

    /**
     * 指纹缓存有效期
     */
    private static final long FINGERPRINT_TTL_MILLIS = 5 * 60 * 1000L;

    /**
     * host → 是否 new-api 站点 + 探测时间
     */
    private static final Map<String, long[]> FINGERPRINTS = new ConcurrentHashMap<>();

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Override
    public String name() {
        return "new-api";
    }

    /**
     * 是否归本实现处理：平台名直接命中，或站点指纹是 new-api。
     *
     * @param platform 平台类型
     * @param baseUrl  上游基础地址
     * @return 能处理时为 true
     */
    @Override
    public boolean supports(String platform, String baseUrl) {
        String id = platform == null ? "" : platform.trim().toLowerCase(Locale.ROOT);
        if ("newapi".equals(id) || "new-api".equals(id) || "oneapi".equals(id) || "one-api".equals(id)) {
            return true;
        }
        return isNewApiGateway(baseUrl);
    }

    /**
     * 静态规则恒为空：new-api 的价格是每站一份的倍率表，没有跨站通用规则。
     *
     * @param platform 平台类型
     * @param baseUrl  上游基础地址
     * @return 空列表
     */
    @Override
    public List<ProviderPricingRule> query(String platform, String baseUrl) {
        return Collections.emptyList();
    }

    /**
     * 实时抓取站点价目表。
     *
     * @param platform 平台类型
     * @param baseUrl  上游基础地址
     * @return 刷新结果；不是 new-api 站点时返回 unsupported
     */
    @Override
    public ProviderPricingRefresh refresh(String platform, String baseUrl) {
        if (!supports(platform, baseUrl)) {
            return ProviderPricingRefresh.unsupported();
        }
        return NewApiPricingSource.fetch(baseUrl);
    }

    /**
     * 站点是否是 new-api / one-api 系（带 5 分钟缓存）。
     *
     * @param baseUrl 上游基础地址
     * @return 命中为 true
     */
    private static boolean isNewApiGateway(String baseUrl) {
        String host = hostOf(baseUrl);
        if (host == null || host.isBlank()) {
            return false;
        }
        long[] cached = FINGERPRINTS.get(host);
        long now = System.currentTimeMillis();
        if (cached != null && now - cached[0] < FINGERPRINT_TTL_MILLIS) {
            return cached[1] == 1L;
        }
        boolean hit = probe(baseUrl);
        FINGERPRINTS.put(host, new long[]{now, hit ? 1L : 0L});
        return hit;
    }

    /**
     * 探一次 {@code /api/status} 判断是否 new-api 系。
     *
     * @param baseUrl 上游基础地址
     * @return 命中为 true
     */
    private static boolean probe(String baseUrl) {
        String base = stripApi(baseUrl);
        if (base == null || base.isBlank()) {
            return false;
        }
        try {
            HttpClient client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(5))
                    .followRedirects(HttpClient.Redirect.NORMAL)
                    .build();
            HttpRequest request = HttpRequest.newBuilder(URI.create(base + STATUS_PATH))
                    .timeout(Duration.ofSeconds(8))
                    .header("Accept", "application/json")
                    .GET()
                    .build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                return false;
            }
            JsonNode root = MAPPER.readTree(response.body());
            return root.path("success").asBoolean(false) && root.path("data").has("version");
        } catch (Exception e) {
            log.debug("[new-api-pricing] 站点指纹探测失败 base={} cause={}", base, e.getMessage());
            return false;
        }
    }

    /**
     * 剥掉地址上的接口后缀。
     *
     * @param url 地址
     * @return 站点根地址
     */
    private static String stripApi(String url) {
        if (url == null || url.isBlank()) {
            return null;
        }
        String text = url.trim();
        while (text.endsWith("/")) {
            text = text.substring(0, text.length() - 1);
        }
        for (String suffix : new String[]{"/api", "/v1"}) {
            if (text.toLowerCase(Locale.ROOT).endsWith(suffix)) {
                return text.substring(0, text.length() - suffix.length());
            }
        }
        return text;
    }

    /**
     * 取主机名。
     *
     * @param url 地址
     * @return 小写主机名；非法为 null
     */
    private static String hostOf(String url) {
        if (url == null || url.isBlank()) {
            return null;
        }
        try {
            String host = URI.create(url.trim()).getHost();
            return host == null ? null : host.toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}

package com.chua.starter.account.channel.service;

import com.chua.common.support.utils.StringUtils;
import com.chua.starter.account.channel.store.SysAccountChannel;
import com.chua.starter.account.channel.support.AccountChannelModelInput;
import com.chua.starter.datasearch.credit.spi.CreditQueryProvider;
import com.chua.starter.datasearch.credit.spi.impl.HostCreditQueryProvider;
import com.chua.starter.datasearch.credit.support.CreditQueries;
import com.chua.starter.datasearch.provider.support.ProviderRegistries;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Service;

/**
 * 渠道余额实现选择、登录入口与网关指纹识别。
 * <p>渠道候选顺序、官方站点规则和代理客户端缓存由账号模块统一维护。</p>
 * @author CH
 */
@Service
public class AccountChannelCreditProviderService {
    private final ObjectMapper objectMapper;

    /** @param objectMapper 解析站点指纹响应 */
    public AccountChannelCreditProviderService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * 拉取模型列表使用的 HTTP 客户端（连接池复用）
     */
    private final HttpClient upstreamHttpClient = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    /**
     * 有官方余额口径的厂商（Bearer 类），由 {@code HostCreditQueryProvider} 自述，
     * 避免两处清单各改各的。
     */
    private static final Set<String> CREDIT_HOST_BRANDS = HostCreditQueryProvider.bearerBrands();

    /**
     * 自定义供应商的网关指纹缓存：站点根地址 → 认出的中转网关（空列表 = 未认出）。
     *
     * <p>指纹探测要发真实请求，结论按站点缓存一段时间，避免每次查余额都白探一轮；
     * 站点换软件（罕见）最迟一个有效期后自动纠正。</p>
     */
    private final ConcurrentHashMap<String, RelayFingerprint> relayFingerprints = new ConcurrentHashMap<>();

    /**
     * 网关指纹缓存有效期（毫秒）：认出与未认出都缓存，到期重探
     */
    private static final long RELAY_FINGERPRINT_TTL_MILLIS = 10L * 60 * 1000;

    /**
     * 网关指纹探测超时：比余额查询短，站点无响应时尽快放弃、回落通用探测
     */
    private static final Duration RELAY_PROBE_TIMEOUT = Duration.ofSeconds(6);

    /**
     * 站点根地址可能带的接口前缀（长前缀优先）
     */
    private static final String[] RELAY_API_PREFIXES = {"/api/usage", "/api/v1", "/v1", "/api"};

    /**
     * 所有已注册的 对话客户端 列表
     */
    private final Map<String, HttpClient> proxyHttpClients = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * 找供应商的「账号登录」入口页。
     *
     * <p>优先级：页面显式配置（extra.credit_login_url）→ 候选余额实现里第一个
     * 给出登录页的（如 Agnes / DeepSeek / sub2api，其中 sub2api 按站点地址推出登录页）。</p>
     *
     * @param entity 供应商
     * @param extra  供应商扩展配置
     * @return 登录页地址；没有支持账号登录的实现为 null
     */
    public String findLoginUrl(SysAccountChannel entity, Map<String, Object> extra) {
        String explicit = str(extra, "credit_login_url");
        if (explicit != null) {
            // 只配登录页、没配任何截获钩子且候选链里也没有可登录 SPI 时，登录打开后
            // 必然截获不到令牌：不把它当作可用入口，避免页面出现点了必失败的「登录」
            return hasCaptureHook(extra) || loginSpiFor(entity, extra) != null ? explicit : null;
        }
        for (String kind : candidateKinds(entity, extra)) {
            CreditQueryProvider provider = CreditQueries.find(kind);
            if (provider != null && provider.loginPageUrl(entity.getBaseUrl()) != null) {
                return provider.loginPageUrl(entity.getBaseUrl());
            }
        }
        return null;
    }

    /**
     * 是否显式配置了令牌截获钩子（响应地址特征 / Cookie / localStorage 任一）。
     *
     * <p>与登录执行服务 {@code LoginHooks.hasCaptureHook()} 同口径：只有登录页而没有
     * 截获钩子时无法从门户会话里读到令牌。</p>
     *
     * @param extra 供应商扩展配置
     * @return 配了至少一个截获钩子为 true
     */
    private boolean hasCaptureHook(Map<String, Object> extra) {
        return str(extra, "credit_capture_pattern") != null
                || str(extra, "credit_cookie_name") != null
                || str(extra, "credit_storage_key") != null;
    }

    /**
     * 找供应商「账号登录」对应的余额 SPI 实现。
     *
     * <p>与 {@link #findLoginUrl} 同一套优先级：候选链里第一个给出登录页的实现；
     * 执行自动登录时用它读取截获钩子（地址特征 / 令牌 JSON 路径 / Cookie /
     * localStorage 键）。</p>
     *
     * @param entity 供应商
     * @param extra  供应商扩展配置
     * @return 余额 SPI 实现；候选里没有可登录实现时为 null
     */
    public CreditQueryProvider loginSpiFor(SysAccountChannel entity, Map<String, Object> extra) {
        for (String kind : candidateKinds(entity, extra)) {
            CreditQueryProvider provider = CreditQueries.find(kind);
            if (provider != null && provider.loginPageUrl(entity.getBaseUrl()) != null) {
                return provider;
            }
        }
        return null;
    }

    /**
     * 读取显式配置的余额实现（extra.credit_kind）。
     *
     * <p>「自动」在表单里是删除键；历史上若已存成字面量 auto，按未配置处理。</p>
     *
     * @param extra 供应商扩展配置
     * @return 实现标识；未配置或「自动」时为 null
     */
    public String explicitCreditKind(Map<String, Object> extra) {
        String kind = str(extra, "credit_kind");
        if (kind == null || "auto".equalsIgnoreCase(kind.trim())) {
            return null;
        }
        return kind.trim();
    }

    /**
     * 余额实现的候选链（显式口径优先，其次按厂商与地址自动回落）。
     *
     * <p>也是页面「已尝试」链路的唯一来源：查不到余额时把它显示出来，
     * 用户就能判断该换哪条口径（或该去配 credit_url + 表达式）。</p>
     *
     * @param entity 供应商
     * @param extra  供应商扩展配置
     * @return 实现标识（按尝试顺序）
     */
    public List<String> candidateKinds(SysAccountChannel entity, Map<String, Object> extra) {
        String kind = explicitCreditKind(extra);
        if (ProviderCreditLoginService.KIND.equals(kind)) {
            // 「账号密码登录」是令牌来源而非查询实现：真正发请求的是自动链里
            // 给出登录页的实现（如 DeepSeek / 书生 / sub2api），按它收窄候选链；
            // 没有可登录实现时保留完整自动链，让「已尝试」链路如实展示失败原因
            List<String> auto = autoCandidateKinds(entity, extra);
            List<String> loginKinds = new ArrayList<>(2);
            for (String candidate : auto) {
                CreditQueryProvider provider = CreditQueries.find(candidate);
                if (provider != null && provider.loginPageUrl(entity.getBaseUrl()) != null) {
                    loginKinds.add(candidate);
                }
            }
            List<String> chain = loginKinds.isEmpty() ? auto : loginKinds;
            // 显式配了 credit_url / credit_mapping 的（含登记表没收录、没有可登录
            // SPI 的任意上游）把 custom 追加到链尾：CDP 登录截获的令牌 + 显式地址
            // 与字段映射，就是这类供应商的通用查询出口
            if ((str(extra, "credit_url") != null || str(extra, "credit_mapping") != null)
                    && !chain.contains("custom")) {
                chain.add("custom");
            }
            return chain;
        }
        if (kind != null) {
            return List.of(kind);
        }
        return autoCandidateKinds(entity, extra);
    }

    /**
     * 自动识别（不读显式 credit_kind）时按顺序尝试的实现标识。
     *
     * @param entity 供应商
     * @param extra  供应商扩展配置
     * @return 实现标识（按尝试顺序）
     */
    public List<String> autoCandidateKinds(SysAccountChannel entity, Map<String, Object> extra) {
        List<String> kinds = new ArrayList<>(5);
        String brand = creditBrand(entity, extra);
        // DeepSeek 平台门户余额接口：用「账号登录」截获的门户会话令牌查
        // platform.deepseek.com，排最前（会话令牌在官方 API 余额接口上必失败，
        // 先试它省一次白发请求）；登记表里的 API Key 口径（host）保留在后面兜底
        if (isDeepSeekProvider(entity)) {
            kinds.add("deepseek");
        }
        // OpenCode（Go / Zen）官方用量 + 预算聚合接口：API Key Bearer 鉴权，多端点聚合
        // （登记表单表达式装不下），只对 OpenCode 官方站点有意义，放 host 之前
        if (isOpencodeProvider(entity)) {
            kinds.add("opencode");
        }
        // OpenCode 控制台现金余额：控制台同源接口（非公开文档 API），需 __Host-console_session
        // 会话 Cookie（API Key 会 403），放在官方 API 聚合之后作为 Zen 现金余额口径的回落
        if (isOpencodeProvider(entity)) {
            kinds.add("opencode-console");
        }
        // 官方预设只在这家 Key 确实属于该厂商站点时才试：中转站的 Key 问厂商官方接口只会 401
        if (brand != null && HostCreditQueryProvider.supportsHost(brand)
                && HostCreditQueryProvider.sameOrigin(brand, entity.getBaseUrl())) {
            kinds.add("host");
        }
        // 阿里云百炼（DashScope）的 sk- API Key 没有厂商余额接口（/v1/credits 等路径均 404），
        // 账户余额走登记表的阿里云 BSS 预设（AK/SK 签名，品牌别名挂在 aliyun-bss 上）；
        // 缺 AK/SK 时签名器提前拦下并提示配置，不发必然失败的请求
        if (isAliyunBailianProvider(entity)) {
            kinds.add("host");
        }
        // 百度千帆控制台余额：控制台同源账户接口（Cookie 会话鉴权，推理 API Key 与
        // AK/SK 都查不了），放登记表的 AK/SK 签名预设（host）之前；Cookie 失效时
        // 自动回落 host（需配 AK/SK），两条失败原因都会出现在「已尝试」链路里
        if (isQianfanProvider(entity)) {
            kinds.add("qianfan");
        }
        // 腾讯云 / 华为云 / 七牛云 / 百度千帆：模型域名（hunyuan.cloud.tencent.com /
        // modelarts-maas.com / api.qnaigc.com / qianfan.baidubce.com）与计费域名不同根，
        // 同样走登记表的账户余额预设（AK/SK 签名，品牌别名挂在 tencent-billing / huawei-bss /
        // qiniu / baidu-bce 上）；缺 AK/SK 时签名器提前拦下并提示配置，不发必然失败的请求
        if (isTencentCloudProvider(entity) || isHuaweiCloudProvider(entity) || isQiniuProvider(entity)
                || isQianfanProvider(entity)) {
            kinds.add("host");
        }
        // 豆包（火山方舟）：模型域名（ark.cn-beijing.volces.com）与计费域名
        // （billing.volcengineapi.com）不同根。订阅聚合（余额 + 个人套餐 + 用量窗口，
        // kind=volc-plan）放最前——首个成功者胜出，聚合成功时把纯余额的 host 口径
        // 顶掉，页面才能看到订阅窗口；聚合失败（如方舟接口抖动）仍有 host 纯余额兜底。
        // 均为 AK/SK 签名，缺 AK/SK 时各自提前拦下并提示配置，不发必然失败的请求
        if (isDoubaoProvider(entity)) {
            kinds.add("volc-plan");
            kinds.add("host");
        }
        if (isOfficialOpenAi(entity.getBaseUrl())) {
            kinds.add("openai");
        }
        // Agnes 平台余额接口：只对 Agnes 站点有意义，别的站点上纯属白发请求；
        // 放在通用探测之前，Agnes 站点不必先白发 billing / new-api / sub2api 三个请求
        if (isAgnesProvider(entity)) {
            kinds.add("agnes");
        }
        // SenseNova（商汤）平台余额接口：只对商汤官方站点有意义，同上放探测之前
        if (isSenseNovaProvider(entity)) {
            kinds.add("sensenova");
        }
        // 书生（InternAI）平台余额接口：用「账号登录」截获的门户会话 Cookie（uaa-token）
        // 查 discovery.intern-ai.org.cn，只对书生官方站点有意义，同上放探测之前
        if (isShushengProvider(entity)) {
            kinds.add("shusheng");
        }
        // sub2api 订阅余额接口：用「账号登录」截获的会话 JWT 查 /api/v1/subscriptions，
        // 只对 platform=sub2api 的行有意义，放通用探测之前
        if (isSub2ApiProvider(entity)) {
            kinds.add("sub2api");
        }
        // 已转成内置 new-api 平台的行：直接按站点额度口径查，不再依赖 /api/status
        // 指纹是否可达（自建网关可能关闭或改写了指纹端点，但 /api/usage/token 仍可用）
        if (isNewApiProvider(entity)) {
            kinds.add("new-api");
        }
        // MiniMax 平台余额接口：用「账号登录」截获的会话令牌查 Coding Plan 配额，
        // 只对 MiniMax 官方站点有意义，放通用探测之前（kind 用 minimax-platform，避开 account 旧渠道体系已占用的 minimax）
        if (isMinimaxProvider(entity)) {
            kinds.add("minimax-platform");
        }
        // GitHub Copilot 配额：copilot_internal/v2/token 认设备码授权的 ghu_ 长效令牌
        // （Bearer），实现自带地址；只对 Copilot 站点有意义，放通用探测之前
        if (isCopilotProvider(entity)) {
            kinds.add("copilot");
        }
        // ModelScope（魔搭）没有独立余额端点：发一次 max_tokens=1 的最小对话请求，
        // 从响应头读当日限流配额；只对魔搭官方站点有意义，放通用探测之前
        if (isModelScopeProvider(entity)) {
            kinds.add("modelscope");
        }
        // z.ai（智谱 GLM）余额与 Coding Plan 配额：标准 API Key Bearer 鉴权，按 Key 所属
        // 站点取国际站 api.z.ai / 国内站 open.bigmodel.cn 口径，放通用探测之前
        if (isZaiProvider(entity)) {
            kinds.add("zai");
        }
        // OpenRouter 余额：官方 /api/v1/credits 返回累计充值/消费、需管理 Key，普通推理 Key
        // 会 403，实现里自动回落 /api/v1/key 读本 Key 用量；只对 OpenRouter 官方站点有意义，
        // 放通用探测之前
        if (isOpenRouterProvider(entity)) {
            kinds.add("openrouter");
        }
        // PPIO 派欧云余额：计费域 api.ppio.com 与模型网关 api.ppinfra.com 不同主域，
        // 登记表 sameOrigin 兜底不可用，走专用实现；只对 PPIO 官方站点有意义，
        // 放通用探测之前
        if (isPpioProvider(entity)) {
            kinds.add("ppio");
        }
        // Anthropic 官方预付余额：官方没有 API-Key 余额接口，走控制台非公开接口
        // （sessionKey 会话 Cookie 鉴权，org_id 可自动发现）；只对 Anthropic 官方站点
        // 有意义，放通用探测之前
        if (isAnthropicProvider(entity)) {
            kinds.add("anthropic");
        }
        // xAI 官方预付余额：余额在 Management API，需管理密钥（推理 API Key 查不了），
        // team_id 可经管理密钥校验接口自动发现；只对 xAI 官方站点有意义，放通用探测之前
        if (isXaiProvider(entity)) {
            kinds.add("xai");
        }
        // 探测只对「上游不是厂商官方站点」有意义：官方站点没有 OpenAI 兼容计费接口，
        // 拿官方 Key 去问 /v1/dashboard/billing/* 只会 404，纯属白发一次请求。
        // 显式配了 credit_url 时以用户配置为准，照旧探测。
        if (str(extra, "credit_url") != null || !isOfficialSite(entity)) {
            // 自动适配：先按站点指纹认出中转网关软件（new-api / sub2api），把专属实现
            // 排到通用计费探测之前；认不出维持通用探测。指纹按站点缓存，不逐请求探测。
            for (String relayKind : relayCreditKinds(entity)) {
                if (!kinds.contains(relayKind)) {
                    kinds.add(relayKind);
                }
            }
        }
        // Moss 非官方余额接口：只对 Moss 站点有意义，别的站点上纯属白发请求
        if (isMossProvider(entity)) {
            kinds.add("moss");
        }
        // 基元律动（TokenRhythm）控制台余额：tr_session 会话 Cookie 鉴权，推理 Key 查不了；
        // 只对 TokenRhythm 站点有意义，放表达式兜底之前
        if (isTokenRhythmProvider(entity)) {
            kinds.add("tokenrhythm");
        }
        if (str(extra, "credit_expression") != null) {
            kinds.add(CreditQueries.KIND_EXPRESSION);
        }
        return kinds;
    }

    /**
     * 自定义供应商的「自动适配」：按站点指纹认出中转网关软件，返回它的专属余额实现。
     *
     * <p>自定义供应商不登记平台名，余额口径原本只能靠通用探测（OpenAI dashboard 计费
     * 接口）碰运气。这里先认网关：sub2api 站点的公开模型广场（{@code /api/v1/model-plaza}）
     * 与 new-api / one-api 系站点的 {@code /api/status} 都是各自软件的标志性端点。认出后把
     * 专属实现排到通用探测之前——new-api 按 {@code /api/usage/token} 的站点额度口径读数
     * （500000 额度 = 1 美元）；sub2api 按订阅口径读数（要「账号登录」截获的会话 JWT，
     * API Key 查不了，面板会给出登录入口，见 {@code Sub2ApiCreditQueryProvider}）。</p>
     *
     * <p>指纹按站点缓存（{@link #relayFingerprints}），不逐请求探测。认不出（或站点无
     * 响应）返回空列表，候选链保持原有通用探测；认错了也无害——专属实现对不上的站点
     * 会自然失败，链路继续落回通用探测，不会产出错误读数。</p>
     *
     * @param entity 供应商
     * @return 认出的余额实现标识（按尝试顺序）；未认出为空列表
     */
    public List<String> relayCreditKinds(SysAccountChannel entity) {
        String base = relayProbeBase(entity.getBaseUrl());
        if (base == null) {
            return List.of();
        }
        long now = System.currentTimeMillis();
        RelayFingerprint cached = relayFingerprints.get(base);
        if (cached != null && now - cached.at() < RELAY_FINGERPRINT_TTL_MILLIS) {
            return cached.kinds();
        }
        List<String> kinds = probeRelayKinds(entity.getProxy(), base);
        relayFingerprints.put(base, new RelayFingerprint(List.copyOf(kinds), now));
        return kinds;
    }

    /**
     * 逐个探测站点指纹，认出中转网关软件。
     *
     * @param proxy 代理地址（可为空）
     * @param base  站点根地址
     * @return 认出的余额实现标识（按尝试顺序）；未认出为空列表
     */
    public List<String> probeRelayKinds(String proxy, String base) {
        List<String> kinds = new ArrayList<>(2);
        // sub2api：模型广场是它的公开标志性端点（code/data.groups 信封），无需密钥。
        // 排在 new-api 之前：sub2api 的订阅接口认「账号登录」的会话 JWT，命中后即使
        // 还没绑定账号，失败原因也会明确出现在「已尝试」链路里提示用户去绑定
        if (isSub2ApiGateway(proxy, base)) {
            kinds.add("sub2api");
        }
        // new-api / one-api 系：/api/status 是这一族网关共同的标志性端点
        // （success=true + data.version）。纯 one-api 没有 /api/usage/token，
        // 误认成 new-api 时该候选自然失败，链路落回通用探测，不会出错数
        if (isNewApiGateway(proxy, base)) {
            kinds.add("new-api");
        }
        return kinds;
    }

    /**
     * 是否是 sub2api 站点：公开的模型广场端点返回它的 {@code code} / {@code data.groups} 信封。
     *
     * @param proxy 代理地址（可为空）
     * @param base  站点根地址
     * @return 命中 sub2api 指纹为 true
     */
    public boolean isSub2ApiGateway(String proxy, String base) {
        String raw = relayProbeGet(proxy, relayJoin(base, "/api/v1/model-plaza"));
        if (raw == null) {
            return false;
        }
        try {
            com.fasterxml.jackson.databind.JsonNode root = objectMapper.readTree(raw);
            return root.path("code").isNumber() && root.path("data").has("groups");
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 是否是 new-api / one-api 系站点：{@code /api/status} 返回成功信封与版本号。
     *
     * @param proxy 代理地址（可为空）
     * @param base  站点根地址
     * @return 命中 new-api / one-api 系指纹为 true
     */
    public boolean isNewApiGateway(String proxy, String base) {
        String raw = relayProbeGet(proxy, relayJoin(base, "/api/status"));
        if (raw == null) {
            return false;
        }
        try {
            com.fasterxml.jackson.databind.JsonNode root = objectMapper.readTree(raw);
            return root.path("success").asBoolean(false) && root.path("data").has("version");
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 发一次只读 GET 指纹探测。
     *
     * @param proxy 代理地址（可为空）
     * @param url   探测地址
     * @return 2xx 响应体；非 2xx 或网络异常为 null
     */
    public String relayProbeGet(String proxy, String url) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(RELAY_PROBE_TIMEOUT)
                    .header("Accept", "application/json")
                    .header("User-Agent", "spring-support-ai/1.0")
                    .GET()
                    .build();
            HttpResponse<String> resp = httpClient(proxy).send(request, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() / 100 != 2) {
                return null;
            }
            return resp.body();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 拼站点根地址与接口路径（本地实现：探测地址的拼接由账号模块维护，
     * 不跨模块依赖余额模块的内部工具类）。
     *
     * @param base 站点根地址
     * @param path 接口路径（以 / 开头）
     * @return 拼接后的地址
     */
    public static String relayJoin(String base, String path) {
        if (base == null || base.isBlank()) {
            return path;
        }
        String text = base;
        while (text.endsWith("/")) {
            text = text.substring(0, text.length() - 1);
        }
        if (StringUtils.isEmpty(path)) {
            return text;
        }
        return text + (path.startsWith("/") ? path : "/" + path);
    }

    /**
     * 站点根地址：剥掉尾部接口前缀（长前缀优先），得到协议 + 主机 + 部署子路径。
     *
     * @param url 供应商上游地址
     * @return 站点根地址；缺失、非 http(s) 时为 null
     */
    public static String relayProbeBase(String url) {
        if (url == null || url.isBlank()) {
            return null;
        }
        String text = url.trim();
        while (text.endsWith("/")) {
            text = text.substring(0, text.length() - 1);
        }
        for (String suffix : RELAY_API_PREFIXES) {
            if (text.endsWith(suffix)) {
                text = text.substring(0, text.length() - suffix.length());
                break;
            }
        }
        while (text.endsWith("/")) {
            text = text.substring(0, text.length() - 1);
        }
        return text.startsWith("http://") || text.startsWith("https://") ? text : null;
    }

    /**
     * 「检测协议」时顺带识别地址背后的中转网关软件，创建自定义供应商当场告知
     * 余额会按哪套口径自动查询。
     *
     * @param apiUrl 上游地址
     * @param proxy  代理地址（可为空）
     * @return 网关名称与说明；未认出为 null
     */
    public Map<String, Object> detectRelayGateway(String apiUrl, String proxy) {
        String base = relayProbeBase(apiUrl);
        if (base == null) {
            return null;
        }
        if (isSub2ApiGateway(proxy, base)) {
            return Map.of("name", "sub2api", "label", "sub2api 网关",
                    "detail", "余额将按订阅口径自动查询；请在该供应商的余额面板绑定「账号登录」获取会话令牌");
        }
        if (isNewApiGateway(proxy, base)) {
            return Map.of("name", "new-api", "label", "new-api 网关",
                    "detail", "余额将按站点额度口径自动查询（500000 额度 = 1 美元）");
        }
        return null;
    }

    /**
     * 一次网关指纹识别的结论：认出的余额实现（按尝试顺序）与识别时间。
     *
     * @param kinds 余额实现标识
     * @param at    识别时间（epoch 毫秒）
     */
    private record RelayFingerprint(List<String> kinds, long at) {
    }

    /**
     * 余额口径分级（只读判定，不出网）。
     *
     * <p>200+ 家供应商不可能逐家写死余额实现，页面按这几级告诉用户「这家凭什么能查 /
     * 为什么查不到」，而不是只回一句失败：</p>
     * <ul>
     *   <li>{@code official}：厂商在余额登记表里有官方预设；</li>
     *   <li>{@code openai}：上游就是 OpenAI 官方；</li>
     *   <li>{@code uncovered}：上游是厂商官方站点，但没有可用的官方余额接口；</li>
     *   <li>{@code relay}：中转 / 聚合站，按协议依次探测（OpenAI 兼容计费）；</li>
     *   <li>{@code manual}：页面上指定了唯一实现（含自定义地址 + 表达式）；</li>
     *   <li>{@code none}：没有上游地址，没有可查的东西。</li>
     * </ul>
     *
     * @param entity 供应商
     * @param extra  供应商扩展配置
     * @return 分级标识
     */
    public String creditLevel(SysAccountChannel entity, Map<String, Object> extra) {
        if (explicitCreditKind(extra) != null) {
            return "manual";
        }
        String brand = creditBrand(entity, extra);
        if (brand != null && HostCreditQueryProvider.supportsHost(brand)
                && HostCreditQueryProvider.sameOrigin(brand, entity.getBaseUrl())) {
            return "official";
        }
        if (isOfficialOpenAi(entity.getBaseUrl())) {
            return "openai";
        }
        // 本地推理（ONNX / 本机地址）没有远端账户，不存在余额可查
        if (isLocalEndpoint(entity.getBaseUrl())) {
            return "none";
        }
        boolean remote = (entity.getBaseUrl() != null && !entity.getBaseUrl().isBlank())
                || str(extra, "credit_url") != null;
        if (!remote) {
            return "none";
        }
        // 已登记为内置 new-api / one-api 平台：按站点额度口径查询，不能走「官方站点未收录」
        // 分支（自建网关的域名通常不在登记表 hosts 里，但这里统一按中转口径放行）
        if (isNewApiProvider(entity)) {
            return "relay";
        }
        // Agnes / DeepSeek / SenseNova / 书生 / sub2api / MiniMax 有专属平台实现（官方平台接口 + 账号登录取令牌）：
        // 即使登记表把它们当官方站点，也不算「未收录」，照常查询；
        // 阿里云百炼 / 腾讯云 / 华为云 / 七牛云 / 百度千帆 / 豆包（火山方舟）走登记表的账户余额预设（AK/SK 签名），同样算已收录；
        // ModelScope（魔搭）走「对话请求读响应头限流配额」的专用实现，也算已收录；
        // OpenRouter 走专用实现（/credits 需管理 Key，普通推理 Key 回落 /api/v1/key），也算已收录；
        // OpenCode 走官方用量 + 预算聚合的专属实现（kind=opencode），也算已收录；
        // PPIO / Anthropic / xAI 走各自官方余额口径的专属实现（跨主域 / 控制台 Cookie / Management API），也算已收录；
        // Moss 走门户非官方余额接口（platform.moss.cn，Cookie 会话令牌，kind=moss），也算已收录：
        // 不加这条会被上面的「官方站点未收录」分支拦下，余额面板永远只显示「未收录」而发不出查询
        if (isAgnesProvider(entity) || isDeepSeekProvider(entity) || isSenseNovaProvider(entity)
                || isShushengProvider(entity) || isSub2ApiProvider(entity) || isMinimaxProvider(entity)
                || isAliyunBailianProvider(entity) || isTencentCloudProvider(entity)
                || isHuaweiCloudProvider(entity) || isQiniuProvider(entity)
                || isQianfanProvider(entity) || isDoubaoProvider(entity)
                || isModelScopeProvider(entity) || isZaiProvider(entity)
                || isOpenRouterProvider(entity) || isOpencodeProvider(entity)
                || isPpioProvider(entity) || isAnthropicProvider(entity) || isXaiProvider(entity)
                || isMossProvider(entity)) {
            return "official";
        }
        // 官方站点但没有可用的官方余额接口：不当中转站，一个请求都不发。
        // 官方站点上没有 OpenAI 兼容计费接口，探测只会 404，还会把「查不到」写成假结论。
        // 例外：页面显式配了 credit_url（自定义地址）时以用户配置为准，照旧探测。
        if (str(extra, "credit_url") == null && isOfficialSite(entity)) {
            return "uncovered";
        }
        return "relay";
    }

    /**
     * 上游是否是该供应商自己的官方站点。
     *
     * <p>依据是供应商登记表里每家的 {@code hosts}（与目录 / 定价 / 能力位共用同一份数据），
     * 见 {@link ProviderRegistries#isOfficialSite(String, String)}。登记表未收录的供应商
     * 返回 {@code false}，按中转处理，维持原有回落链路。</p>
     *
     * @param entity 供应商
     * @return 官方站点为 true
     */
    public static boolean isOfficialSite(SysAccountChannel entity) {
        return ProviderRegistries.isOfficialSite(entity.getPlatform(), entity.getBaseUrl());
    }

    /**
     * 上游地址是否指向本机（本地推理没有远端账户余额）。
     *
     * @param url 上游地址
     * @return 本机地址为 true
     */
    public static boolean isLocalEndpoint(String url) {
        String host = hostOf(url);
        if (host == null) {
            return false;
        }
        return "localhost".equals(host) || "127.0.0.1".equals(host) || "0.0.0.0".equals(host)
                || "::1".equals(host) || "[::1]".equals(host);
    }

    /**
     * 供应商对应的厂商标识（用于 host 余额实现）。
     *
     * <p>优先取 {@code extra.credit_host}，其次按上游地址主机名查登记表，再次平台名，
     * 最后从上游地址的域名模糊推断；推断不出时回落平台名，非收录厂商会由实现返回
     * 「未收录」。</p>
     *
     * <p>上游地址命中登记表主机时以地址为准：同一厂商的多个站点是不同登记条目
     * （如 SiliconFlow 国内站 api.siliconflow.cn 与国际站 api.siliconflow.com），
     * 平台名只能命中其中一个，拿错站预设会被同源校验拦下，官方余额候选被误杀。</p>
     *
     * @param entity 供应商
     * @param extra  供应商扩展配置
     * @return 厂商标识；都取不到时为 null
     */
    public static String creditBrand(SysAccountChannel entity, Map<String, Object> extra) {
        String explicit = strOf(extra, "credit_host");
        if (explicit != null) {
            return explicit.trim().toLowerCase(Locale.ROOT);
        }
        String platform = entity.getPlatform() == null
                ? "" : entity.getPlatform().trim().toLowerCase(Locale.ROOT);
        String host = hostOf(entity.getBaseUrl());
        if (host != null) {
            String byHost = HostCreditQueryProvider.brandByHost(host);
            if (byHost != null && !byHost.isBlank()) {
                return byHost;
            }
        }
        if (CREDIT_HOST_BRANDS.contains(platform)) {
            return platform;
        }
        if (host != null) {
            for (String brand : CREDIT_HOST_BRANDS) {
                if (host.contains(brand)) {
                    return brand;
                }
            }
        }
        if (!platform.isBlank()) {
            return platform;
        }
        return host;
    }

    /**
     * 上游地址是否是 OpenAI 官方（官方余额接口只对它有意义）。
     *
     * @param url 上游地址
     * @return 官方域名时为 true
     */
    public static boolean isOfficialOpenAi(String url) {
        String host = hostOf(url);
        return host != null && ("api.openai.com".equals(host) || host.endsWith(".openai.com"));
    }

    /**
     * 是否是 Moss 站点：只有它才值得试 Moss 门户的非官方余额接口。
     *
     * <p>Moss 的对话 API 在 {@code api.mosi.cn}，余额接口在 {@code platform.moss.cn}，
     * 域名不同源，所以平台名与两个域名都认。</p>
     *
     * @param entity 供应商
     * @return Moss 站点为 true
     */
    public static boolean isMossProvider(SysAccountChannel entity) {
        String platform = entity.getPlatform() == null
                ? "" : entity.getPlatform().trim().toLowerCase(Locale.ROOT);
        if ("moss".equals(platform)) {
            return true;
        }
        String host = hostOf(entity.getBaseUrl());
        return host != null && (host.endsWith("moss.cn") || host.endsWith("mosi.cn"));
    }

    /**
     * 是否是 Agnes 站点：只有它才值得试 Agnes 平台余额接口与「账号登录」。
     *
     * <p>Agnes 的对话与余额接口都在 {@code *.agnes-ai.com}，平台名与域名都认。</p>
     *
     * @param entity 供应商
     * @return Agnes 站点为 true
     */
    public static boolean isAgnesProvider(SysAccountChannel entity) {
        String platform = entity.getPlatform() == null
                ? "" : entity.getPlatform().trim().toLowerCase(Locale.ROOT);
        if ("agnes".equals(platform) || "agnes-ai".equals(platform) || "agnes ai".equals(platform)) {
            return true;
        }
        String host = hostOf(entity.getBaseUrl());
        return host != null && host.endsWith("agnes-ai.com");
    }

    /**
     * 是否是基元律动（TokenRhythm）站点：只有它才值得试控制台余额接口与「账号登录」。
     *
     * <p>TokenRhythm 的对话 API 在 {@code tokenrhythm.studio/v1}，余额接口在
     * {@code tokenrhythm.studio/api/usage-summary}，同域不同前缀，平台名与域名都认。</p>
     *
     * @param entity 供应商
     * @return TokenRhythm 站点为 true
     */
    public static boolean isTokenRhythmProvider(SysAccountChannel entity) {
        String platform = entity.getPlatform() == null
                ? "" : entity.getPlatform().trim().toLowerCase(Locale.ROOT);
        if ("tokenrhythm".equals(platform)) {
            return true;
        }
        String host = hostOf(entity.getBaseUrl());
        return host != null && host.endsWith("tokenrhythm.studio");
    }

    /**
     * 是否是 DeepSeek 站点：只有它才值得试 DeepSeek 平台门户余额接口与「账号登录」。
     *
     * <p>DeepSeek 的对话 API 在 {@code api.deepseek.com}（登记表里的 API Key 余额
     * 口径），门户与余额接口在 {@code platform.deepseek.com}（会话令牌口径），
     * 平台名与两个域名都认。</p>
     *
     * @param entity 供应商
     * @return DeepSeek 站点为 true
     */
    public static boolean isDeepSeekProvider(SysAccountChannel entity) {
        String platform = entity.getPlatform() == null
                ? "" : entity.getPlatform().trim().toLowerCase(Locale.ROOT);
        if ("deepseek".equals(platform)) {
            return true;
        }
        String host = hostOf(entity.getBaseUrl());
        return host != null && host.endsWith("deepseek.com");
    }

    /**
     * 是否是 SenseNova（商汤）站点：只有它才值得试 SenseNova 平台余额接口与「账号登录」。
     *
     * <p>SenseNova 的对话 API 在 {@code token.sensenova.cn}，登录与余额接口在
     * {@code platform.sensenova.cn}，平台名（含别名 sensetime）与域名都认。</p>
     *
     * @param entity 供应商
     * @return SenseNova 站点为 true
     */
    public static boolean isSenseNovaProvider(SysAccountChannel entity) {
        String platform = entity.getPlatform() == null
                ? "" : entity.getPlatform().trim().toLowerCase(Locale.ROOT);
        if ("sensenova".equals(platform) || "sensetime".equals(platform)) {
            return true;
        }
        String host = hostOf(entity.getBaseUrl());
        return host != null && host.endsWith("sensenova.cn");
    }

    /**
     * 是否是 GitHub Copilot 站点：只有它才值得试 Copilot 配额接口与「账号登录」。
     *
     * <p>Copilot 的个人版网关在 {@code api.individual.githubcopilot.com}（企业版
     * {@code api.business.githubcopilot.com}），平台名（github-copilot / copilot）与
     * githubcopilot.com 域名都认；域名后缀天然排除 {@code copilot.tencent.com}
     * （腾讯 WorkBuddy，不是 GitHub Copilot）。</p>
     *
     * @param entity 供应商
     * @return Copilot 站点为 true
     */
    public static boolean isCopilotProvider(SysAccountChannel entity) {
        return com.chua.starter.account.channel.support.AccountChannelCreditPolicy.isCopilotProvider(entity);
    }

    /**
     * 是否是书生（InternAI）站点：只有它才值得试书生平台余额接口与「账号登录」。
     *
     * <p>书生的对话 API 在 {@code discovery-api.intern-ai.org.cn}，门户与墨点余额接口在
     * {@code discovery.intern-ai.org.cn}（SSO 登录在 sso.openxlab.org.cn），平台名
     * （含别名 intern-ai / internai）与域名都认。</p>
     *
     * @param entity 供应商
     * @return 书生站点为 true
     */
    public static boolean isShushengProvider(SysAccountChannel entity) {
        String platform = entity.getPlatform() == null
                ? "" : entity.getPlatform().trim().toLowerCase(Locale.ROOT);
        if ("shusheng".equals(platform) || "intern-ai".equals(platform) || "internai".equals(platform)) {
            return true;
        }
        String host = hostOf(entity.getBaseUrl());
        return host != null && host.endsWith("intern-ai.org.cn");
    }

    /**
     * 是否是阿里云百炼（DashScope / 通义千问）站点。
     *
     * <p>百炼的 sk- API Key 没有厂商余额接口，账户余额走登记表里的阿里云 BSS 预设
     * （AK/SK 签名，品牌别名挂在 aliyun-bss 上），所以平台名（含 dashscope / qwen /
     * bailian / tongyi / aliyun / alibaba 及编程、Token 套餐端点别名）与
     * aliyuncs.com 域名都认。</p>
     *
     * @param entity 供应商
     * @return 阿里云百炼站点为 true
     */
    public static boolean isAliyunBailianProvider(SysAccountChannel entity) {
        return com.chua.starter.account.channel.support.AccountChannelCreditPolicy.isAliyunBailianProvider(entity);
    }

    /**
     * 是否是腾讯云（混元）站点。
     *
     * <p>腾讯云的对话 API 在 {@code api.hunyuan.cloud.tencent.com}，账户余额走登记表里的
     * 腾讯云 Billing 预设（AK/SK 签名，品牌别名挂在 tencent-billing 上），所以平台名
     * （含 tencent / tencentcloud / hunyuan 等写法）与 tencent 系域名都认。</p>
     *
     * @param entity 供应商
     * @return 腾讯云站点为 true
     */
    public static boolean isTencentCloudProvider(SysAccountChannel entity) {
        String platform = entity.getPlatform() == null
                ? "" : entity.getPlatform().trim().toLowerCase(Locale.ROOT);
        if (platform.startsWith("tencent") || "hunyuan".equals(platform)) {
            return true;
        }
        String host = hostOf(entity.getBaseUrl());
        return host != null && (host.endsWith("tencentcloudapi.com") || host.endsWith("tencent.com"));
    }

    /**
     * 是否是华为云（MaaS）站点。
     *
     * <p>华为云 MaaS 的对话 API 在 {@code api.modelarts-maas.com}，账户余额走登记表里的
     * 华为云 BSS 预设（AK/SK 签名，品牌别名挂在 huawei-bss 上），所以平台名
     * （含 huawei / huaweicloud / huawei-maas 等写法）与相关域名都认。</p>
     *
     * @param entity 供应商
     * @return 华为云站点为 true
     */
    public static boolean isHuaweiCloudProvider(SysAccountChannel entity) {
        String platform = entity.getPlatform() == null
                ? "" : entity.getPlatform().trim().toLowerCase(Locale.ROOT);
        if (platform.startsWith("huawei")) {
            return true;
        }
        String host = hostOf(entity.getBaseUrl());
        return host != null && (host.endsWith("myhuaweicloud.com") || host.endsWith("modelarts-maas.com")
                || host.endsWith("huaweicloud.com"));
    }

    /**
     * 是否是七牛云站点。
     *
     * <p>七牛云 AI 推理的对话 API 在 {@code api.qnaigc.com}，账户余额走登记表里的
     * 七牛财务预设（AK/SK 签名，品牌别名挂在 qiniu 上），所以平台名
     * （qiniu / qiniu-ai）与两个域名都认。</p>
     *
     * @param entity 供应商
     * @return 七牛云站点为 true
     */
    public static boolean isQiniuProvider(SysAccountChannel entity) {
        return com.chua.starter.account.channel.support.AccountChannelCreditPolicy.isQiniuProvider(entity);
    }

    /**
     * 是否是百度千帆（百度智能云）站点。
     *
     * <p>千帆的对话 API 在 {@code qianfan.baidubce.com}，账户余额走登记表里的
     * 百度智能云财务预设（AK/SK 签名，品牌别名挂在 baidu-bce 上），所以平台名
     * （qianfan / qianfan-coding-plan）与 baidubce.com 域名都认。</p>
     *
     * @param entity 供应商
     * @return 百度千帆站点为 true
     */
    public static boolean isQianfanProvider(SysAccountChannel entity) {
        return com.chua.starter.account.channel.support.AccountChannelCreditPolicy.isQianfanProvider(entity);
    }

    /**
     * 是否是豆包（火山方舟 / Volcengine Ark）站点。
     *
     * <p>方舟的对话 API 在 {@code ark.cn-beijing.volces.com}（OpenAI 兼容），没有独立的
     * 厂商余额接口，账户余额走登记表里的火山 BSS 预设（AK/SK 签名，品牌别名挂在
     * volc-billing 上），所以平台名（doubao / volcengine / volcengine-coding-plan /
     * ark 等写法）与 volcengine 系域名都认。</p>
     *
     * @param entity 供应商
     * @return 豆包（火山方舟）站点为 true
     */
    public static boolean isDoubaoProvider(SysAccountChannel entity) {
        return com.chua.starter.account.channel.support.AccountChannelCreditPolicy.isDoubaoProvider(entity);
    }

    /**
     * 是否是 sub2api 站点：只有它才值得试 sub2api 订阅余额接口与「账号登录」。
     *
     * <p>sub2api 是开源自建中转，没有统一官方域名，只能按供应商行登记的平台名识别
     * （目录别名 sub2api / sub-api 都认）。</p>
     *
     * @param entity 供应商
     * @return sub2api 站点为 true
     */
    public static boolean isSub2ApiProvider(SysAccountChannel entity) {
        String platform = entity.getPlatform() == null
                ? "" : entity.getPlatform().trim().toLowerCase(Locale.ROOT);
        return "sub2api".equals(platform) || "sub-api".equals(platform);
    }

    /**
     * 是否已登记为内置 new-api / one-api 平台。
     *
     * <p>这类平台没有统一官方域名，只能按供应商行登记的平台名识别；识别后直接使用
     * 站点额度余额实现，不再依赖 {@code /api/status} 指纹探测（自建网关可能关闭或
     * 改写指纹端点，但 {@code /api/usage/token} 仍可能可用）。</p>
     *
     * @param entity 供应商
     * @return 内置 new-api / one-api 平台为 true
     */
    public static boolean isNewApiProvider(SysAccountChannel entity) {
        String platform = entity.getPlatform() == null
                ? "" : entity.getPlatform().trim().toLowerCase(Locale.ROOT);
        return "newapi".equals(platform) || "new-api".equals(platform)
                || "oneapi".equals(platform) || "one-api".equals(platform);
    }

    /**
     * 是否是 MiniMax 站点：只有它才值得试 MiniMax 平台余额接口与「账号登录」。
     *
     * <p>MiniMax 的对话 API 在 {@code api.minimaxi.chat} / {@code api.minimaxi.com}，
     * 控制台与 Coding Plan 配额接口在 {@code platform.minimax.cn} / {@code www.minimaxi.com}
     * （国际站 {@code *.minimax.io}），平台名与相关域名都认。</p>
     *
     * @param entity 供应商
     * @return MiniMax 站点为 true
     */
    public static boolean isMinimaxProvider(SysAccountChannel entity) {
        String platform = entity.getPlatform() == null
                ? "" : entity.getPlatform().trim().toLowerCase(Locale.ROOT);
        if (platform.contains("minimax")) {
            return true;
        }
        String host = hostOf(entity.getBaseUrl());
        return host != null && host.contains("minimax");
    }

    /**
     * 是否是 z.ai（智谱 GLM）站点：只有它才值得试 z.ai 余额与 Coding Plan 配额接口。
     *
     * <p>z.ai 的对话 API 在 {@code api.z.ai}（国际站）与 {@code open.bigmodel.cn}
     * （国内站），余额与 Coding Plan 配额也在同域；平台名（z.ai / zai / zhipu / glm
     * 等别名）与两个官方域名都认。</p>
     *
     * @param entity 供应商
     * @return z.ai 站点为 true
     */
    public static boolean isZaiProvider(SysAccountChannel entity) {
        String platform = entity.getPlatform() == null
                ? "" : entity.getPlatform().trim().toLowerCase(Locale.ROOT);
        if (platform.contains("zai") || platform.contains("zhipu") || platform.contains("glm")) {
            return true;
        }
        String host = hostOf(entity.getBaseUrl());
        if (host == null) {
            return false;
        }
        return "z.ai".equals(host) || host.endsWith(".z.ai")
                || "bigmodel.cn".equals(host) || host.endsWith(".bigmodel.cn");
    }

    /**
     * 是否是 OpenCode 站点：只有它才值得试 OpenCode 官方用量 + 预算聚合接口。
     *
     * <p>OpenCode 的对话上游在 {@code opencode.ai}（Zen / Go），官方用量端点
     * {@code /zen/go/v1/usage} 与预算端点 {@code /console/api/policies/current-budgets}
     * 同域；平台名（opencode / opencode-go / opencode-zen 等含 opencode 的写法）
     * 与域名都认。</p>
     *
     * @param entity 供应商
     * @return OpenCode 站点为 true
     */
    public static boolean isOpencodeProvider(SysAccountChannel entity) {
        String platform = entity.getPlatform() == null
                ? "" : entity.getPlatform().trim().toLowerCase(Locale.ROOT);
        if (platform.contains("opencode")) {
            return true;
        }
        String host = hostOf(entity.getBaseUrl());
        return host != null && host.endsWith("opencode.ai");
    }

    /**
     * 是否是 ModelScope（魔搭）站点：只有它才值得试「对话请求读限流头」的余额口径。
     *
     * <p>魔搭的对话 API 在 {@code api-inference.modelscope.cn}（OpenAI 兼容），没有
     * 独立余额端点；平台名（含别名 model-scope）与 modelscope.cn 域名都认。</p>
     *
     * @param entity 供应商
     * @return 魔搭站点为 true
     */
    public static boolean isModelScopeProvider(SysAccountChannel entity) {
        String platform = entity.getPlatform() == null
                ? "" : entity.getPlatform().trim().toLowerCase(Locale.ROOT);
        if ("modelscope".equals(platform) || "model-scope".equals(platform)) {
            return true;
        }
        String host = hostOf(entity.getBaseUrl());
        return host != null && host.endsWith("modelscope.cn");
    }

    /**
     * 是否是 OpenRouter 站点：只有它才值得试官方余额接口（/api/v1/credits 需管理 Key，
     * 普通推理 Key 403 时回落 /api/v1/key）。平台名与 openrouter.ai 域名都认。
     *
     * @param entity 供应商
     * @return OpenRouter 站点为 true
     */
    public static boolean isOpenRouterProvider(SysAccountChannel entity) {
        String platform = entity.getPlatform() == null
                ? "" : entity.getPlatform().trim().toLowerCase(Locale.ROOT);
        if (platform.contains("openrouter")) {
            return true;
        }
        String host = hostOf(entity.getBaseUrl());
        return host != null && ("openrouter.ai".equals(host) || host.endsWith(".openrouter.ai"));
    }

    /**
     * 是否是 PPIO 派欧云站点：只有它才值得试 PPIO 计费域余额接口。
     *
     * <p>PPIO 的模型网关在 {@code api.ppinfra.com}，余额在计费域 {@code api.ppio.com}
     * （两个主域不同）；注意 {@code ppinfra} 里不含连续的 {@code ppio} 子串，
     * contains 判定会漏，域名按后缀判定。平台名（含 ppio / ppinfra / 派欧写法）
     * 与两个官方域名都认。</p>
     *
     * @param entity 供应商
     * @return PPIO 站点为 true
     */
    public static boolean isPpioProvider(SysAccountChannel entity) {
        String platform = entity.getPlatform() == null
                ? "" : entity.getPlatform().trim().toLowerCase(Locale.ROOT);
        if (platform.contains("ppio") || platform.contains("ppinfra") || platform.contains("派欧")) {
            return true;
        }
        String host = hostOf(entity.getBaseUrl());
        return host != null && (host.endsWith("ppinfra.com") || host.endsWith("ppio.com"));
    }

    /**
     * 是否是 Anthropic 官方站点：只有它才值得试控制台预付余额接口。
     *
     * <p>Anthropic 的对话 API 在 {@code api.anthropic.com}，控制台与预付余额接口在
     * {@code platform.claude.com}；平台名（含 anthropic / claude 写法）与
     * anthropic.com / claude.com 官方域名（含子域）都认。</p>
     *
     * @param entity 供应商
     * @return Anthropic 站点为 true
     */
    public static boolean isAnthropicProvider(SysAccountChannel entity) {
        String platform = entity.getPlatform() == null
                ? "" : entity.getPlatform().trim().toLowerCase(Locale.ROOT);
        if (platform.contains("anthropic") || platform.contains("claude")) {
            return true;
        }
        String host = hostOf(entity.getBaseUrl());
        if (host == null) {
            return false;
        }
        return "anthropic.com".equals(host) || host.endsWith(".anthropic.com")
                || "claude.com".equals(host) || host.endsWith(".claude.com");
    }

    /**
     * 是否是 xAI 官方站点：只有它才值得试 Management API 余额接口。
     *
     * <p>xAI 的对话 API 在 {@code api.x.ai}，管理 API 在 {@code management-api.x.ai}；
     * 平台名（含 xai / grok 写法）与 x.ai 域名都认——域名只按「等于 x.ai 或以
     * {@code .x.ai} 结尾」判定，不能用 {@code endsWith("x.ai")}，否则会把
     * apex.ai 之类的其它域名误配进来。</p>
     *
     * @param entity 供应商
     * @return xAI 站点为 true
     */
    public static boolean isXaiProvider(SysAccountChannel entity) {
        String platform = entity.getPlatform() == null
                ? "" : entity.getPlatform().trim().toLowerCase(Locale.ROOT);
        if (platform.contains("xai") || platform.contains("grok")) {
            return true;
        }
        String host = hostOf(entity.getBaseUrl());
        return host != null && ("x.ai".equals(host) || host.endsWith(".x.ai"));
    }

    /**
     * 取地址的域名。
     *
     * @param url 地址
     * @return 小写域名；地址非法或缺失时为 null
     */
    public static String hostOf(String url) {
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

    /**
     * Map 取值（静态版，供静态辅助方法使用）。
     *
     * @param map 映射
     * @param key 键
     * @return 非空字符串；空串或缺失为 null
     */
    public static String strOf(Map<String, Object> map, String key) {
        Object value = map == null ? null : map.get(key);
        if (value == null) {
            return null;
        }
        String text = String.valueOf(value);
        return text.isBlank() ? null : text;
    }

    /**
     * str。
     * @param map 映射
     * @param key Key
     * @return str的结果
     */
    public String str(Map<String, Object> map, String key) {
        return com.chua.starter.account.channel.support.AccountChannelModelInput.str(map, key);
    }

    /**
     * 按代理地址获取（缓存）的 HTTP 客户端。
     *
     * <p>未配置代理时返回共享 {@link #upstreamHttpClient}；配置了代理（如
     * {@code http://127.0.0.1:7890}、{@code socks5://127.0.0.1:1080}）时按代理地址
     * 复用缓存的带 {@link ProxySelector} 客户端，避免每个请求重复创建。</p>
     *
     * @param proxy HTTP 代理地址，可为空
     * @return HttpClient
     */
    public HttpClient httpClient(String proxy) {
        if (proxy == null || proxy.isBlank()) {
            return upstreamHttpClient;
        }
        return proxyHttpClients.computeIfAbsent(proxy.trim(), addr -> HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(10))
                .proxy(ProxySelector.of(new java.net.InetSocketAddress(
                        proxyHost(addr), proxyPort(addr))))
                .build());
    }

    /**
     * 解析代理地址的主机名（支持 {@code http://host:port} 与 {@code socks5://host:port}）。
     * @param proxy 代理
     * @return 代理主机的结果
     */
    public static String proxyHost(String proxy) {
        String trimmed = proxy.trim();
        int scheme = trimmed.indexOf("://");
        String rest = scheme >= 0 ? trimmed.substring(scheme + 3) : trimmed;
        int colon = rest.lastIndexOf(':');
        return colon > 0 ? rest.substring(0, colon) : rest;
    }

    /**
     * 解析代理地址的端口（默认 8080）。
     * @param proxy 代理
     * @return 代理端口的结果
     */
    public static int proxyPort(String proxy) {
        String trimmed = proxy.trim();
        int scheme = trimmed.indexOf("://");
        String rest = scheme >= 0 ? trimmed.substring(scheme + 3) : trimmed;
        int colon = rest.lastIndexOf(':');
        if (colon <= 0 || colon == rest.length() - 1) {
            return 8080;
        }
        try {
            return Integer.parseInt(rest.substring(colon + 1));
        } catch (NumberFormatException ex) {
            return 8080;
        }
    }
}

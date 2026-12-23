package com.chua.starter.job.powerjob.support;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * PowerJob 引擎配置（前缀 {@code plugin.job.powerjob}）。
 *
 * <p>三项连接参数均有开箱默认值，对应本机默认 PowerJob Server（Console/OpenAPI 7700、
 * 内置应用 {@code powerjob-agent-test} / 密码 {@code 123456}）；生产环境必须显式覆盖密码。
 * 任务定义事实源仍是基座 {@code sys_job} 台账；本类不承载任何调度规则。</p>
 *
 * <h3>默认值口径</h3>
 * <ul>
 *   <li>{@code appName}：优先本前缀显式配置，其次 {@code spring.application.name}，
 *   最后回落 {@code powerjob-agent-test}；<b>不是 {@code server.name}</b>（后者非 Spring 标准属性）；</li>
 *   <li>{@code addressList}：{@code 127.0.0.1:7700}（格式 {@code host:port}，不带 scheme）；</li>
 *   <li>{@code password}：{@code 123456}（PowerJob 内置应用默认密码，生产必须改）。</li>
 * </ul>
 *
 * <pre>
 * plugin:
 *   job:
 *     engine: powerjob
 *     powerjob:
 *       address-list:
 *         - 127.0.0.1:7700           # host:port，不要带 http://
 *       app-name: chua-job           # 省略则取 spring.application.name
 *       password: ******
 *       max-instance-num: 10        # concurrentPolicy=ALLOW 时允许的并发实例上限
 *       connection-timeout-ms: 3000
 *       read-timeout-ms: 10000
 * </pre>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Data
@ConfigurationProperties(prefix = PowerJobProperties.PRE)
public class PowerJobProperties {

    /**
     * 配置前缀
     */
    public static final String PRE = "plugin.job.powerjob";

    /**
     * PowerJob Server 地址列表，格式必须是 {@code host:port}（如 {@code 127.0.0.1:7700}）。
     *
     * <p>缺省 {@code 127.0.0.1:7700}。客户端自行拼接 {@code protocol://host:port/openApi/<path>}，
     * 因此不能带 {@code http://} 前缀——带上会拼出 {@code http://http://host:port/...} 并直接
     * {@code UnknownHostException}。归一化时会自动剥掉 {@code scheme://} 与尾部斜杠。</p>
     */
    private List<String> addressList = new ArrayList<>(List.of("127.0.0.1:7700"));

    /**
     * 应用名：显式配置优先，未配置时取 {@code spring.application.name}，再回落
     * PowerJob Server 内置应用名 {@code powerjob-agent-test}。
     */
    private String appName;

    /**
     * 应用密码：缺省 {@code 123456}（PowerJob 内置应用默认密码），生产必须覆盖。
     */
    private String password = "123456";

    /**
     * 允许并发的实例上限：任务 {@code concurrentPolicy=ALLOW} 时取该值，
     * {@code SKIP} 时固定为 1（上一轮未结束即跳过）。
     */
    private int maxInstanceNum = 10;

    /**
     * 连接超时（毫秒）
     */
    private int connectionTimeoutMs = 3000;

    /**
     * 读超时（毫秒）
     */
    private int readTimeoutMs = 10000;

    /**
     * 写超时（毫秒）
     */
    private int writeTimeoutMs = 10000;

    /**
     * 解析最终生效的应用名。
     *
     * @param environment Spring 环境（读 {@code spring.application.name}）
     * @return 显式配置 &gt; spring.application.name &gt; 内置应用名
     */
    public String resolveAppName(org.springframework.core.env.Environment environment) {
        if (appName != null && !appName.isBlank()) {
            return appName.trim();
        }
        String springName = environment == null ? null : environment.getProperty("spring.application.name");
        return springName != null && !springName.isBlank()
                ? springName.trim() : "powerjob-agent-test";
    }

    /**
     * 最终生效的密码（空值回落内置应用默认密码）。
     *
     * @return 密码
     */
    public String resolvePassword() {
        return password == null || password.isBlank() ? "123456" : password;
    }

    /**
     * 归一化后的地址列表：剥掉 {@code scheme://}、尾部斜杠与空白。
     *
     * <p>PowerJob 客户端自己拼 {@code protocol://host:port/openApi/...}，这里把用户习惯写的
     * {@code http://127.0.0.1:7700} 纠正成 {@code 127.0.0.1:7700}，避免拼出双层 scheme。</p>
     *
     * @return 去重后的 {@code host:port} 列表
     */
    public List<String> normalizedAddresses() {
        if (addressList == null || addressList.isEmpty()) {
            return List.of();
        }
        List<String> normalized = new ArrayList<>(addressList.size());
        for (String raw : addressList) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String address = raw.trim();
            int schemeEnd = address.indexOf("://");
            if (schemeEnd >= 0) {
                address = address.substring(schemeEnd + 3);
            }
            while (address.endsWith("/")) {
                address = address.substring(0, address.length() - 1);
            }
            if (!address.isBlank() && !normalized.contains(address)) {
                normalized.add(address);
            }
        }
        return normalized.isEmpty() ? List.of("127.0.0.1:7700") : normalized;
    }

    /**
     * 按第一个地址的 scheme 决定客户端协议（默认 HTTP）。
     *
     * @return HTTPS 或 HTTP
     */
    public tech.powerjob.client.common.Protocol resolveProtocol() {
        String first = addressList == null ? null : addressList.stream()
                .filter(a -> a != null && !a.isBlank()).findFirst().orElse(null);
        return first != null && first.trim().toLowerCase(java.util.Locale.ROOT).startsWith("https://")
                ? tech.powerjob.client.common.Protocol.HTTPS
                : tech.powerjob.client.common.Protocol.HTTP;
    }
}

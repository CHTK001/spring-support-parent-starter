package com.chua.starter.job.powerjob.support;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * PowerJob 引擎配置（前缀 {@code plugin.job.powerjob}）。
 *
 * <p>只描述「怎么连 PowerJob Server」这一件事：任务定义仍以基座 {@code sys_job} 台账为唯一控制面，
 * 本类不承载任何调度规则。宿主把 {@code plugin.job.engine} 设为 {@code powerjob} 即选中本引擎。</p>
 *
 * <h3>前提</h3>
 * <ul>
 *   <li>PowerJob Server 独立部署（Console 7700 / OpenAPI），依赖其自有 MySQL；本模块只做客户端；</li>
 *   <li>{@code appName} 必须在 PowerJob Console 的应用里事先建好并设置好 {@code password}，
 *   客户端首次调用时会用两者换 {@code appId}；</li>
 *   <li>任务以 {@code processorType=EXTERNAL} + {@code processorInfo=<jobKey>} 登记，
 *   因此 PowerJob 侧的 Worker 必须先实现同名 Processor，否则任务登记成功但执行会报处理器不存在。</li>
 * </ul>
 *
 * <pre>
 * plugin:
 *   job:
 *     engine: powerjob
 *     powerjob:
 *       address-list:
 *         - 127.0.0.1:7700           # host:port，不要带 http://
 *       app-name: chua-job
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
     * <p>客户端自行拼接 {@code protocol://host:port/openApi/<path>}，因此这里不能带
     * {@code http://} 前缀——带上会拼出 {@code http://http://host:port/...} 并直接
     * {@code UnknownHostException}。写入时会自动剥掉 {@code scheme://} 与尾部斜杠。</p>
     */
    private List<String> addressList = new ArrayList<>();

    /**
     * 应用名（PowerJob Console 里已建的应用）。
     */
    private String appName;

    /**
     * 应用密码（与 Console 中该应用的 password 一致）。
     */
    private String password;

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
     * 连接配置是否齐全（地址、应用名、密码三者都在）。
     *
     * @return 齐全返回 true
     */
    public boolean complete() {
        return !normalizedAddresses().isEmpty()
                && appName != null && !appName.isBlank()
                && password != null && !password.isBlank();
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
        return normalized;
    }
}

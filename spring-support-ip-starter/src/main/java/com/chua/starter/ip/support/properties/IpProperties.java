package com.chua.starter.ip.support.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * IP 归属地解析配置属性。
 *
 * <p>前缀 {@code plugin.ip}。用于 IP 地理位置查询（归属地翻译）的离线库配置，
 * 供日志、登录审计、顶栏 IP 提示等场景将 IP 翻译为地区信息。</p>
 *
 * <h3>配置示例</h3>
 * <pre>
 * plugin:
 *   ip:
 *     enable: true                       # 是否启用归属地解析（默认 true）
 *     database-file: classpath:ip2region.xdb   # 离线数据库文件路径（留空=用本模块内置的 ip2region.xdb）
 *     ip-type: ip2region                 # 解析实现（默认 ip2region）
 *     cache-size: 2048                   # 进程内结果缓存上限
 *     resolve-timeout-millis: 3000       # 单次解析等待上限（超时返回可读失败）
 *     warm-on-startup: false             # 启动后是否后台预热解析器（默认 false，纯懒加载）
 * </pre>
 *
 * <p>解析器（{@code IpPosition}）本身始终懒加载：即使 {@code warm-on-startup=true}，
 * 也只是提交一个后台任务，不阻塞应用启动。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@ConfigurationProperties(prefix = IpProperties.PRE, ignoreInvalidFields = true)
public class IpProperties {

    /**
     * 配置前缀
     */
    public static final String PRE = "plugin.ip";

    /**
     * 是否启用 IP 归属地解析。
     * <p>YAML：{@code plugin.ip.enable}，默认 {@code true}。关闭后端点仍注册但直接返回
     * 可读的「未启用」失败，避免调用方拿不到原因。</p>
     */
    private boolean enable = true;

    /**
     * 离线数据库文件路径。
     * <p>YAML：{@code plugin.ip.database-file}，默认空串（空串表示使用本模块内置的
     * {@code classpath:ip2region.xdb}；ip2region 解析器只接受 {@code .xdb} 结尾的值，
     * 其余回落内置库）。</p>
     */
    private String databaseFile = "";

    /**
     * IP 归属地解析实现方式。
     * <p>YAML：{@code plugin.ip.ip-type}，默认 {@code ip2region}。</p>
     */
    private String ipType = "ip2region";

    /**
     * GeoIP2 等需要许可证的数据库密钥（可选）。
     * <p>YAML：{@code plugin.ip.license-key}。</p>
     */
    private String licenseKey = "";

    /**
     * 进程内结果缓存上限（IP 归属地几乎不变，缓存可以长期有效）。
     * <p>YAML：{@code plugin.ip.cache-size}，默认 {@code 2048}。</p>
     */
    private int cacheSize = 2048;

    /**
     * 单次解析等待上限（毫秒），超时返回可读失败而不是无限阻塞。
     * <p>YAML：{@code plugin.ip.resolve-timeout-millis}，默认 {@code 3000}。</p>
     */
    private long resolveTimeoutMillis = 3000L;

    /**
     * 解析线程数（守护线程，专供归属地解析）。
     * <p>YAML：{@code plugin.ip.threads}，默认 {@code 2}。</p>
     */
    private int threads = 2;

    /**
     * 启动后是否在后台预热解析器。
     * <p>YAML：{@code plugin.ip.warm-on-startup}，默认 {@code false}：
     * 首个请求才触发构造，避免宿主启动时多付一次读库开销。</p>
     */
    private boolean warmOnStartup = false;

    /**
     * 获取 是否启用
     *
     * @return enable
     */
    public boolean getEnable() {
        return enable;
    }

    /**
     * 设置 是否启用
     *
     * @param enable enable
     */
    public void setEnable(boolean enable) {
        this.enable = enable;
    }

    /**
     * 获取 database文件
     *
     * @return databaseFile
     */
    public String getDatabaseFile() {
        return databaseFile;
    }

    /**
     * 设置 database文件
     *
     * @param databaseFile database文件
     */
    public void setDatabaseFile(String databaseFile) {
        this.databaseFile = databaseFile;
    }

    /**
     * 获取 ip类型
     *
     * @return ipType
     */
    public String getIpType() {
        return ipType;
    }

    /**
     * 设置 ip类型
     *
     * @param ipType ip类型
     */
    public void setIpType(String ipType) {
        this.ipType = ipType;
    }

    /**
     * 获取 license键
     *
     * @return licenseKey
     */
    public String getLicenseKey() {
        return licenseKey;
    }

    /**
     * 设置 license键
     *
     * @param licenseKey license键
     */
    public void setLicenseKey(String licenseKey) {
        this.licenseKey = licenseKey;
    }

    /**
     * 获取 cache大小
     *
     * @return cacheSize
     */
    public int getCacheSize() {
        return cacheSize;
    }

    /**
     * 设置 cache大小
     *
     * @param cacheSize cache大小
     */
    public void setCacheSize(int cacheSize) {
        this.cacheSize = cacheSize;
    }

    /**
     * 获取 resolve超时毫秒数
     *
     * @return resolveTimeoutMillis
     */
    public long getResolveTimeoutMillis() {
        return resolveTimeoutMillis;
    }

    /**
     * 设置 resolve超时毫秒数
     *
     * @param resolveTimeoutMillis resolve超时毫秒数
     */
    public void setResolveTimeoutMillis(long resolveTimeoutMillis) {
        this.resolveTimeoutMillis = resolveTimeoutMillis;
    }

    /**
     * 获取 解析线程数
     *
     * @return threads
     */
    public int getThreads() {
        return threads;
    }

    /**
     * 设置 解析线程数
     *
     * @param threads 解析线程数
     */
    public void setThreads(int threads) {
        this.threads = threads;
    }

    /**
     * 获取 是否启动后预热
     *
     * @return warmOnStartup
     */
    public boolean getWarmOnStartup() {
        return warmOnStartup;
    }

    /**
     * 设置 是否启动后预热
     *
     * @param warmOnStartup 是否启动后预热
     */
    public void setWarmOnStartup(boolean warmOnStartup) {
        this.warmOnStartup = warmOnStartup;
    }
}

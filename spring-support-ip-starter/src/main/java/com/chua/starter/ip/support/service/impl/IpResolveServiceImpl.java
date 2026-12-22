package com.chua.starter.ip.support.service.impl;

import com.chua.common.support.lang.code.ReturnResult;
import com.chua.common.support.network.ip.GeoCity;
import com.chua.common.support.network.ip.GeoSetting;
import com.chua.common.support.network.ip.IpPosition;
import com.chua.common.support.spi.ServiceProvider;
import com.chua.starter.ip.support.properties.IpProperties;
import com.chua.starter.ip.support.service.IpResolveService;
import com.chua.starter.ip.support.vo.IpLookupVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.SmartInitializingSingleton;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * IP 转物理地址（归属地）统一服务实现。
 *
 * <p>合并了原先分散在两处的实现：</p>
 * <ul>
 *   <li>{@code IptablesServiceImpl}（审计/落库用的 {@code transferAddress}）：保留了它的
 *       「懒加载解析器 + 按名取 SPI 实现」口径；</li>
 *   <li>{@code IpLookupDataServiceImpl}（{@code /v2/ip/lookup} 前端契约）：保留了它的
 *       严格 IP 归一、结果缓存与「SPI 默认空实现不可用则退到任一可用实现」的兜底。</li>
 * </ul>
 *
 * <h3>与旧实现的差异（均为修正，不是新规则）</h3>
 * <ol>
 *   <li><b>去掉 {@code @Cacheable(cacheManager = "redis-cache-600")}</b>：宿主没有该缓存管理器
 *       时一次查询就抛 {@code Cannot find cache named}，而 IP 提示是弱依赖，不该因为缓存
 *       装配缺一块就整块失败。结果缓存改为进程内有界缓存（{@code plugin.ip.cache-size}）。</li>
 *   <li><b>解析在独立守护线程池上执行</b>：本地库首次构造要读整份 xdb，旧实现在请求线程里
 *       做这件事，第一次点击会多等几十毫秒到数秒；现在调用方只按
 *       {@code plugin.ip.resolve-timeout-millis} 有界等待，超时拿到可读失败。</li>
 *   <li><b>同一 IP 的并发请求合并为一次解析</b>（{@code inFlight}）：顶栏 IP 提示常被多个组件
 *       同时渲染，旧实现会各查一遍库。</li>
 * </ol>
 *
 * <p>解析器本身始终懒加载：{@code warm-on-startup=true} 只在
 * {@link SmartInitializingSingleton} 阶段提交一个后台任务，不阻塞 {@code ApplicationReady}。</p>
 *
 * @author CH
 * @since 4.0.0.53
 */
@Slf4j
public class IpResolveServiceImpl implements IpResolveService, SmartInitializingSingleton {

    /**
     * 默认 IP 解析器名称（与 {@code plugin.ip.ip-type} 的默认值一致）
     */
    private static final String DEFAULT_IP_TYPE = "ip2region";

    /**
     * IPv4 段数
     */
    private static final int IPV4_PARTS = 4;

    /**
     * IPv4 单段上限
     */
    private static final int IPV4_MAX_SEGMENT = 255;

    /**
     * 端口分隔符
     */
    private static final String PORT_SEPARATOR = ":";

    /**
     * 等待上限的下限：低于 200ms 时连一次本地库查询都跑不完，只会制造假超时
     */
    private static final long MIN_TIMEOUT_MILLIS = 200L;

    /**
     * 配置属性
     */
    private final IpProperties properties;

    /**
     * IP → 归属地（值可为 {@link GeoCity#EMPTY}，表示已查过但无归属地，避免反复穿透到解析器）
     */
    private final Map<String, GeoCity> cache = new ConcurrentHashMap<>();

    /**
     * 正在解析中的 IP → 结果，同 IP 并发请求合并到同一个 future
     */
    private final ConcurrentHashMap<String, CompletableFuture<GeoCity>> inFlight = new ConcurrentHashMap<>();

    /**
     * 解析线程池（守护线程，专供归属地解析，不抢占宿主的业务线程）
     */
    private final ExecutorService executor;

    /**
     * 解析器（懒加载，volatile 保证双重检查可见性）
     */
    private volatile IpPosition position;

    /**
     * 解析器是否已尝试加载（加载失败也置位，避免每次请求重试构造）
     */
    private volatile boolean positionLoaded;

    /**
     * 构造服务实现。
     *
     * @param properties 配置属性
     */
    public IpResolveServiceImpl(IpProperties properties) {
        this.properties = properties;
        int threads = Math.max(1, properties.getThreads());
        this.executor = Executors.newFixedThreadPool(threads, new ResolveThreadFactory());
    }

    @Override
    public ReturnResult<GeoCity> transferAddress(String address) {
        if (!properties.getEnable()) {
            return ReturnResult.error("IP 归属地解析未启用（plugin.ip.enable=false）");
        }
        if (address == null || address.isBlank()) {
            return ReturnResult.illegal("地址不能为空");
        }
        String ip = normalize(address);
        if (ip == null) {
            return ReturnResult.illegal("地址不合法：" + address.trim());
        }
        GeoCity city = await(ip);
        if (city == null) {
            return ReturnResult.error("IP 归属地解析不可用或超时：" + ip);
        }
        return ReturnResult.ok(city);
    }

    @Override
    public IpLookupVO lookup(String ip) {
        if (!properties.getEnable()) {
            return null;
        }
        String address = normalize(ip);
        if (address == null) {
            return null;
        }
        GeoCity city = await(address);
        return city == null ? null : toVo(address, city);
    }

    @Override
    public CompletableFuture<ReturnResult<GeoCity>> transferAddressAsync(String address) {
        CompletableFuture<ReturnResult<GeoCity>> future = new CompletableFuture<>();
        if (!properties.getEnable()) {
            future.complete(ReturnResult.error("IP 归属地解析未启用（plugin.ip.enable=false）"));
            return future;
        }
        if (address == null || address.isBlank()) {
            future.complete(ReturnResult.illegal("地址不能为空"));
            return future;
        }
        String ip = normalize(address);
        if (ip == null) {
            future.complete(ReturnResult.illegal("地址不合法：" + address.trim()));
            return future;
        }
        // 已解析过的 IP 直接在调用线程返回，不再占用解析线程池
        GeoCity cached = cacheGet(ip);
        if (cached != null) {
            future.complete(ReturnResult.ok(cached));
            return future;
        }
        CompletableFuture<GeoCity> pending = resolveAsync(ip);
        pending.whenComplete((city, error) -> {
            if (error != null) {
                future.complete(ReturnResult.error("IP 归属地解析失败：" + rootMessage(error)));
                return;
            }
            if (city == null) {
                future.complete(ReturnResult.error(
                        "无可用 IP 归属地数据源（请引入 ip2region / geoip2 及对应数据资源）"));
                return;
            }
            future.complete(ReturnResult.ok(city));
        });
        return future;
    }

    @Override
    public CompletableFuture<IpLookupVO> lookupAsync(String ip) {
        CompletableFuture<IpLookupVO> future = new CompletableFuture<>();
        if (!properties.getEnable()) {
            future.complete(null);
            return future;
        }
        String address = normalize(ip);
        if (address == null) {
            future.complete(null);
            return future;
        }
        GeoCity cached = cacheGet(address);
        if (cached != null) {
            future.complete(toVo(address, cached));
            return future;
        }
        resolveAsync(address).whenComplete((city, error) ->
                future.complete(error != null || city == null ? null : toVo(address, city)));
        return future;
    }

    /**
     * 启动后按需在后台预热解析器（{@code plugin.ip.warm-on-startup=true}）。
     *
     * <p>只提交任务、不等待结果，因此不会拖慢 {@code ApplicationReady}；
     * 关掉开关时首个请求才触发构造。</p>
     */
    @Override
    public void afterSingletonsInstantiated() {
        if (!properties.getWarmOnStartup() || !properties.getEnable()) {
            return;
        }
        try {
            executor.execute(() -> {
                IpPosition handler = position();
                log.info("[ip] 后台预热完成，解析器={}",
                        handler == null ? "无" : handler.getClass().getSimpleName());
            });
        } catch (RejectedExecutionException e) {
            log.debug("[ip] 预热任务提交被拒绝: {}", e.getMessage());
        }
    }

    /**
     * 有界等待一次解析结果。
     *
     * @param address 已归一化的 IPv4
     * @return 归属地；不可用、超时或异常时返回 {@code null}
     */
    private GeoCity await(String address) {
        try {
            return resolveAsync(address).get(timeoutMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            log.warn("[ip] 归属地解析超时({}ms): ip={}", timeoutMillis(), address);
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("[ip] 归属地解析被中断: ip={}", address);
            return null;
        } catch (ExecutionException e) {
            log.warn("[ip] 归属地解析失败: ip={}, msg={}", address, rootMessage(e));
            return null;
        }
    }

    /**
     * 取（或发起）一次异步解析。
     *
     * <p>同一个 IP 并发请求只解析一次：先查缓存，再在 {@code inFlight} 里合并。</p>
     *
     * @param ip 已归一化的 IPv4
     * @return 解析结果（值可为 {@code null}，表示无可用数据源）
     */
    private CompletableFuture<GeoCity> resolveAsync(String ip) {
        GeoCity cached = cacheGet(ip);
        if (cached != null) {
            return CompletableFuture.completedFuture(cached);
        }
        CompletableFuture<GeoCity> pending = new CompletableFuture<>();
        CompletableFuture<GeoCity> existing = inFlight.putIfAbsent(ip, pending);
        if (existing != null) {
            return existing;
        }
        try {
            executor.execute(() -> {
                try {
                    GeoCity city = resolveNow(ip);
                    cachePut(ip, city);
                    pending.complete(city);
                } catch (Throwable t) {
                    pending.completeExceptionally(t);
                } finally {
                    inFlight.remove(ip, pending);
                }
            });
        } catch (RejectedExecutionException e) {
            inFlight.remove(ip, pending);
            pending.completeExceptionally(e);
        }
        return pending;
    }

    /**
     * 在解析线程上真正执行一次查询。
     *
     * @param ip 已归一化的 IPv4
     * @return 归属地（查不到时为 {@link GeoCity#EMPTY}）；无可用解析器时返回 {@code null}
     */
    private GeoCity resolveNow(String ip) {
        IpPosition handler = position();
        if (handler == null) {
            return null;
        }
        try {
            GeoCity city = handler.getCity(ip);
            return city == null ? GeoCity.EMPTY : city;
        } catch (Exception e) {
            log.warn("[ip] 归属地解析失败: ip={}, msg={}", ip, e.getMessage());
            return null;
        }
    }

    /**
     * 取（或首次构造）IP 解析器。
     *
     * <p>构造顺序：先按 {@code plugin.ip.ip-type}（默认 {@code ip2region}）取，
     * 失败则退到任意一个已注册的真实实现。全部失败返回 {@code null} 并只告警一次。</p>
     *
     * @return 解析器；无实现时返回 {@code null}
     */
    private IpPosition position() {
        if (positionLoaded) {
            return position;
        }
        synchronized (this) {
            if (positionLoaded) {
                return position;
            }
            position = createPosition();
            positionLoaded = true;
        }
        return position;
    }

    /**
     * 构造 IP 解析器实例。
     *
     * @return 解析器；失败时返回 {@code null}
     */
    private IpPosition createPosition() {
        GeoSetting setting = GeoSetting.builder()
                .databaseFile(blankToDefault(properties.getDatabaseFile(), ""))
                .licenseKey(blankToDefault(properties.getLicenseKey(), ""))
                .build();
        String ipType = blankToDefault(properties.getIpType(), DEFAULT_IP_TYPE);
        try {
            IpPosition loaded = ServiceProvider.of(IpPosition.class).getNewExtension(ipType, setting);
            if (isRealPosition(loaded)) {
                return loaded;
            }
        } catch (Exception e) {
            log.warn("[ip] {} 解析器不可用: {}", ipType, e.getMessage());
        }
        try {
            for (IpPosition candidate : ServiceProvider.of(IpPosition.class).collect()) {
                if (isRealPosition(candidate)) {
                    log.info("[ip] 改用可用解析器: {}", candidate.getClass().getSimpleName());
                    return candidate;
                }
            }
        } catch (Exception e) {
            log.warn("[ip] IP 解析器装载失败: {}", e.getMessage());
        }
        log.warn("[ip] 无可用 IP 归属地数据源（请引入 ip2region / geoip2 及对应数据资源）");
        return null;
    }

    /**
     * 是否为真实数据源实现（排除 SPI 默认空实现）。
     *
     * <p>按名取未命中时 SPI 会回落 {@code @SpiDefault} 的空实现（{@link IpPosition#NONE}），
     * 它永远返回空结果；把它当成「可用解析器」会让后面真正的实现（geoip2 等）永远轮不到。</p>
     *
     * @param position 待判定的实现
     * @return 真实数据源返回 {@code true}
     */
    private static boolean isRealPosition(IpPosition position) {
        return position != null && !IpPosition.NONE.equalsIgnoreCase(position.getType());
    }

    /**
     * 归属地实体 → 前端契约。
     *
     * @param ip   查询的 IP
     * @param city 归属地
     * @return 出参；四项行政信息全空时返回 {@code null}（避免前端显示一条只有 IP 的空行）
     */
    private IpLookupVO toVo(String ip, GeoCity city) {
        String country = blankToNull(city.getCountry());
        String province = blankToNull(city.getProvince());
        String cityName = blankToNull(city.getCity());
        String isp = blankToNull(city.getIsp());
        if (country == null && province == null && cityName == null && isp == null) {
            return null;
        }
        return new IpLookupVO(ip, country, province, cityName, isp,
                city.getLatitude(), city.getLongitude(),
                blankToNull(city.getPostal()), blankToNull(city.getTimeZone()));
    }

    /**
     * 归一 IP：去空格、去端口，只接受合法 IPv4。
     *
     * <p>本地库只收录 IPv4，IPv6 直接判为不可解析：让它带着解析器扫一遍再失败，
     * 只会让前端多等一次无意义的查询。</p>
     *
     * @param raw 原始入参
     * @return 合法 IPv4；非法时返回 {@code null}
     */
    private String normalize(String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw.trim();
        if (value.isEmpty()) {
            return null;
        }
        int portIndex = value.lastIndexOf(PORT_SEPARATOR);
        if (portIndex > 0 && value.indexOf(PORT_SEPARATOR) == portIndex) {
            // 只有单冒号时才是 ip:port；IPv6 有多个冒号，不能切
            value = value.substring(0, portIndex);
        }
        String[] parts = value.split("\\.");
        if (parts.length != IPV4_PARTS) {
            return null;
        }
        for (String part : parts) {
            if (part.isEmpty() || part.length() > 3) {
                return null;
            }
            for (int i = 0; i < part.length(); i++) {
                if (!Character.isDigit(part.charAt(i))) {
                    return null;
                }
            }
            int segment = Integer.parseInt(part);
            if (segment > IPV4_MAX_SEGMENT) {
                return null;
            }
        }
        return value;
    }

    /**
     * 读缓存（{@code plugin.ip.cache-size <= 0} 时关闭缓存）。
     *
     * @param ip 已归一化的 IPv4
     * @return 缓存命中值；未命中返回 {@code null}
     */
    private GeoCity cacheGet(String ip) {
        return properties.getCacheSize() <= 0 ? null : cache.get(ip);
    }

    /**
     * 写缓存（超过上限时整表清空，与旧实现同口径；IP 归属地几乎不变，命中率很快恢复）。
     *
     * @param ip   已归一化的 IPv4
     * @param city 归属地；{@code null} 表示无数据源，不缓存
     */
    private void cachePut(String ip, GeoCity city) {
        int limit = properties.getCacheSize();
        if (city == null || limit <= 0) {
            return;
        }
        if (cache.size() >= limit) {
            cache.clear();
        }
        cache.put(ip, city);
    }

    /**
     * 单次解析的等待上限（毫秒）。
     *
     * @return 不小于 {@link #MIN_TIMEOUT_MILLIS} 的超时
     */
    private long timeoutMillis() {
        return Math.max(MIN_TIMEOUT_MILLIS, properties.getResolveTimeoutMillis());
    }

    /**
     * 空白转 {@code null}（数据源常用空串表示该级未知）。
     *
     * @param value 原始值
     * @return 去空格后的值；空白时为 {@code null}
     */
    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    /**
     * 空白转默认值。
     *
     * @param value        原始值
     * @param defaultValue 默认值
     * @return 非空白值原样返回，否则返回默认值
     */
    private static String blankToDefault(String value, String defaultValue) {
        return value == null || value.isBlank() ? defaultValue : value.trim();
    }

    /**
     * 取异常链最内层可读信息。
     *
     * @param error 异常
     * @return 可读原因
     */
    private static String rootMessage(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        return current.getMessage() == null ? current.getClass().getSimpleName() : current.getMessage();
    }

    /**
     * 解析线程工厂：守护线程，按序命名，便于 jstack 里识别。
     */
    private static final class ResolveThreadFactory implements ThreadFactory {

        /**
         * 线程序号
         */
        private final AtomicInteger index = new AtomicInteger();

        @Override
        public Thread newThread(Runnable runnable) {
            Thread thread = new Thread(runnable, "ip-resolve-" + index.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        }
    }
}

package com.chua.starter.redis.support.kv;

import com.chua.common.support.lang.datasource.kv.KvEngine;
import com.chua.common.support.spi.annotations.Spi;
import com.chua.spring.support.configuration.SpringBeanUtils;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.concurrent.TimeUnit;
import com.chua.common.support.utils.StringUtils;

/**
 * 基于 Spring 数据 Redis {@link StringRedisTemplate} 的 {@link KvEngine} 实现。
 *
 * <p>通过 Spring Boot 自动配置注入，作为默认 KV 引擎在应用中使用。
 * 利用 Redis 扫描 命令实现高效前缀查询，避免 Key 命令阻塞 Redis 实例。</p>
 *
 * <h2>使用方式</h2>
 * <pre>{@code
 * @Service
 * public class UserService {
 *
 *     @Autowired
 *     private KvEngine kvEngine;
 *
 *     public void setToken(String userId, String token) {
 *         kvEngine.put("token:" + userId, token, Duration.ofHours(1));
 *     }
 *
 *     public String getToken(String userId) {
 *         return kvEngine.get("token:" + userId);
 *     }
 *
 *     public void setUserInfo(String userId, Map<String, String> info) {
 *         for (Map.Entry<String, String> entry : info.entrySet()) {
 *             kvEngine.put("user:" + userId + ":" + entry.getKey(), entry.getValue());
 *         }
 *     }
 *
 *     public Map<String, String> getUserInfo(String userId) {
 *         return kvEngine.findAllByPrefix("user:" + userId + ":");
 *     }
 * }
 * }</pre>
 *
 * @since 4.0.0.42
 * @author CH
 */
@Spi("redis-bean")
public class RedisKvEngine implements KvEngine {

    /**
     * 底层 Spring 数据 Redis 字符串操作模板
     */
    private final StringRedisTemplate redisTemplate;

    /**
     * 扫描 命令每次扫描的批次大小
     */
    private static final int SCAN_BATCH_SIZE = 1000;

    /** 单键比较更新脚本；空 TTL 保留服务器端剩余有效期，不延长验证码生命周期。 */
    private static final DefaultRedisScript<Long> COMPARE_AND_SET = new DefaultRedisScript<>("""
            local old = redis.call('GET', KEYS[1])
            if ARGV[1] == '0' then
                if old then return 0 end
            elseif not old or old ~= ARGV[2] then
                return 0
            end
            if ARGV[3] == '0' then
                redis.call('DEL', KEYS[1])
            elseif ARGV[5] ~= '' then
                redis.call('SET', KEYS[1], ARGV[4], 'PX', ARGV[5])
            else
                redis.call('SET', KEYS[1], ARGV[4], 'KEEPTTL')
            end
            return 1
            """, Long.class);

    @Override
    public boolean supportsCompareAndSet() {
        return true;
    }

    @Override
    public boolean compareAndSet(String key, String expectedValue, String newValue, Duration ttl) {
        if (key == null || key.isEmpty()) {
            throw new IllegalArgumentException("键不能为空");
        }
        if (ttl != null && (ttl.isNegative() || ttl.toMillis() < 1)) {
            throw new IllegalArgumentException("过期时长必须至少为一毫秒");
        }
        if (expectedValue == null && newValue != null && ttl == null) {
            throw new IllegalArgumentException("条件创建必须指定过期时长");
        }
        Long result = redisTemplate.execute(COMPARE_AND_SET, List.of(key),
                expectedValue == null ? "0" : "1", expectedValue == null ? "" : expectedValue,
                newValue == null ? "0" : "1", newValue == null ? "" : newValue,
                ttl == null ? "" : Long.toString(ttl.toMillis()));
        return Long.valueOf(1).equals(result);
    }

    /**
     * 构造基于指定 {@link StringRedisTemplate} 的 KV 引擎。
     *
     * @param redisTemplate 不可为 {@code null}
     */
    public RedisKvEngine(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    /**
     * SPI 无参构造：从 Spring 容器自取 {@link StringRedisTemplate}（SPI 名 {@code redis-bean}）。
     *
     * <p>宿主持有 Spring 上下文且存在 {@code StringRedisTemplate} Bean 时可直接
     * {@code ServiceProvider.of(KvEngine.class).getExtension("redis-bean")} 取用；
     * 上下文未初始化或没有该 Bean 时抛 {@link IllegalStateException} 给出可读原因，
     * 不做隐式降级（SPI 层会把实例化失败吞成 null，需按名取用方自行判断）。</p>
     */
    public RedisKvEngine() {
        this(requireTemplate());
    }

    /** 从 Spring 容器取 {@link StringRedisTemplate}；缺失时显式失败并说明原因。 */
    private static StringRedisTemplate requireTemplate() {
        StringRedisTemplate template;
        try {
            template = SpringBeanUtils.getBean(StringRedisTemplate.class);
        } catch (RuntimeException e) {
            throw new IllegalStateException(
                    "redis-bean KvEngine 需要 Spring 容器（ApplicationContext 未初始化）: " + e.getMessage(), e);
        }
        if (template == null) {
            throw new IllegalStateException(
                    "redis-bean KvEngine 需要 Spring 容器中存在 StringRedisTemplate Bean");
        }
        return template;
    }

    @Override
    /**
     * 获取
     * @param key 字符串
     * @return 返回值
    */
    public String get(String key) {
        return redisTemplate.opsForValue().get(key);
    }

    @Override
    /**
     * 放入
     * @param key 字符串
     * @param value 字符串
     * @return 返回值
    */
    public void put(String key, String value) {
        if (value == null) {
            delete(key);
            return;
        }
        redisTemplate.opsForValue().set(key, value);
    }

    @Override
    /**
     * 放入
     * @param key 字符串
     * @param ttl 参数
     * @param value 字符串
     * @return 返回值
    */
    public void put(String key, String value, Duration ttl) {
        if (value == null) {
            delete(key);
            return;
        }
        // 契约要求 ttl 不可为 null；不校验会把入参失误推迟成底层 NPE，且错误现场难以定位
        if (ttl == null) {
            throw new IllegalArgumentException("过期时长不可为 null（如需永不过期请调用 put(String,String)）");
        }
        if (ttl.isZero() || ttl.isNegative()) {
            throw new IllegalArgumentException("过期时长必须大于 0: " + ttl
                    + "（Redis 会把 0 与负数当作立即删除该键，如需删除请调用 delete）");
        }
        redisTemplate.opsForValue().set(key, value, ttl);
    }

    @Override
    /**
     * containsKey
     * @param key 字符串
     * @return 返回值
    */
    public boolean containsKey(String key) {
        return Boolean.TRUE.equals(redisTemplate.hasKey(key));
    }

    @Override
    /**
     * 删除
     * @param key 字符串
     * @return 返回值
    */
    public boolean delete(String key) {
        return Boolean.TRUE.equals(redisTemplate.delete(key));
    }

    @Override
    /**
     * Incr
     * @param key 字符串
     * @return 返回值
    */
    public long incr(String key) {
        return redisTemplate.opsForValue().increment(key);
    }

    @Override
    /**
     * Expire
     * @param key 字符串
     * @param seconds 长整数
     * @return 返回值
    */
    public void expire(String key, long seconds) {
        // 契约要求 seconds 必须大于 0，而 Redis 的 EXPIRE 对 0 与负数是「立即删除该键」。
        // 若放任通过，调用方一次入参失误就会静默丢数据，故在此显式拒绝并指向 delete
        if (seconds <= 0) {
            throw new IllegalArgumentException("过期秒数必须大于 0: " + seconds
                    + "（Redis 会把 0 与负数当作立即删除该键，如需删除请调用 delete）");
        }
        redisTemplate.expire(key, seconds, TimeUnit.SECONDS);
    }

    @Override
    /**
     * 后端支持 TTL：Redis 原生支持 EXPIRE / PEXPIREAT，因此返回 {@code true}。
     *
     * <p>KvEngine 契约要求「覆写了任一 TTL 操作的实现类必须同时覆写本方法返回 true」，
     * 本类覆写了 {@link #put(String, String, Duration)}、{@link #expire(String, long)}
     * 与 {@link #ttl(String)}，故必须覆写。</p>
     *
     * @return 支持 TTL 返回 {@code true}
     */
    public boolean supportsTtl() {
        return true;
    }

    @Override
    /**
     * Ttl
     * @param key 字符串
     * @return 返回值
    */
    public long ttl(String key) {
        return redisTemplate.getExpire(key, TimeUnit.SECONDS);
    }

    /**
     * 使用 扫描 命令查找所有以指定前缀开头的键值对。
     * <p>SCAN 不会阻塞 Redis 实例，适合生产环境使用。每批次扫描 1000 个键。</p>
     *
     * @param prefix 键前缀，不可为 {@code null}
     * @return 匹配前缀的键值对映射；无匹配时返回空映射
     */
    @Override
    public Map<String, String> findAllByPrefix(String prefix) {
        if (StringUtils.isEmpty(prefix)) {
            return Map.of();
        }
        Map<String, String> result = new LinkedHashMap<>();
        ScanOptions options =
                ScanOptions.scanOptions()
                        .match(prefix + "*")
                        .count(SCAN_BATCH_SIZE)
                        .build();
        try (var cursor = redisTemplate.scan(options)) {
            while (cursor.hasNext()) {
                String key = cursor.next();
                if (key != null && key.startsWith(prefix)) {
                    String value = redisTemplate.opsForValue().get(key);
                    // SCAN 与 GET 之间存在竞态窗口，键可能已过期；此时跳过，
                    // 避免向调用方返回 value 为 null 的「键值对」
                    if (value != null) {
                        result.put(key, value);
                    }
                }
            }
        }
        return result;
    }
}

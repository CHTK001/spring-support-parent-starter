package com.chua.starter.sso.support;

import com.chua.common.support.lang.datasource.kv.KvEngine;
import com.chua.starter.sso.properties.SsoProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.HexFormat;

/** 三方一次性凭证共用的存储选择与能力校验。 */
@Component
@RequiredArgsConstructor
public class SsoTicketStore {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Duration TTL = Duration.ofMinutes(5);
    private final ApplicationContext context;
    private final SsoProperties properties;

    /** @return 支持共享过期和原子核销的引擎，配置错误时明确失败。 */
    public KvEngine engine() {
        String name = properties.getTicketKvEngine();
        KvEngine engine = name == null || name.isBlank()
                ? context.getBean(KvEngine.class) : context.getBean(name, KvEngine.class);
        if (!engine.supportsTtl() || !engine.supportsCompareAndSet()) {
            throw new IllegalStateException("三方登录 KV 引擎必须支持 TTL 和 CAS");
        }
        return engine;
    }

    /** 签发不可预测凭证；命名空间由服务端业务固定，值不下发客户端。 */
    public String issue(String namespace, String value) {
        var engine = engine();
        for (int attempt = 0; attempt < 3; attempt++) {
            byte[] bytes = new byte[32];
            RANDOM.nextBytes(bytes);
            String token = HexFormat.of().formatHex(bytes);
            if (engine.compareAndSet(namespace + token, null, value, TTL)) {
                return token;
            }
        }
        throw new IllegalStateException("登录凭证签发失败，请重试");
    }

    /** 只接受本服务签发的固定长度随机凭证。 */
    public String peek(String namespace, String token) {
        return valid(token) ? engine().get(namespace + token) : null;
    }

    /** CAS 删除与读取使用同一引擎；并发兑换至多一个成功。 */
    public String consume(String namespace, String token) {
        if (!valid(token)) {
            return null;
        }
        var engine = engine();
        String key = namespace + token;
        String value = engine.get(key);
        return value != null && engine.compareAndSet(key, value, null, null) ? value : null;
    }

    private static boolean valid(String token) {
        return token != null && token.matches("[0-9a-f]{64}");
    }
}

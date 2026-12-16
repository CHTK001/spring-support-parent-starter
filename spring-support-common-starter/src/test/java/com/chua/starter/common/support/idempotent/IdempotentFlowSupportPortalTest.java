package com.chua.starter.common.support.idempotent;

import com.chua.common.support.concurrent.lock.LockProvider;
import com.chua.common.support.spi.ServiceProvider;
import com.chua.common.support.task.idempotent.IdempotentFlow;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Locale;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 幂等门户装配的口碑测试（只从 {@link IdempotentFlowSupport} 门户观测）。
 *
 * <p>覆盖用户 2026-12-16 的四点纠正：提供者/锁类型可配置、锁实现命名齐全、
 * 未注册名在装配期失败（不静默退化）、严格模式下拒绝回落本地对象锁。</p>
 *
 * <p>不 mock 产品逻辑：SPI 目录、锁实现、幂等状态都是真实的；断言落在业务结论
 * （首次执行成功、TTL 内重复返回 null、配置错误抛出可读原因）。</p>
 *
 * @since 4.0.0.51
 */
class IdempotentFlowSupportPortalTest {

    @Test
    @DisplayName("锁实现 SPI 目录含 object/filesystem/semaphore/circular（P2 命名齐全）")
    void lockProviderCatalogContainsBuiltinNames() {
        Set<String> names = ServiceProvider.of(LockProvider.class).getExtensions();
        assertNotNull(names);
        for (String expected : new String[]{"object", "filesystem", "semaphore", "circular"}) {
            assertTrue(names.stream().anyMatch(n -> n.equalsIgnoreCase(expected)),
                    "LockProvider 索引缺少 " + expected + "，实际: " + names);
        }
    }

    @Test
    @DisplayName("默认装配（lock + object）：首次执行生效、同键重复返回 null、异键互不影响")
    void defaultAssemblyExecutesOncePerKey() {
        IdempotentProperties settings = new IdempotentProperties();
        IdempotentFlow flow = IdempotentFlowSupport.of("portal-default", settings);

        String first = flow.execute("k1", () -> "done");
        String second = flow.execute("k1", () -> "again");
        String other = flow.execute("k2", () -> "other");

        assertEquals("done", first, "首次执行应返回任务结果");
        assertNull(second, "TTL 内同键重复应返回 null（由调用方回读状态）");
        assertEquals("other", other, "不同业务键不应互相压制");
    }

    @Test
    @DisplayName("关闭幂等（enabled=false）：降级 memory，单实例内仍防重复")
    void disabledFallsBackToMemory() {
        IdempotentProperties settings = new IdempotentProperties();
        settings.setEnabled(false);
        IdempotentFlow flow = IdempotentFlowSupport.of("portal-disabled", settings);

        assertEquals("v", flow.execute("k", () -> "v"));
        assertNull(flow.execute("k", () -> "v2"));
        assertTrue(IdempotentFlowSupport.describe(settings).contains("provider=memory"),
                "关闭时应如实描述为 memory，而不是伪装成 lock");
    }

    @Test
    @DisplayName("未注册的锁实现：装配期即失败并列出已注册名单（不静默退化）")
    void unknownLockTypeFailsFast() {
        IdempotentProperties settings = new IdempotentProperties();
        settings.setLockType("no-such-lock");
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> IdempotentFlowSupport.of("portal-unknown-lock", settings));
        String message = error.getMessage() == null ? "" : error.getMessage().toLowerCase(Locale.ROOT);
        assertTrue(message.contains("no-such-lock"), "错误信息应包含配置名，实际: " + error.getMessage());
        assertTrue(message.contains("object"), "错误信息应列出已注册名，实际: " + error.getMessage());
    }

    @Test
    @DisplayName("不支持的提供者名：装配期失败并列出支持的取值")
    void unknownProviderFailsFast() {
        IdempotentProperties settings = new IdempotentProperties();
        settings.setProvider("redis");
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> IdempotentFlowSupport.of("portal-unknown-provider", settings));
        String message = error.getMessage() == null ? "" : error.getMessage();
        assertTrue(message.contains("redis") && message.contains("lock"),
                "错误信息应说明支持范围，实际: " + message);
    }

    @Test
    @DisplayName("非严格模式：未注册锁实现回落本地对象锁仍可工作（保留历史行为）")
    void nonStrictFallsBackToObjectLock() {
        IdempotentProperties settings = new IdempotentProperties();
        settings.setLockType("no-such-lock");
        settings.setStrictLock(false);
        IdempotentFlow flow = IdempotentFlowSupport.of("portal-nonstrict", settings);

        assertEquals("v", flow.execute("k", () -> "v"));
        assertNull(flow.execute("k", () -> "v2"), "回落后同键仍应防重复");
    }

    @Test
    @DisplayName("装配口径描述可用于启动日志排查实际锁类型")
    void describeReportsConfiguredLockType() {
        IdempotentProperties settings = new IdempotentProperties();
        settings.setLockType("object");
        String text = IdempotentFlowSupport.describe(settings);
        assertTrue(text.contains("provider=lock") && text.contains("lockType=object")
                        && text.contains("strict=true"),
                "描述应含 provider/lockType/strict，实际: " + text);
    }
}

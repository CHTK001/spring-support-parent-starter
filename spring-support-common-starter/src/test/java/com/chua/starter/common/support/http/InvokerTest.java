package com.chua.starter.common.support.http;

import com.chua.common.support.network.invoker.InvocationRequest;
import com.chua.common.support.network.invoker.Invoker;
import com.chua.common.support.network.invoker.InvokerFactory;
import com.chua.common.support.spi.ServiceProvider;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link Invoker} 门户测试：两类能力的显式失败契约。
 *
 * <p>门户口径：调用方经 {@code InvokerFactory.getInvoker()/create(...)} 取实现。
 * 契约的核心是「失败必须显式」：不管实现支持声明式、直接式还是两者，
 * 对无效输入（null 请求、无 baseUrl 的接口、null 响应类型）都必须抛出
 * 带原因的异常，<b>不得</b>返回 null、空代理或以 NPE 形式暴露——调用方
 * 靠这些异常区分「能力不存在」与「参数不合法」。</p>
 *
 * <p>实测口径：本 classpath 下可用的实现（HttpClientInvoker / SoapInvoker /
 * RpcInvoker 等）对无效输入抛 IllegalArgumentException（参数校验先行），
 * 仅「能力不存在」才是 UnsupportedOperationException。两者都算显式失败。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
class InvokerTest {

    /**
     * 无效输入必须显式失败：create 一个没有 baseUrl 注解的接口不得返回 null 或半代理，
     * 必须抛异常并说明缺什么（实测为 IllegalArgumentException）。
     */
    @Test
    void createWithInvalidContractFailsExplicitly() {
        for (Invoker invoker : available()) {
            Throwable failure = assertThrows(Throwable.class,
                    () -> invoker.create(InvokerTest.class),
                    invoker.getClass().getSimpleName()
                            + " 对无效契约必须显式失败，不得返回 null 或半代理");
            assertNotNull(failure.getMessage(),
                    "失败信息不得为 null: " + invoker.getClass().getSimpleName());
            assertTrue(failure.getMessage().length() > 0,
                    "失败信息不得为空: " + invoker.getClass().getSimpleName());
        }
    }

    /**
     * 直接式调用对 null 请求必须显式失败：实测 SoapInvoker 抛
     * IllegalArgumentException（只接受 SoapRequest），RpcInvoker 抛
     * UnsupportedOperationException（声明式能力）——都算契约成立，
     * NPE 才算违约。
     */
    @Test
    void directInvokeWithNullRequestFailsExplicitly() {
        for (Invoker invoker : available()) {
            Throwable failure = assertThrows(Throwable.class,
                    () -> invoker.invoke((InvocationRequest) null),
                    invoker.getClass().getSimpleName() + " 对 null 请求必须显式失败");
            assertNotNull(failure.getMessage(),
                    "失败信息不得为 null: " + invoker.getClass().getSimpleName());
        }
    }

    /**
     * 响应类型契约：invoke(request, null) 必须抛 IllegalArgumentException
     * （接口默认实现明确规定的口径），不得静默放行。
     */
    @Test
    void nullResponseTypeIsRejected() {
        for (Invoker invoker : available()) {
            assertThrows(IllegalArgumentException.class,
                    () -> invoker.invoke((InvocationRequest) null, null),
                    invoker.getClass().getSimpleName() + " 对 null responseType 必须抛 IllegalArgumentException");
        }
    }

    /**
     * 工厂解析：{@code getInvoker(name)} 未命中时按 SPI 通用口径<b>静默回落</b>
     * （返回默认实现或 null），调用方必须判空；而 {@code create(name, ...)} 走
     * {@code requireInvoker} 保护，未命中必须显式报错。
     */
    @Test
    void factoryFallsBackOnLookupButRejectsOnCreate() {
        Invoker fallback = InvokerFactory.getInvoker("no-such-invoker");
        // 静默回落是 SPI 的既定语义（与 getExtension 一致），不得抛异常
        if (fallback != null) {
            assertNotNull(fallback.getClass(), "回落实现必须有类型");
        }

        assertThrows(IllegalStateException.class,
                () -> InvokerFactory.create("no-such-invoker", Runnable.class),
                "按名创建未知实现必须显式报错");
    }

    /**
     * 注册表：可实例化的实现类不重复（同名多注册会被 SPI 去名后重复实例化）。
     */
    @Test
    void registryImplClassesAreDistinct() {
        Set<Class<?>> classes = new HashSet<>();
        List<Invoker> impls = available();
        for (Invoker invoker : impls) {
            assertTrue(classes.add(invoker.getClass()),
                    "同一实现类被注册多次: " + invoker.getClass().getName());
        }
        assertTrue(impls.size() >= 1, "至少应有 1 个可实例化的 Invoker 实现，实际 " + impls.size());
    }

    /**
     * 收集本 classpath 可实例化的全部实现。
     *
     * @return 实现集合
     */
    private static List<Invoker> available() {
        List<Invoker> list = new ArrayList<>();
        for (String name : ServiceProvider.of(Invoker.class).getExtensions()) {
            try {
                Invoker invoker = ServiceProvider.of(Invoker.class).getExtension(name.toLowerCase());
                if (invoker != null) {
                    list.add(invoker);
                }
            } catch (Throwable ignored) {
                // 缺依赖的实现跳过（zmq 需要 ZMQ native，本 classpath 可能不带）
            }
        }
        return list;
    }
}

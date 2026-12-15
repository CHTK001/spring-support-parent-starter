package com.chua.starter.common.support.api.policy;

import com.chua.common.support.application.GlobalSettingFactory;
import com.chua.starter.common.support.api.hotupdate.HotUpdateFlow;
import com.chua.starter.common.support.api.hotupdate.HotUpdateState;
import com.chua.starter.common.support.api.hotupdate.SettingHotUpdateRefresher;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.ApplicationEventPublisherAware;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 通用热更新门户测试：入口 = {@link HotUpdateFlow} 编排与 {@link PolicyCenter} 事件发布。
 *
 * <p>只经门户公开 API 断言业务结论：setting 资源经刷新器落字段（不直调 Upgrade）、
 * policy 资源整批回执、变更后发 {@link PolicyChangeEvent} 且审计带同一 traceId、
 * 无发布器时不拖垮保存。不 mock 产品逻辑。</p>
 */
class HotUpdatePortalTest {

    /**
     * setting 刷新器：整组资源落 GlobalSettingFactory 对应分组对象。
     */
    @Test
    void settingRefresherAppliesToGlobalSetting() {
        GlobalSettingFactory factory = GlobalSettingFactory.getInstance();
        // 用既有 config 分组对象（不存在时 register 会新建空实例，测试只断言字段回写）
        HotUpdateState state = new SettingHotUpdateRefresher().refresh(
                com.chua.starter.common.support.api.hotupdate.HotUpdateConfigAsset.single(
                        "setting:config", "codecRequestOpen", true, "save", "trace-setting-1"));
        assertTrue(state.applied(), "setting 刷新应已生效，实际 " + state.message());
        assertEquals("trace-setting-1", state.traceId());
        assertTrue(factory.get("config", "codecRequestOpen") != null
                        || factory.get("config", com.chua.starter.common.support.api.decode.ApiRequestDecodeSetting.class) != null,
                "刷新后 config 分组应可读到对象");
    }

    /**
     * Flow 编排：policy 资源经 parser 校验后由 refresher 逐键保存，非法值整批拒绝不落盘。
     */
    @Test
    void flowPolicyAssetValidatesThenRefreshes() {
        PolicyCenter center = new PolicyCenter(new MemoryPolicyStore());
        center.register(new com.chua.starter.common.support.api.policy.modules.CodecPolicyModule());
        HotUpdateFlow flow = new HotUpdateFlow();
        flow.setParser(new PolicyHotUpdateParser(center));
        flow.registerRefresher(new PolicyHotUpdateRefresher(center));

        HotUpdateState bad = flow.run("policy:codec",
                Map.of("CodecType", "rot13"), "trace-flow-bad");
        assertFalse(bad.applied(), "非法算法必须在校验阶段拒绝");
        assertEquals("trace-flow-bad", bad.traceId());
        assertEquals(null, center.get("codec", "CodecType"), "被拒值不得落盘");

        HotUpdateState ok = flow.run("policy:codec",
                Map.of("CodecType", "aes"), "trace-flow-ok");
        assertTrue(ok.applied(), "合法资源应整批生效，实际 " + ok.message());
        assertEquals("aes", center.get("codec", "CodecType"));
    }

    /**
     * 事件发布：save 后收到 PolicyChangeEvent，审计 traceId 与事件一致。
     */
    @Test
    void savePublishesChangeEventWithSameTrace() {
        PolicyCenter center = new PolicyCenter(new MemoryPolicyStore());
        center.register(new com.chua.starter.common.support.api.policy.modules.CorsPolicyModule(
                new com.chua.starter.common.support.api.cors.ApiCorsProperties()));
        List<PolicyChangeEvent> events = new ArrayList<>();
        center.setApplicationEventPublisher((ApplicationEventPublisher) event -> {
            if (event instanceof PolicyChangeEvent change) {
                events.add(change);
            }
        });
        PolicyTraceContext.bind("trace-event-1");
        try {
            center.save("cors", "allowedMethods", List.of("GET"), "list", "");
        } finally {
            PolicyTraceContext.unbind();
        }
        assertEquals(1, events.size(), "一次保存应恰好发一个变更事件");
        PolicyChangeEvent event = events.get(0);
        assertEquals("cors", event.getModule());
        assertEquals("allowedMethods", event.getConfigKey());
        assertEquals("save", event.getAction());
        assertTrue(event.isApplied(), "事件应如实带生效状态");
        assertEquals("trace-event-1", event.getTraceId());
        List<PolicyAuditEntry> audit = center.auditLog(10);
        assertEquals(1, audit.size());
        assertEquals("trace-event-1", audit.get(0).traceId(),
                "审计与事件应共用同一 traceId 串联");
    }

    /**
     * 无事件发布器（纯内存装配）时保存不抛错、审计照常。
     */
    @Test
    void saveWithoutPublisherStillAudits() {
        PolicyCenter center = new PolicyCenter(new MemoryPolicyStore());
        center.register(new com.chua.starter.common.support.api.policy.modules.CorsPolicyModule(
                new com.chua.starter.common.support.api.cors.ApiCorsProperties()));
        PolicyApplyResult result = center.save("cors", "allowedMethods", List.of("POST"), "list", "");
        assertTrue(result.applied());
        assertEquals(1, center.auditLog(10).size());
    }
}

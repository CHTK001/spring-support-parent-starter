package com.chua.starter.asynctask.support.lazy;

import com.chua.common.support.lang.code.ReturnResult;
import com.chua.common.support.task.lazy.LazyRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link LazyTaskController} / {@link LazyTaskService} 门户测试：围绕任务中心 REST 端点验证 Lazy 聚合业务结论。
 *
 * <p>门户入口：{@link LazyTaskController} 的 HTTP 映射方法（/v2/task/lazy/**）；
 * 底层使用真实 utils {@code TaskPortal} / {@code LazyTask} 与内置车闸/门禁 SPI 插件、map/json/bean 转换器。</p>
 * <p>业务结论：插件清单真实可发现；常驻任务按窗口去重排序并可 peek/flush/查看批次；
 * 自动窗口按真实定时器输出批次；关闭后拒绝写入且移除后不可查询；
 * 一次性聚合不产生常驻任务并正确返回有序唯一记录；非法入参返回业务错误且无副作用。</p>
 * <p>替身边界：无外部依赖、无 mock；任务注册表为真实内存实现，自动窗口测试等待真实调度器回调。</p>
 * <p>验证命令：{@code mvn -o -f spring-support-parent-starter/pom.xml -pl spring-support-asynctask-starter
 * test -Dtest=LazyTaskControllerTest -Dmaven.test.skip=false -DskipTests=false}。</p>
 *
 * @author CH
 * @since 4.0.0.52
 */
class LazyTaskControllerTest {

    /**
     * 被测服务
     */
    private LazyTaskService service;

    /**
     * 被测控制器
     */
    private LazyTaskController controller;

    @BeforeEach
    void setUp() {
        service = new LazyTaskService();
        controller = new LazyTaskController(service);
    }

    @AfterEach
    void tearDown() {
        service.close();
    }

    /**
     * 插件与转换器清单来自真实 SPI 发现，前端可据此渲染自动路由与选择项。
     */
    @Test
    void pluginsAndConvertersExposeBuiltInSpi() {
        ReturnResult<List<String>> plugins = controller.plugins();
        assertSuccess(plugins);
        assertTrue(plugins.getData().containsAll(List.of("barrier-gate", "access-control")),
                "事件插件清单必须包含内置车闸与门禁插件，实际: " + plugins.getData());

        ReturnResult<List<String>> converters = controller.converters();
        assertSuccess(converters);
        assertTrue(converters.getData().containsAll(List.of("map", "json", "bean")),
                "转换器清单必须包含内置 map/json/bean，实际: " + converters.getData());
    }

    /**
     * 创建任务 → 投递乱序重复记录 → peek 不清空 → flush 按事件时间升序输出并捕获批次。
     */
    @Test
    void taskLifecycleDeduplicatesOrdersFlushesAndCapturesBatch() {
        ReturnResult<LazyTaskView> created = controller.create(new LazyTaskCreateRequest(
                "lazy-api-1", "barrier-gate", null, 60_000L, 100, false));
        assertSuccess(created);
        LazyTaskView view = created.getData();
        assertEquals("lazy-api-1", view.taskId());
        assertEquals("barrier-gate", view.plugin());
        assertEquals("auto", view.converter());
        assertEquals(60_000L, view.windowMillis());
        assertEquals(100, view.maxRecords());
        assertFalse(view.autoFlush());
        assertFalse(view.closed());
        assertEquals(0, view.batchCount());

        ReturnResult<LazyTaskView> added = controller.addRecords("lazy-api-1", new LazyTaskAddRequest(List.of(
                barrier("粤B12345", "pass", "2026-12-24 10:00:02", "a2"),
                barrier("粤B12345", "pass", "2026-12-24 10:00:00", "a1"),
                barrier("粤B12345", "pass", "2026-12-24 10:00:00", "a1"))));
        assertSuccess(added);
        assertEquals(3, added.getData().stats().received());
        assertEquals(2, added.getData().stats().accepted());
        assertEquals(1, added.getData().stats().duplicates());
        assertEquals(2, added.getData().stats().pending());
        assertEquals(0, added.getData().batchCount(), "未 flush 时不应产生输出批次");

        ReturnResult<LazyTaskRecordsView> peeked = controller.peek("lazy-api-1");
        assertSuccess(peeked);
        assertEquals(List.of("a1", "a2"), keys(peeked.getData().records()));
        assertEquals(2, peeked.getData().stats().pending(), "peek 不得清空窗口");

        ReturnResult<LazyTaskRecordsView> flushed = controller.flush("lazy-api-1");
        assertSuccess(flushed);
        assertEquals(List.of("a1", "a2"), keys(flushed.getData().records()));
        assertEquals(2, flushed.getData().stats().emitted());
        assertEquals(1, flushed.getData().stats().flushes());
        assertEquals(0, flushed.getData().stats().pending());

        ReturnResult<List<LazyTaskBatchView>> batches = controller.batches("lazy-api-1");
        assertSuccess(batches);
        assertEquals(1, batches.getData().size());
        assertEquals(1L, batches.getData().get(0).seq());
        assertEquals(List.of("a1", "a2"), keys(batches.getData().get(0).records()));

        ReturnResult<LazyTaskView> detail = controller.detail("lazy-api-1");
        assertSuccess(detail);
        assertEquals(1, detail.getData().batchCount());
        assertEquals(1L, detail.getData().batchTotal());
        assertEquals(0, detail.getData().stats().pending());
    }

    /**
     * 自动窗口：真实定时器到期后输出批次，下一批数据开启新窗口并产生第二个批次。
     */
    @Test
    void autoWindowFlushesRealBatchesOnSchedule() throws Exception {
        ReturnResult<LazyTaskView> created = controller.create(new LazyTaskCreateRequest(
                "lazy-auto-1", "barrier-gate", null, 80L, 100, true));
        assertSuccess(created);
        assertTrue(created.getData().autoFlush());

        assertSuccess(controller.addRecords("lazy-auto-1", new LazyTaskAddRequest(
                barrier("粤B00001", "pass_in", "2026-12-24 10:00:00", "t1"))));
        List<LazyTaskBatchView> first = awaitBatches("lazy-auto-1", 1);
        assertEquals(List.of("t1"), keys(first.get(0).records()));

        assertSuccess(controller.addRecords("lazy-auto-1", new LazyTaskAddRequest(
                barrier("粤B00002", "pass_out", "2026-12-24 10:00:05", "t2"))));
        List<LazyTaskBatchView> second = awaitBatches("lazy-auto-1", 2);
        assertEquals(List.of("t2"), keys(second.get(0).records()));

        ReturnResult<LazyTaskView> detail = controller.detail("lazy-auto-1");
        assertSuccess(detail);
        assertEquals(2L, detail.getData().stats().emitted());
        assertEquals(2L, detail.getData().stats().flushes());
        assertEquals(0, detail.getData().stats().pending());
    }

    /**
     * 关闭任务：剩余记录作为最后一批输出，关闭后写入/flush 被拒绝；移除后不可查询。
     */
    @Test
    void closeKeepsInspectionAndRejectsWritesUntilDeleted() {
        assertSuccess(controller.create(new LazyTaskCreateRequest(
                "lazy-close-1", "access-control", null, 60_000L, 100, false)));
        assertSuccess(controller.addRecords("lazy-close-1", new LazyTaskAddRequest(
                access("C001", "刷卡开门", "2026-12-24 09:00:00", "e1"))));

        ReturnResult<LazyTaskView> closed = controller.close("lazy-close-1");
        assertSuccess(closed);
        assertTrue(closed.getData().closed());
        assertEquals(1L, closed.getData().stats().emitted());
        assertEquals(1, closed.getData().batchCount(), "关闭时剩余窗口记录必须作为最后一批输出");

        ReturnResult<LazyTaskRecordsView> closedPeek = controller.peek("lazy-close-1");
        assertSuccess(closedPeek, "关闭任务仍可查看最终窗口（应为空，因为 close 已转成最终批次）");
        assertTrue(closedPeek.getData().records().isEmpty());
        assertEquals(1L, closedPeek.getData().stats().emitted());

        ReturnResult<LazyTaskView> addAfterClose = controller.addRecords("lazy-close-1", new LazyTaskAddRequest(
                access("C001", "刷卡开门", "2026-12-24 09:00:05", "e2")));
        assertIllegal(addAfterClose, "已关闭");
        assertNull(addAfterClose.getData());

        ReturnResult<LazyTaskRecordsView> flushAfterClose = controller.flush("lazy-close-1");
        assertIllegal(flushAfterClose, "已关闭");
        assertNull(flushAfterClose.getData());

        assertSuccess(controller.close("lazy-close-1"), "重复关闭必须幂等");

        ReturnResult<Boolean> deleted = controller.deleteTask("lazy-close-1");
        assertSuccess(deleted);
        assertTrue(deleted.getData());
        ReturnResult<LazyTaskView> missing = controller.detail("lazy-close-1");
        assertIllegal(missing, "不存在");
        ReturnResult<List<LazyTaskBatchView>> batches = controller.batches("lazy-close-1");
        assertIllegal(batches, "不存在");
    }

    /**
     * 一次性聚合：同时接受 Map 与 JSON 文本输入，返回去重排序结果且不创建常驻任务。
     */
    @Test
    void aggregateEndpointReturnsOrderedUniqueRecordsWithoutCreatingTask() {
        List<Object> data = List.of(
                barrier("粤B12345", "pass", "2026-12-24 10:00:02", "a2"),
                "{\"plateNo\":\"粤B12345\",\"eventType\":\"pass\",\"passTime\":\"2026-12-24 10:00:00\","
                        + "\"externalId\":\"a1\",\"gateId\":\"G1\"}",
                barrier("粤B12345", "pass", "2026-12-24 10:00:00", "a1"));
        ReturnResult<List<LazyRecord>> result = controller.aggregate(new LazyTaskAggregateRequest(
                "barrier-gate", null, 60_000L, 100, data));
        assertSuccess(result);
        assertEquals(List.of("a1", "a2"), keys(result.getData()));
        assertEquals("粤B12345", result.getData().get(0).id());
        assertEquals("G1", result.getData().get(0).source());
        assertTrue(controller.tasks().getData().isEmpty(), "一次性聚合不得创建常驻任务");
    }

    /**
     * 非法入参与未知任务返回可读业务错误且不产生副作用。
     */
    @Test
    void invalidRequestsFailWithBusinessErrorAndNoSideEffects() {
        assertSuccess(controller.create(new LazyTaskCreateRequest(
                "lazy-dup-1", "barrier-gate", null, 1000L, 10, false)));

        ReturnResult<LazyTaskView> duplicate = controller.create(new LazyTaskCreateRequest(
                "lazy-dup-1", "barrier-gate", null, 1000L, 10, false));
        assertIllegal(duplicate, "已存在");

        ReturnResult<LazyTaskView> unknownPlugin = controller.create(new LazyTaskCreateRequest(
                "lazy-bad-1", "no-such-plugin", null, 1000L, 10, false));
        assertIllegal(unknownPlugin, "未注册");

        ReturnResult<LazyTaskView> badWindow = controller.create(new LazyTaskCreateRequest(
                "lazy-bad-2", "barrier-gate", null, 0L, 10, false));
        assertIllegal(badWindow, "windowMillis");

        ReturnResult<LazyTaskView> addUnknown = controller.addRecords("no-such-task", new LazyTaskAddRequest(
                barrier("粤B1", "pass", "2026-12-24 10:00:00", "x1")));
        assertIllegal(addUnknown, "不存在");
        ReturnResult<LazyTaskRecordsView> flushUnknown = controller.flush("no-such-task");
        assertIllegal(flushUnknown, "不存在");
        ReturnResult<Boolean> deleteUnknown = controller.deleteTask("no-such-task");
        assertIllegal(deleteUnknown, "不存在");
        ReturnResult<List<LazyRecord>> aggregateUnknown = controller.aggregate(new LazyTaskAggregateRequest(
                "no-such-plugin", null, null, null, List.of()));
        assertIllegal(aggregateUnknown, "未注册");

        ReturnResult<List<LazyTaskView>> tasks = controller.tasks();
        assertSuccess(tasks);
        assertEquals(1, tasks.getData().size(), "非法请求不得新增或删除任务");
        assertEquals("lazy-dup-1", tasks.getData().get(0).taskId());
    }

    /**
     * 组装车闸原始数据。
     *
     * @param plateNo    车牌号
     * @param eventType  事件类型
     * @param passTime   通行时间
     * @param externalId 外部事件 ID
     * @return 原始 Map
     */
    private static Map<String, Object> barrier(String plateNo, String eventType, String passTime, String externalId) {
        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("plateNo", plateNo);
        raw.put("eventType", eventType);
        raw.put("passTime", passTime);
        raw.put("externalId", externalId);
        raw.put("gateId", "G1");
        return raw;
    }

    /**
     * 组装门禁原始数据。
     *
     * @param cardNo     卡号
     * @param eventType  事件类型
     * @param occurredAt 发生时间
     * @param externalId 外部事件 ID
     * @return 原始 Map
     */
    private static Map<String, Object> access(String cardNo, String eventType, String occurredAt, String externalId) {
        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("cardNo", cardNo);
        raw.put("eventType", eventType);
        raw.put("occurredAt", occurredAt);
        raw.put("externalId", externalId);
        raw.put("doorId", "D1");
        return raw;
    }

    /**
     * 提取记录幂等键序列。
     *
     * @param records 记录列表
     * @return 幂等键列表
     */
    private static List<String> keys(List<LazyRecord> records) {
        return records.stream().map(LazyRecord::idempotencyKey).toList();
    }

    /**
     * 轮询直到指定任务至少保留 expected 个批次。
     *
     * @param taskId   任务标识
     * @param expected 期望批次数
     * @return 批次列表
     */
    private List<LazyTaskBatchView> awaitBatches(String taskId, int expected) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 2000L;
        List<LazyTaskBatchView> batches = List.of();
        while (System.currentTimeMillis() < deadline) {
            ReturnResult<List<LazyTaskBatchView>> result = controller.batches(taskId);
            if (result.getData() != null && result.getData().size() >= expected) {
                batches = result.getData();
                break;
            }
            Thread.sleep(20L);
        }
        assertTrue(batches.size() >= expected,
                "等待自动窗口输出超时：期望至少 " + expected + " 个批次，实际 " + batches.size());
        return batches;
    }

    /**
     * 断言成功信封。
     *
     * @param result 返回结果
     */
    private static void assertSuccess(ReturnResult<?> result) {
        assertNotNull(result);
        assertEquals("00000", result.getCode(), "期望成功信封，实际: " + result.getMsg());
    }

    /**
     * 断言成功信封（带提示信息）。
     *
     * @param result 返回结果
     * @param message 断言提示
     */
    private static void assertSuccess(ReturnResult<?> result, String message) {
        assertNotNull(result, message);
        assertEquals("00000", result.getCode(), message + "，实际: " + result.getMsg());
    }

    /**
     * 断言业务失败信封并包含指定可读原因。
     *
     * @param result  返回结果
     * @param message 期望包含的原因片段
     */
    private static void assertIllegal(ReturnResult<?> result, String message) {
        assertNotNull(result);
        assertFalse("00000".equals(result.getCode()), "期望业务失败信封，实际成功: " + result.getData());
        assertTrue(result.getMsg() != null && result.getMsg().contains(message),
                "失败原因必须包含「" + message + "」，实际: " + result.getMsg());
    }
}

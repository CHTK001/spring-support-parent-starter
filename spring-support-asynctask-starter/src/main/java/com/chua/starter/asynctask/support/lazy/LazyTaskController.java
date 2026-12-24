package com.chua.starter.asynctask.support.lazy;

import com.chua.common.support.lang.code.ReturnResult;
import com.chua.common.support.task.lazy.LazyRecord;
import com.chua.common.support.task.lazy.TaskPortal;
import com.chua.starter.common.support.annotations.Permission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Lazy 聚合任务 REST 端点（任务中心）。
 *
 * <p>提供 SPI 插件/转换器发现、常驻任务生命周期（创建 / 查询 / 投递 / peek / flush /
 * batches / 关闭 / 移除）与一次性聚合入口。所有规则（窗口、去重、排序、插件规范化）
 * 均由 utils 层 {@link TaskPortal} / {@code LazyTask} 实现，本控制器只做 HTTP 适配与
 * 业务错误信封转换。</p>
 *
 * <p>常驻任务与批次保存在本进程内存中（多实例不共享），用于任务中心控制台与联调演示；
 * 进程重启后内存任务清空。</p>
 *
 * @author CH
 * @since 4.0.0.52
 */
@RestController
@RequestMapping("/v2/task/lazy")
@Tag(name = "Lazy 聚合任务")
public class LazyTaskController {

    /**
     * Lazy 任务服务
     */
    private final LazyTaskService lazyTaskService;

    /**
     * 构造控制器。
     *
     * @param lazyTaskService Lazy 任务服务
     */
    public LazyTaskController(LazyTaskService lazyTaskService) {
        this.lazyTaskService = lazyTaskService;
    }

    /**
     * 已注册的事件插件名清单。
     *
     * @return 插件名列表（小写）
     */
    @Operation(summary = "Lazy 事件插件清单")
    @GetMapping("/plugins")
    public ReturnResult<List<String>> plugins() {
        return ReturnResult.ok(List.copyOf(TaskPortal.plugins()));
    }

    /**
     * 已注册的数据转换器名清单。
     *
     * @return 转换器名列表（小写）
     */
    @Operation(summary = "Lazy 数据转换器清单")
    @GetMapping("/converters")
    public ReturnResult<List<String>> converters() {
        return ReturnResult.ok(List.copyOf(TaskPortal.converters()));
    }

    /**
     * 当前内存中的 Lazy 任务列表。
     *
     * @return 任务列表
     */
    @Operation(summary = "Lazy 任务列表")
    @GetMapping("/tasks")
    public ReturnResult<List<LazyTaskView>> tasks() {
        return ReturnResult.ok(lazyTaskService.list());
    }

    /**
     * 创建 Lazy 聚合任务。
     *
     * @param request 创建请求
     * @return 任务视图
     */
    @Operation(summary = "创建 Lazy 聚合任务")
    @PostMapping("/tasks")
    @Permission("admin")
    public ReturnResult<LazyTaskView> create(@RequestBody LazyTaskCreateRequest request) {
        try {
            return ReturnResult.ok(lazyTaskService.create(request));
        } catch (IllegalArgumentException | IllegalStateException ex) {
            return illegal(ex);
        }
    }

    /**
     * 查询单个 Lazy 任务。
     *
     * @param taskId 任务标识
     * @return 任务视图
     */
    @Operation(summary = "Lazy 任务详情")
    @GetMapping("/tasks/{taskId}")
    public ReturnResult<LazyTaskView> detail(@PathVariable String taskId) {
        try {
            return ReturnResult.ok(lazyTaskService.detail(taskId));
        } catch (IllegalArgumentException | IllegalStateException ex) {
            return illegal(ex);
        }
    }

    /**
     * 向 Lazy 任务投递原始数据。
     *
     * @param taskId  任务标识
     * @param request 投递请求
     * @return 更新后的任务视图
     */
    @Operation(summary = "投递 Lazy 聚合数据")
    @PostMapping("/tasks/{taskId}/records")
    @Permission("admin")
    public ReturnResult<LazyTaskView> addRecords(@PathVariable String taskId,
                                                 @RequestBody LazyTaskAddRequest request) {
        try {
            return ReturnResult.ok(lazyTaskService.add(taskId, request));
        } catch (IllegalArgumentException | IllegalStateException ex) {
            return illegal(ex);
        }
    }

    /**
     * 惰性查看当前窗口记录（不清空窗口）。
     *
     * @param taskId 任务标识
     * @return 当前窗口记录与统计
     */
    @Operation(summary = "查看 Lazy 当前窗口")
    @GetMapping("/tasks/{taskId}/peek")
    public ReturnResult<LazyTaskRecordsView> peek(@PathVariable String taskId) {
        try {
            return ReturnResult.ok(lazyTaskService.peek(taskId));
        } catch (IllegalArgumentException | IllegalStateException ex) {
            return illegal(ex);
        }
    }

    /**
     * 输出当前窗口记录并清空窗口。
     *
     * @param taskId 任务标识
     * @return 输出记录与统计
     */
    @Operation(summary = "输出 Lazy 当前窗口")
    @PostMapping("/tasks/{taskId}/flush")
    @Permission("admin")
    public ReturnResult<LazyTaskRecordsView> flush(@PathVariable String taskId) {
        try {
            return ReturnResult.ok(lazyTaskService.flush(taskId));
        } catch (IllegalArgumentException | IllegalStateException ex) {
            return illegal(ex);
        }
    }

    /**
     * 查询任务保留的输出批次（最近批次优先）。
     *
     * @param taskId 任务标识
     * @return 批次列表
     */
    @Operation(summary = "Lazy 输出批次")
    @GetMapping("/tasks/{taskId}/batches")
    public ReturnResult<List<LazyTaskBatchView>> batches(@PathVariable String taskId) {
        try {
            return ReturnResult.ok(lazyTaskService.batches(taskId));
        } catch (IllegalArgumentException | IllegalStateException ex) {
            return illegal(ex);
        }
    }

    /**
     * 关闭任务（幂等，任务保留在列表供查看）。
     *
     * @param taskId 任务标识
     * @return 关闭后的任务视图
     */
    @Operation(summary = "关闭 Lazy 任务")
    @PostMapping("/tasks/{taskId}/close")
    @Permission("admin")
    public ReturnResult<LazyTaskView> close(@PathVariable String taskId) {
        try {
            return ReturnResult.ok(lazyTaskService.close(taskId));
        } catch (IllegalArgumentException | IllegalStateException ex) {
            return illegal(ex);
        }
    }

    /**
     * 移除任务（未关闭则先关闭，随后从内存注册表删除）。
     *
     * @param taskId 任务标识
     * @return true
     */
    @Operation(summary = "移除 Lazy 任务")
    @DeleteMapping("/tasks/{taskId}")
    @Permission("admin")
    public ReturnResult<Boolean> deleteTask(@PathVariable String taskId) {
        try {
            return ReturnResult.ok(lazyTaskService.delete(taskId));
        } catch (IllegalArgumentException | IllegalStateException ex) {
            return illegal(ex);
        }
    }

    /**
     * 一次性聚合：不创建常驻任务，直接对输入做去重排序并返回结果。
     *
     * @param request 聚合请求
     * @return 有序唯一记录
     */
    @Operation(summary = "一次性 Lazy 聚合")
    @PostMapping("/aggregate")
    public ReturnResult<List<LazyRecord>> aggregate(@RequestBody LazyTaskAggregateRequest request) {
        try {
            return ReturnResult.ok(lazyTaskService.aggregate(request));
        } catch (IllegalArgumentException | IllegalStateException ex) {
            return illegal(ex);
        }
    }

    /**
     * 将业务异常转为非法请求信封。
     *
     * @param ex 业务异常
     * @param <T> 数据泛型
     * @return 失败信封
     */
    private static <T> ReturnResult<T> illegal(RuntimeException ex) {
        String message = ex.getMessage();
        return ReturnResult.illegal(message == null || message.isBlank() ? "Lazy 聚合任务操作失败" : message);
    }
}

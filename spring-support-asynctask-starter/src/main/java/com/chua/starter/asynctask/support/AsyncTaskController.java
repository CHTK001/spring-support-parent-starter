package com.chua.starter.asynctask.support;

import com.chua.asynctask.HandlerSnapshot;
import com.chua.asynctask.TaskEngine;
import com.chua.asynctask.runtime.OnConflict;
import com.chua.asynctask.runtime.Task;
import com.chua.asynctask.runtime.TaskSpec;
import com.chua.asynctask.runtime.TaskState;
import com.chua.asynctask.spi.TaskResult;
import com.chua.asynctask.store.TaskSnapshot;
import com.chua.common.support.lang.code.ReturnResult;
import com.chua.starter.common.support.annotations.Permission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 异步任务查询接口（只读）。
 *
 * <p>提交入口由业务模块持有（各自的归属、鉴权与参数校验差异大），本控制器只暴露
 * 通用查询：任务快照、按链路查询、最近记录、处理器清单与引擎统计。</p>
 *
 * @since 4.0.0.51
 * @author CH
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/v2/asynctask")
@Tag(name = "异步任务")
public class AsyncTaskController {

    /**
     * 任务引擎
     */
    private final TaskEngine taskEngine;

    /**
     * 任务快照。
     *
     * <p>返回 {@link TaskSnapshot} 而不是 {@link Task}：{@code Task} 的访问器是
     * {@code taskId()} 这类非 getter 方法，Jackson 默认序列化会得到空对象。</p>
     *
     * @param taskId 任务标识
     * @return 任务
     */
    @Operation(summary = "任务快照")
    @GetMapping("/{taskId}")
    public ReturnResult<TaskSnapshot> detail(@PathVariable String taskId) {
        return taskEngine.find(taskId)
                .map(task -> ReturnResult.ok(toSnapshot(task)))
                .orElseGet(() -> ReturnResult.illegal("任务不存在: " + taskId));
    }

    /**
     * 按链路查询。
     *
     * @param taskTraceId 链路标识
     * @return 任务列表
     */
    @Operation(summary = "按链路查询任务")
    @GetMapping("/trace/{taskTraceId}")
    public ReturnResult<List<TaskSnapshot>> trace(@PathVariable String taskTraceId) {
        return ReturnResult.ok(taskEngine.list(taskTraceId).stream().map(AsyncTaskController::toSnapshot).toList());
    }

    /**
     * 最近记录。
     *
     * @param limit 条数
     * @return 任务列表
     */
    @Operation(summary = "最近任务")
    @GetMapping("/recent")
    public ReturnResult<List<TaskSnapshot>> recent(@RequestParam(defaultValue = "20") int limit) {
        return ReturnResult.ok(taskEngine.recent(limit).stream().map(AsyncTaskController::toSnapshot).toList());
    }

    /**
     * 已注册处理器。
     *
     * @return 名称列表
     */
    @Operation(summary = "已注册处理器")
    @GetMapping("/handlers")
    public ReturnResult<List<String>> handlers() {
        return ReturnResult.ok(List.copyOf(taskEngine.handlerNames()));
    }

    /**
     * 引擎统计。
     *
     * @return 统计
     */
    @Operation(summary = "引擎统计")
    @GetMapping("/stats")
    public ReturnResult<com.chua.asynctask.TaskEngineStats> stats() {
        return ReturnResult.ok(taskEngine.stats());
    }

    /**
     * 请求取消。
     *
     * @param taskId 任务标识
     * @return 受理结果
     */
    @Operation(summary = "请求取消任务")
    @PostMapping("/{taskId}/cancel")
    public ReturnResult<Boolean> cancel(@PathVariable String taskId) {
        boolean moved = taskEngine.cancel(taskId);
        if (!moved) {
            return ReturnResult.illegal("任务不存在或已是终态: " + taskId);
        }
        return ReturnResult.ok(Boolean.TRUE);
    }

    /**
     * 任务状态快捷查询。
     *
     * @param taskId 任务标识
     * @return 状态
     */
    @Operation(summary = "任务状态")
    @GetMapping("/{taskId}/state")
    public ReturnResult<TaskState> state(@PathVariable String taskId) {
        return taskEngine.find(taskId)
                .map(task -> ReturnResult.ok(task.state()))
                .orElseGet(() -> ReturnResult.illegal("任务不存在: " + taskId));
    }

    /**
     * 通用提交（运维 / 控制台）。
     *
     * <p>业务模块的面向用户入口建议自己封装（归属、参数校验、幂等键差异大），
     * 这里只给受管理员权限保护的通用入口。</p>
     *
     * @param request 提交请求
     * @return 受理回执
     */
    @Operation(summary = "提交异步任务")
    @PostMapping("/submit")
    @Permission("admin")
    public ReturnResult<com.chua.asynctask.TaskRef> submit(@RequestBody AsyncTaskSubmitRequest request) {
        if (request == null) {
            return ReturnResult.illegal("请求不能为空");
        }
        boolean script = request.scriptType() != null && !request.scriptType().isBlank();
        if (!script && (request.handler() == null || request.handler().isBlank())) {
            return ReturnResult.illegal("handler 与 scriptType 必须提供其一");
        }
        if (!script && !taskEngine.handlerNames().contains(request.handler())) {
            return ReturnResult.illegal("处理器未注册: " + request.handler());
        }
        TaskSpec.Builder builder = script
                ? TaskSpec.builder("script:" + request.scriptType())
                        .script(request.scriptType(), request.scriptSource())
                : TaskSpec.builder(request.handler());
        TaskSpec spec = builder
                .param(request.param())
                .delayMillis(request.delayMs() == null ? 0L : request.delayMs())
                .timeoutMillis(request.timeoutMs() == null ? 0L : request.timeoutMs())
                .replay(request.replay() == null ? 1 : request.replay())
                .exclusiveKey(request.exclusiveKey())
                .onConflict(Boolean.FALSE.equals(request.skipOnConflict())
                        ? OnConflict.REJECT : OnConflict.SKIP)
                .idempotencyKey(request.idempotencyKey())
                .handlerConcurrency(request.handlerConcurrency() == null ? 0 : request.handlerConcurrency())
                .nextTaskId(request.nextTaskId())
                .pipelineId(request.pipelineId())
                .build();
        return ReturnResult.ok(taskEngine.submit(spec));
    }

    /**
     * 脚本引擎清单（宿主实际装了的）。
     *
     * @return 引擎名列表（大写，SPI 约定）
     */
    @Operation(summary = "脚本引擎清单")
    @GetMapping("/engines")
    public ReturnResult<List<String>> engines() {
        return ReturnResult.ok(List.copyOf(com.chua.asynctask.script.ScriptTaskHandler.engines()));
    }

    /**
     * 处理器指标。
     *
     * @return 按处理器聚合的指标快照
     */
    @Operation(summary = "处理器指标")
    @GetMapping("/metrics")
    public ReturnResult<List<HandlerSnapshot>> metrics() {
        return ReturnResult.ok(taskEngine.metrics().all());
    }

    /**
     * 任务 → 台账快照（JSON 友好）。
     *
     * <p>节点与提交人由台账持久化层回填，运行态任务没有这两项信息，留空。</p>
     *
     * @param task 任务
     * @return 快照
     */
    private static TaskSnapshot toSnapshot(Task task) {
        TaskResult result = task.result();
        return new TaskSnapshot(
                task.taskId(),
                task.taskTraceId(),
                task.parentTaskId(),
                task.spec().handlerName(),
                task.spec().param(),
                task.state(),
                task.attempt(),
                task.spec().replay(),
                task.depth(),
                task.planAt(),
                task.createdAt(),
                task.startAt(),
                task.finishAt(),
                task.costMs(),
                task.error(),
                result == null ? null : result.payload(),
                null,
                null,
                task.spec().tags());
    }
}

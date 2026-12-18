package com.chua.starter.taskdistribution.support.controller;

import com.chua.asynctask.dispatch.LocalTaskDispatchClient;
import com.chua.asynctask.dispatch.TaskDispatchRequest;
import com.chua.common.support.lang.json.Json;
import com.chua.common.support.taskdistribution.dispatcher.DispatcherProvider;
import com.chua.common.support.taskdistribution.manager.TaskManager;
import com.chua.common.support.taskdistribution.task.Task;
import com.chua.common.support.taskdistribution.task.TaskResult;
import com.chua.common.support.taskdistribution.task.TaskStatus;
import com.chua.starter.taskdistribution.support.properties.TaskDistributionProperties;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 任务分发「机器对机器」接口。
 *
 * <p>只服务远端工作节点与派发节点之间的协作（{@code HttpTaskDispatchClient} /
 * {@code ResultWriteBack} 的协议对端），共四个端点：提交、状态、取消、结果写回。
 * 这些端点没有 OAuth 用户身份，因此不加 {@code @Permission}，只靠
 * {@code plugin.taskdistribution.token}（{@code X-Task-Token}）或本机回环闸门鉴权。</p>
 *
 * <p><b>人机管理面已退役（2026-12-18）</b>：任务清单、详情、新建、暂停/恢复、删除、
 * 节点清单/踢除与 SSE 实时推送（{@code /stream}）随旧任务派发页面一并下线，
 * 人类侧改用 {@code /v2/asynctask/**}。这里保留的路径与响应字段是远端节点的既有协议，
 * 改动会打断在线的工作节点。</p>
 *
 * @since 4.0.0.42
 * @author CH
 */
@Slf4j
@RestController
@RequestMapping("/v2/taskdistribution")
@Tag(name = "任务分发（机器接口）")
public class TaskDistributionController {

    /**
     * 任务管理器
     */
    private final TaskManager taskManager;

    /**
     * 本机派发客户端（工作端提交入口，不再二次路由）
     */
    private final LocalTaskDispatchClient localTaskDispatchClient;

    /**
     * 派发提供者（取消任务时同步中断在途派发）
     */
    private final DispatcherProvider dispatcherProvider;

    /**
     * 任务分发配置
     */
    private final TaskDistributionProperties properties;

    /**
     * 构造。
     *
     * @param taskManager             任务管理器
     * @param localTaskDispatchClient 本机派发客户端
     * @param dispatcherProvider      派发提供者
     * @param properties              任务分发配置
     */
    public TaskDistributionController(TaskManager taskManager,
                                      LocalTaskDispatchClient localTaskDispatchClient,
                                      DispatcherProvider dispatcherProvider,
                                      TaskDistributionProperties properties) {
        this.taskManager = taskManager;
        this.localTaskDispatchClient = localTaskDispatchClient;
        this.dispatcherProvider = dispatcherProvider;
        this.properties = properties;
    }

    /**
     * 提交派发任务（工作端入口，远端派发客户端调用）。
     *
     * @param body    派发请求（{@code TaskDispatchRequest} JSON）
     * @param token   访问令牌
     * @param request HTTP 请求
     * @return 受理结果（含 taskId）
     */
    @PostMapping("/task/submit")
    @Operation(summary = "提交派发任务（工作端入口）")
    public ResponseEntity<Map<String, Object>> submitTask(@RequestBody Map<String, Object> body,
                                                          @RequestHeader(value = "X-Task-Token", required = false) String token,
                                                          HttpServletRequest request) {
        Map<String, Object> result = new LinkedHashMap<>();
        String reject = authError(token, request);
        if (reject != null) {
            result.put("success", false);
            result.put("message", reject);
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(result);
        }
        try {
            TaskDispatchRequest dispatchRequest = TaskDispatchRequest.fromJson(Json.toJson(body));
            String taskId = localTaskDispatchClient.submit(dispatchRequest);
            result.put("success", true);
            result.put("taskId", taskId);
            result.put("status", TaskStatus.PENDING.name());
            return ResponseEntity.ok(result);
        } catch (RuntimeException error) {
            result.put("success", false);
            result.put("message", error.getMessage());
            return ResponseEntity.badRequest().body(result);
        }
    }

    /**
     * 查询任务状态与结果（机器入口，按令牌鉴权）。
     *
     * <p>远端派发客户端没有平台用户身份，因此单独提供令牌鉴权的状态入口。</p>
     *
     * @param taskId  任务标识
     * @param token   访问令牌
     * @param request HTTP 请求
     * @return 状态与结果
     */
    @GetMapping("/task/{taskId}/status")
    @Operation(summary = "查询任务状态（机器入口）")
    public ResponseEntity<Map<String, Object>> taskStatus(@PathVariable String taskId,
                                                          @RequestHeader(value = "X-Task-Token", required = false) String token,
                                                          HttpServletRequest request) {
        Map<String, Object> result = new LinkedHashMap<>();
        String reject = authError(token, request);
        if (reject != null) {
            result.put("success", false);
            result.put("message", reject);
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(result);
        }
        Task<?> task = taskManager.getTask(taskId);
        TaskStatus status = taskManager.getStatus(taskId);
        TaskResult<?> taskResult = taskManager.getResult(taskId);
        result.put("success", true);
        result.put("taskId", taskId);
        result.put("status", status != null ? status.name() : null);
        result.put("result", taskResult);
        result.put("task", task);
        return ResponseEntity.ok(result);
    }

    /**
     * 取消任务（机器入口，按令牌鉴权）。
     *
     * @param taskId  任务标识
     * @param token   访问令牌
     * @param request HTTP 请求
     * @return 操作结果
     */
    @PostMapping("/task/{taskId}/cancel")
    @Operation(summary = "取消任务（机器入口）")
    public ResponseEntity<Map<String, Object>> cancelTask(@PathVariable String taskId,
                                                          @RequestHeader(value = "X-Task-Token", required = false) String token,
                                                          HttpServletRequest request) {
        Map<String, Object> result = new LinkedHashMap<>();
        String reject = authError(token, request);
        if (reject != null) {
            result.put("success", false);
            result.put("message", reject);
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(result);
        }
        boolean ok = taskManager.cancel(taskId);
        dispatcherProvider.cancel(taskId);
        result.put("success", ok);
        result.put("taskId", taskId);
        return ResponseEntity.ok(result);
    }

    /**
     * 接收工作端写回的执行结果（执行节点 → 派发节点）。
     *
     * <p>工作端执行完成后先落本地待写回流水，再重试调用本端点；派发节点收到后按 taskId 收口
     * （状态完成 + 清在途持久化）。同一结果重复写回是幂等的。</p>
     *
     * @param body    结果（{@code TaskResult} JSON：taskId/success/data/errorMessage/workerNodeId/durationMs）
     * @param token   访问令牌
     * @param request HTTP 请求
     * @return 受理结果
     */
    @PostMapping("/task/result")
    @Operation(summary = "接收工作端写回的任务结果")
    public ResponseEntity<Map<String, Object>> receiveResult(@RequestBody Map<String, Object> body,
                                                             @RequestHeader(value = "X-Task-Token", required = false) String token,
                                                             HttpServletRequest request) {
        Map<String, Object> result = new LinkedHashMap<>();
        String reject = authError(token, request);
        if (reject != null) {
            result.put("success", false);
            result.put("message", reject);
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(result);
        }
        Object rawTaskId = body.get("taskId");
        String taskId = rawTaskId == null ? null : String.valueOf(rawTaskId);
        if (taskId == null || taskId.isBlank()) {
            result.put("success", false);
            result.put("message", "taskId 不能为空");
            return ResponseEntity.badRequest().body(result);
        }
        Object successValue = body.get("success");
        boolean success = successValue instanceof Boolean bool ? bool : Boolean.parseBoolean(String.valueOf(successValue));
        TaskResult<Object> taskResult = TaskResult.<Object>builder()
                .taskId(taskId)
                .traceId(body.get("traceId") == null ? null : String.valueOf(body.get("traceId")))
                .success(success)
                .data(body.get("data"))
                .errorMessage(body.get("errorMessage") == null ? null : String.valueOf(body.get("errorMessage")))
                .workerNodeId(body.get("workerNodeId") == null ? null : String.valueOf(body.get("workerNodeId")))
                .durationMs(body.get("durationMs") instanceof Number number ? number.longValue() : 0L)
                .build();
        boolean applied = taskManager.getTask(taskId) != null;
        taskManager.handleResult(taskResult);
        result.put("success", true);
        result.put("applied", applied);
        result.put("taskId", taskId);
        return ResponseEntity.ok(result);
    }

    /**
     * 令牌 / 回环鉴权：返回 null 表示通过，否则返回拒绝原因。
     *
     * @param token   访问令牌
     * @param request HTTP 请求
     * @return 拒绝原因；null 表示通过
     */
    private String authError(String token, HttpServletRequest request) {
        String expected = properties.getToken();
        if (expected != null && !expected.isBlank()) {
            byte[] expectedBytes = expected.getBytes(StandardCharsets.UTF_8);
            byte[] actualBytes = (token == null ? "" : token).getBytes(StandardCharsets.UTF_8);
            return MessageDigest.isEqual(expectedBytes, actualBytes) ? null : "任务令牌无效";
        }
        return isLoopback(request.getRemoteAddr()) ? null : "未配置任务令牌，仅允许本机回环提交";
    }

    /**
     * 是否本机回环地址。
     *
     * @param address 远端地址
     * @return 回环返回 true
     */
    private static boolean isLoopback(String address) {
        return "127.0.0.1".equals(address) || "0:0:0:0:0:0:0:1".equals(address) || "::1".equals(address);
    }
}

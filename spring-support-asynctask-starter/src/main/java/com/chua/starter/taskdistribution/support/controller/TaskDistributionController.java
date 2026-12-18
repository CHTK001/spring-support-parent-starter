package com.chua.starter.taskdistribution.support.controller;

import com.chua.asynctask.dispatch.LocalTaskDispatchClient;
import com.chua.asynctask.dispatch.TaskDispatchClient;
import com.chua.asynctask.dispatch.TaskDispatchRequest;
import com.chua.common.support.lang.json.Json;
import com.chua.common.support.taskdistribution.dispatcher.DispatcherProvider;
import com.chua.common.support.taskdistribution.manager.ResultBuffer;
import com.chua.common.support.taskdistribution.manager.TaskManager;
import com.chua.common.support.taskdistribution.node.NodeMeta;
import com.chua.common.support.taskdistribution.node.NodeTable;
import com.chua.common.support.taskdistribution.spi.TaskExecutor;
import com.chua.common.support.taskdistribution.spi.TaskExecutorRegistry;
import com.chua.common.support.taskdistribution.store.TaskStore;
import com.chua.common.support.taskdistribution.task.Task;
import com.chua.common.support.taskdistribution.task.TaskResult;
import com.chua.common.support.taskdistribution.task.TaskStatus;
import com.chua.starter.common.support.annotations.Permission;
import com.chua.starter.taskdistribution.support.properties.TaskDistributionProperties;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 任务分发管理接口。
 *
 * <p>提供任务清单、节点清单、任务状态查询、暂停/恢复/取消等管理能力。</p>
 *
 * @since 4.0.0.42
 * @author CH
 */
@Slf4j
@RestController
@RequestMapping("/v2/taskdistribution")
@Tag(name = "任务分发管理")
public class TaskDistributionController {

    /**
     * 任务管理器
     */
    private final TaskManager taskManager;

    /**
     * 节点注册表
     */
    private final NodeTable nodeTable;

    /**
     * 派发提供者
     */
    private final DispatcherProvider dispatcherProvider;

    /**
     * 结果缓冲器
     */
    private final ResultBuffer resultBuffer;

    /**
     * 本机派发客户端（工作端提交入口，不再二次路由）
     */
    private final LocalTaskDispatchClient localTaskDispatchClient;

    /**
     * 任务分发配置
     */
    private final TaskDistributionProperties properties;

    /**
     * 路由派发客户端（管理端新建派发走路由，本机/远端按请求决策；工作端入口仍走本机客户端）
     */
    private final TaskDispatchClient routingDispatchClient;

    /**
     * 执行器注册中心（元信息只读枚举用）
     */
    private final TaskExecutorRegistry executorRegistry;

    /**
     * 实时推送（SSE），可为 null（未装配时 /stream 返回 503）
     */
    private final com.chua.starter.taskdistribution.support.stream.TaskDistributionStream stream;

    /**
     * 构造。
     *
     * @param taskManager             任务管理器
     * @param nodeTable               节点注册表
     * @param dispatcherProvider      派发提供者
     * @param resultBuffer            结果缓冲器
     * @param localTaskDispatchClient 本机派发客户端
     * @param properties              任务分发配置
     */
    public TaskDistributionController(TaskManager taskManager,
                                      NodeTable nodeTable,
                                      DispatcherProvider dispatcherProvider,
                                      ResultBuffer resultBuffer,
                                      LocalTaskDispatchClient localTaskDispatchClient,
                                      TaskDistributionProperties properties) {
        this(taskManager, nodeTable, dispatcherProvider, resultBuffer, localTaskDispatchClient, properties,
                null, null);
    }

    /**
     * 构造（管理端增强：路由派发 + 执行器元信息）。
     *
     * @param taskManager             任务管理器
     * @param nodeTable               节点注册表
     * @param dispatcherProvider      派发提供者
     * @param resultBuffer            结果缓冲器
     * @param localTaskDispatchClient 本机派发客户端
     * @param properties              配置
     * @param routingDispatchClient   路由派发客户端（可空，缺失时新建派发回落本机客户端）
     * @param executorRegistry        执行器注册中心（可空，缺失时元信息执行器列表为空）
     */
    public TaskDistributionController(TaskManager taskManager,
                                      NodeTable nodeTable,
                                      DispatcherProvider dispatcherProvider,
                                      ResultBuffer resultBuffer,
                                      LocalTaskDispatchClient localTaskDispatchClient,
                                      TaskDistributionProperties properties,
                                      TaskDispatchClient routingDispatchClient,
                                      TaskExecutorRegistry executorRegistry) {
        this(taskManager, nodeTable, dispatcherProvider, resultBuffer, localTaskDispatchClient, properties,
                routingDispatchClient, executorRegistry, null);
    }

    /**
     * 构造（含实时推送）。
     *
     * @param taskManager             任务管理器
     * @param nodeTable               节点注册表
     * @param dispatcherProvider      派发提供者
     * @param resultBuffer            结果缓冲器
     * @param localTaskDispatchClient 本机派发客户端
     * @param properties              配置
     * @param routingDispatchClient   路由派发客户端（可空）
     * @param executorRegistry        执行器注册中心（可空）
     * @param stream                  实时推送（可空）
     */
    public TaskDistributionController(TaskManager taskManager,
                                      NodeTable nodeTable,
                                      DispatcherProvider dispatcherProvider,
                                      ResultBuffer resultBuffer,
                                      LocalTaskDispatchClient localTaskDispatchClient,
                                      TaskDistributionProperties properties,
                                      TaskDispatchClient routingDispatchClient,
                                      TaskExecutorRegistry executorRegistry,
                                      com.chua.starter.taskdistribution.support.stream.TaskDistributionStream stream) {
        this.taskManager = taskManager;
        this.nodeTable = nodeTable;
        this.dispatcherProvider = dispatcherProvider;
        this.resultBuffer = resultBuffer;
        this.localTaskDispatchClient = localTaskDispatchClient;
        this.properties = properties;
        this.routingDispatchClient = routingDispatchClient;
        this.executorRegistry = executorRegistry;
        this.stream = stream;
    }

    /**
     * 任务实时推送（SSE）：连接即推一帧触发首屏刷新，之后状态变化推 task-changed/task-completed。
     *
     * @return SSE 连接
     */
    @RequestMapping(value = "/stream", method = {RequestMethod.GET, RequestMethod.POST},
            produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "任务实时推送")
    @Permission(role = {"SUPER_ADMIN", "ADMIN"})
    public org.springframework.web.servlet.mvc.method.annotation.SseEmitter stream() {
        if (stream == null) {
            throw new IllegalStateException("任务实时推送未装配");
        }
        return stream.open();
    }

    /**
     * 查询任务清单（按创建时间倒序，与页面默认排序同口径）。
     *
     * @return 任务列表
     */
    @GetMapping("/task/list")
    @Operation(summary = "查询任务清单")
    @Permission(role = {"SUPER_ADMIN", "ADMIN"})
    public List<Map<String, Object>> listTasks() {
        List<TaskManager.TaskView> views = taskManager.getAllTasks();
        views.sort((a, b) -> Long.compare(b.createdAt(), a.createdAt()));
        List<Map<String, Object>> result = new ArrayList<>();
        for (TaskManager.TaskView view : views) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("taskId", view.taskId());
            item.put("taskType", view.taskType());
            item.put("status", view.status().name());
            item.put("retryCount", view.retryCount());
            item.put("createdAt", view.createdAt());
            item.put("completedAt", view.completedAt());
            result.add(item);
        }
        return result;
    }

    /**
     * 管理端新建派发（仅管理员；走路由派发，本机/远端按请求决策，不走工作端回环/令牌入口）。
     *
     * @param body 派发请求（{@code TaskDispatchRequest} JSON）
     * @return 受理结果（含 taskId）
     */
    @PostMapping("/task/create")
    @Operation(summary = "管理端新建派发任务")
    @Permission(role = {"SUPER_ADMIN", "ADMIN"})
    public Map<String, Object> createTask(@RequestBody Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        try {
            TaskDispatchRequest request = TaskDispatchRequest.fromJson(Json.toJson(body));
            TaskDispatchClient client = routingDispatchClient != null ? routingDispatchClient : localTaskDispatchClient;
            String taskId = client.submit(request);
            result.put("success", true);
            result.put("taskId", taskId);
            result.put("status", TaskStatus.PENDING.name());
        } catch (RuntimeException error) {
            result.put("success", false);
            result.put("message", error.getMessage());
        }
        return result;
    }

    /**
     * 管理端元信息（执行器类型名 + 令牌已配置标记 + 本机节点；供新建派发与筛选下拉）。
     *
     * @return 元信息
     */
    @GetMapping("/meta")
    @Operation(summary = "任务派发管理端元信息")
    @Permission(role = {"SUPER_ADMIN", "ADMIN"})
    public Map<String, Object> meta() {
        Map<String, Object> result = new LinkedHashMap<>();
        List<String> types = new ArrayList<>();
        if (executorRegistry != null) {
            for (TaskExecutor<?> executor : executorRegistry.all()) {
                if (executor != null && executor.taskType() != null) {
                    types.add(executor.taskType());
                }
            }
        }
        types.sort(null);
        result.put("executorTypes", types);
        result.put("tokenConfigured", properties.getToken() != null && !properties.getToken().isBlank());
        result.put("localNodeId", properties.getNodeId());
        result.put("nodeType", properties.getType() == null ? "BOTH" : properties.getType().name());
        return result;
    }

    /**
     * 查询任务状态与结果（机器入口，按令牌鉴权）。
     *
     * <p>远端派发客户端（{@code HttpTaskDispatchClient}）没有平台用户身份、无法通过
     * {@link Permission}，因此单独提供令牌鉴权的状态入口；管理台仍用 {@code /task/{taskId}}。</p>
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
     * 查询单个任务详情。
     *
     * @param taskId 任务 标识
     * @return 任务详情
     */
    @GetMapping("/task/{taskId}")
    @Operation(summary = "查询任务详情")
    @Permission(role = {"SUPER_ADMIN", "ADMIN"})
    public Map<String, Object> getTask(@PathVariable String taskId) {
        Map<String, Object> result = new LinkedHashMap<>();
        Task<?> task = taskManager.getTask(taskId);
        TaskStatus status = taskManager.getStatus(taskId);
        TaskResult<?> taskResult = taskManager.getResult(taskId);

        result.put("taskId", taskId);
        result.put("task", task);
        result.put("status", status != null ? status.name() : null);
        result.put("result", taskResult);
        result.put("history", taskManager.getHistory(taskId));
        return result;
    }

    /**
     * 取消任务。
     *
     * @param taskId 任务 标识
     * @return 操作结果
     */
    @PostMapping("/task/{taskId}/cancel")
    @Operation(summary = "取消任务")
    @Permission(role = {"SUPER_ADMIN", "ADMIN"})
    public Map<String, Object> cancelTask(@PathVariable String taskId) {
        boolean ok = taskManager.cancel(taskId);
        dispatcherProvider.cancel(taskId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", ok);
        result.put("taskId", taskId);
        return result;
    }

    /**
     * 暂停任务。
     *
     * @param taskId 任务 标识
     * @return 操作结果
     */
    @PostMapping("/task/{taskId}/pause")
    @Operation(summary = "暂停任务")
    @Permission(role = {"SUPER_ADMIN", "ADMIN"})
    public Map<String, Object> pauseTask(@PathVariable String taskId) {
        boolean ok = taskManager.pause(taskId);
        dispatcherProvider.pause(taskId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", ok);
        result.put("taskId", taskId);
        return result;
    }

    /**
     * 恢复暂停的任务。
     *
     * @param taskId 任务 标识
     * @return 操作结果
     */
    @PostMapping("/task/{taskId}/resume")
    @Operation(summary = "恢复任务")
    @Permission(role = {"SUPER_ADMIN", "ADMIN"})
    public Map<String, Object> resumeTask(@PathVariable String taskId) {
        boolean ok = taskManager.resume(taskId);
        dispatcherProvider.resume(taskId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", ok);
        result.put("taskId", taskId);
        return result;
    }

    /**
     * 删除任务记录。
     *
     * @param taskId 任务 标识
     * @return 操作结果
     */
    @DeleteMapping("/task/{taskId}")
    @Operation(summary = "删除任务记录")
    @Permission(role = {"SUPER_ADMIN", "ADMIN"})
    public Map<String, Object> deleteTask(@PathVariable String taskId) {
        resultBuffer.remove(taskId);
        boolean ok = taskManager.removeTask(taskId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", ok);
        result.put("taskId", taskId);
        return result;
    }

    /**
     * 查询节点清单。
     *
     * @return 节点列表
     */
    @GetMapping("/node/list")
    @Operation(summary = "查询节点清单")
    @Permission(role = {"SUPER_ADMIN", "ADMIN"})
    public List<Map<String, Object>> listNodes() {
        List<NodeMeta> nodes = nodeTable.getAllNodesIncludingOffline();
        List<Map<String, Object>> result = new ArrayList<>();
        for (NodeMeta meta : nodes) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("nodeId", meta.getNodeId());
            item.put("tags", meta.getTags());
            item.put("weight", meta.getWeight());
            item.put("nodeType", meta.getNodeType() == null ? "BOTH" : meta.getNodeType().name());
            item.put("host", meta.getHost());
            item.put("port", meta.getPort());
            item.put("online", meta.isOnline());
            item.put("lastHeartbeat", meta.getLastHeartbeat());
            item.put("homeMiddlewareId", meta.getHomeMiddlewareId());
            result.add(item);
        }
        return result;
    }

    /**
     * 注销节点。
     *
     * @param nodeId 节点 标识
     * @return 操作结果
     */
    @DeleteMapping("/node/{nodeId}")
    @Operation(summary = "注销节点")
    @Permission(role = {"SUPER_ADMIN", "ADMIN"})
    public Map<String, Object> removeNode(@PathVariable String nodeId) {
        nodeTable.unregister(nodeId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("nodeId", nodeId);
        return result;
    }

    /**
     * 提交派发任务（工作端入口，远端派发客户端调用）。
     *
     * <p>鉴权：配置了 {@code plugin.taskdistribution.token} 时必须带同值
     * {@code X-Task-Token}；未配置时只接受本机回环地址，避免无鉴权的任务执行入口暴露到网络。</p>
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
        String expected = properties.getToken();
        if (expected != null && !expected.isBlank()) {
            byte[] expectedBytes = expected.getBytes(StandardCharsets.UTF_8);
            byte[] actualBytes = (token == null ? "" : token).getBytes(StandardCharsets.UTF_8);
            if (!MessageDigest.isEqual(expectedBytes, actualBytes)) {
                result.put("success", false);
                result.put("message", "任务令牌无效");
                return ResponseEntity.status(HttpStatus.FORBIDDEN).body(result);
            }
        } else if (!isLoopback(request.getRemoteAddr())) {
            result.put("success", false);
            result.put("message", "未配置任务令牌，仅允许本机回环提交");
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
     * @return 拒绝原因或 null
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

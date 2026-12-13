package com.chua.starter.taskdistribution.support.controller;

import com.chua.asynctask.dispatch.LocalTaskDispatchClient;
import com.chua.asynctask.dispatch.TaskDispatchRequest;
import com.chua.common.support.lang.json.Json;
import com.chua.common.support.taskdistribution.dispatcher.DispatcherProvider;
import com.chua.common.support.taskdistribution.manager.ResultBuffer;
import com.chua.common.support.taskdistribution.manager.TaskManager;
import com.chua.common.support.taskdistribution.node.NodeMeta;
import com.chua.common.support.taskdistribution.node.NodeTable;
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
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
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
        this.taskManager = taskManager;
        this.nodeTable = nodeTable;
        this.dispatcherProvider = dispatcherProvider;
        this.resultBuffer = resultBuffer;
        this.localTaskDispatchClient = localTaskDispatchClient;
        this.properties = properties;
    }

    /**
     * 查询任务清单。
     *
     * @return 任务列表
     */
    @GetMapping("/task/list")
    @Operation(summary = "查询任务清单")
    @Permission(role = {"SUPER_ADMIN", "ADMIN"})
    public List<Map<String, Object>> listTasks() {
        List<TaskManager.TaskView> views = taskManager.getAllTasks();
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
     * 是否本机回环地址。
     *
     * @param address 远端地址
     * @return 回环返回 true
     */
    private static boolean isLoopback(String address) {
        return "127.0.0.1".equals(address) || "0:0:0:0:0:0:0:1".equals(address) || "::1".equals(address);
    }
}

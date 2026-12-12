package com.chua.starter.docker;

import com.chua.common.support.lang.code.ReturnResult;
import com.chua.starter.docker.model.DockerNetworkRequest;
import com.chua.starter.docker.model.DockerVolumeRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Map;
import lombok.Generated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Tag(
   name = "Docker 管理",
   description = "容器 / 镜像 / 网络 / 卷（SSH 执行 docker CLI）"
)
@RestController
@RequestMapping({"/ms/server/docker/{hostId}"})
public class DockerController {
   private final DockerService dockerService;

   @Operation(
      summary = "Docker 能力探测"
   )
   @GetMapping({"/capability"})
   public ReturnResult<Map<String, Object>> capability(@PathVariable Long hostId) {
      return this.dockerService.capability(hostId);
   }

   @Operation(
      summary = "容器列表"
   )
   @GetMapping({"/containers"})
   public ReturnResult<List<Map<String, Object>>> containers(@PathVariable Long hostId, @RequestParam(required = false) Boolean all) {
      return this.dockerService.containers(hostId, all);
   }

   @Operation(
      summary = "容器详情"
   )
   @GetMapping({"/containers/{id}"})
   public ReturnResult<Map<String, Object>> containerDetail(@PathVariable Long hostId, @PathVariable String id) {
      return this.dockerService.containerDetail(hostId, id);
   }

   @Operation(
      summary = "容器生命周期操作"
   )
   @PostMapping({"/containers/{id}/{action}"})
   public ReturnResult<Boolean> containerAction(@PathVariable Long hostId, @PathVariable String id, @PathVariable String action) {
      return this.dockerService.containerAction(hostId, id, action);
   }

   @Operation(
      summary = "删除容器"
   )
   @DeleteMapping({"/containers/{id}"})
   public ReturnResult<Boolean> removeContainer(@PathVariable Long hostId, @PathVariable String id, @RequestParam(required = false) Boolean force) {
      return this.dockerService.removeContainer(hostId, id, force);
   }

   @Operation(
      summary = "卸载容器（SSE 实时回显）"
   )
   @PostMapping(
      value = {"/containers/{id}/remove-stream"},
      produces = {"text/event-stream"}
   )
   public SseEmitter removeContainerStream(@PathVariable Long hostId, @PathVariable String id, @RequestParam(required = false) Boolean force) {
      return this.dockerService.removeContainerStream(hostId, id, force);
   }

   @Operation(
      summary = "创建并启动容器（SSE 实时进度）"
   )
   @PostMapping(
      value = {"/containers/run"},
      produces = {"text/event-stream"}
   )
   public SseEmitter runContainer(@PathVariable Long hostId, @RequestBody DockerCreateRequest request) {
      return this.dockerService.runContainer(hostId, request);
   }

   @Operation(
      summary = "容器日志（一次性）"
   )
   @GetMapping({"/containers/{id}/logs"})
   public ReturnResult<String> containerLogs(@PathVariable Long hostId, @PathVariable String id, @RequestParam(required = false) Integer tail) {
      return this.dockerService.containerLogs(hostId, id, tail);
   }

   @Operation(
      summary = "容器日志实时流（SSE）"
   )
   @GetMapping(
      value = {"/containers/{id}/logs/stream"},
      produces = {"text/event-stream"}
   )
   public SseEmitter streamContainerLogs(@PathVariable Long hostId, @PathVariable String id, @RequestParam(required = false) Integer tail) {
      return this.dockerService.streamContainerLogs(hostId, id, tail);
   }

   @Operation(
      summary = "进入容器（SSE）"
   )
   @PostMapping(
      value = {"/containers/{id}/exec"},
      produces = {"text/event-stream"}
   )
   public SseEmitter execContainer(@PathVariable Long hostId, @PathVariable String id, @RequestBody(required = false) Map<String, String> body) {
      String command = body != null && body.get("command") != null ? body.get("command") : "/bin/sh";
      return this.dockerService.execContainer(hostId, id, command);
   }

   @Operation(
      summary = "容器交互输入"
   )
   @PostMapping({"/containers/{id}/exec/input"})
   public ReturnResult<Void> execInput(@PathVariable Long hostId, @PathVariable String id, @RequestBody Map<String, String> body) {
      return this.dockerService.execInput(hostId, id, body.get("sessionId"), body.get("input"));
   }

   @Operation(
      summary = "关闭容器交互会话"
   )
   @PostMapping({"/containers/{id}/exec/close"})
   public ReturnResult<Void> execClose(@PathVariable Long hostId, @PathVariable String id, @RequestBody Map<String, String> body) {
      return this.dockerService.execClose(hostId, id, body.get("sessionId"));
   }

   @Operation(
      summary = "镜像列表"
   )
   @GetMapping({"/images"})
   public ReturnResult<List<Map<String, Object>>> images(@PathVariable Long hostId) {
      return this.dockerService.images(hostId);
   }

   @Operation(
      summary = "拉取镜像（SSE 实时进度）"
   )
   @PostMapping(
      value = {"/images/pull"},
      produces = {"text/event-stream"}
   )
   public SseEmitter pullImage(@PathVariable Long hostId, @RequestParam String image, @RequestParam(required = false) String registryId) {
      return this.dockerService.pullImage(hostId, image, registryId);
   }

   @Operation(
      summary = "删除镜像"
   )
   @DeleteMapping({"/images/{imageId}"})
   public ReturnResult<Boolean> removeImage(@PathVariable Long hostId, @PathVariable String imageId, @RequestParam(required = false) Boolean force) {
      return this.dockerService.removeImage(hostId, imageId, force);
   }

   @Operation(
      summary = "卸载镜像（SSE 实时回显）"
   )
   @PostMapping(
      value = {"/images/{imageId}/remove-stream"},
      produces = {"text/event-stream"}
   )
   public SseEmitter removeImageStream(@PathVariable Long hostId, @PathVariable String imageId, @RequestParam(required = false) Boolean force) {
      return this.dockerService.removeImageStream(hostId, imageId, force);
   }

   @Operation(
      summary = "网络列表"
   )
   @GetMapping({"/networks"})
   public ReturnResult<List<Map<String, Object>>> networks(@PathVariable Long hostId) {
      return this.dockerService.networks(hostId);
   }

   @Operation(
      summary = "卷列表"
   )
   @GetMapping({"/volumes"})
   public ReturnResult<List<Map<String, Object>>> volumes(@PathVariable Long hostId) {
      return this.dockerService.volumes(hostId);
   }

   @Operation(
      summary = "清理悬空资源"
   )
   @PostMapping({"/prune"})
   public ReturnResult<Map<String, Object>> prune(@PathVariable Long hostId) {
      return this.dockerService.prune(hostId);
   }

   @Operation(
      summary = "创建网络"
   )
   @PostMapping({"/networks"})
   public ReturnResult<Map<String, Object>> createNetwork(@PathVariable Long hostId, @RequestBody DockerNetworkRequest request) {
      return this.dockerService.createNetwork(hostId, request);
   }

   @Operation(
      summary = "删除网络"
   )
   @DeleteMapping({"/networks/{id}"})
   public ReturnResult<Boolean> removeNetwork(@PathVariable Long hostId, @PathVariable String id) {
      return this.dockerService.removeNetwork(hostId, id);
   }

   @Operation(
      summary = "创建卷"
   )
   @PostMapping({"/volumes"})
   public ReturnResult<Map<String, Object>> createVolume(@PathVariable Long hostId, @RequestBody DockerVolumeRequest request) {
      return this.dockerService.createVolume(hostId, request);
   }

   @Operation(
      summary = "删除卷"
   )
   @DeleteMapping({"/volumes/{name}"})
   public ReturnResult<Boolean> removeVolume(@PathVariable Long hostId, @PathVariable String name) {
      return this.dockerService.removeVolume(hostId, name);
   }

   @Generated
   public DockerController(final DockerService dockerService) {
      this.dockerService = dockerService;
   }
}

/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.chua.common.support.lang.code.ReturnResult
 *  io.swagger.v3.oas.annotations.Operation
 *  io.swagger.v3.oas.annotations.tags.Tag
 *  lombok.Generated
 *  org.springframework.web.bind.annotation.DeleteMapping
 *  org.springframework.web.bind.annotation.GetMapping
 *  org.springframework.web.bind.annotation.PathVariable
 *  org.springframework.web.bind.annotation.PostMapping
 *  org.springframework.web.bind.annotation.RequestBody
 *  org.springframework.web.bind.annotation.RequestMapping
 *  org.springframework.web.bind.annotation.RequestParam
 *  org.springframework.web.bind.annotation.RestController
 *  org.springframework.web.servlet.mvc.method.annotation.SseEmitter
 */
package com.chua.starter.docker;

import com.chua.common.support.lang.code.ReturnResult;
import com.chua.starter.docker.DockerCreateRequest;
import com.chua.starter.docker.DockerService;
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

@Tag(name="Docker \u7ba1\u7406", description="\u5bb9\u5668 / \u955c\u50cf / \u7f51\u7edc / \u5377\uff08SSH \u6267\u884c docker CLI\uff09")
@RestController
@RequestMapping(value={"/ms/server/docker/{hostId}"})
public class DockerController {
    private final DockerService dockerService;

    @Operation(summary="Docker \u80fd\u529b\u63a2\u6d4b")
    @GetMapping(value={"/capability"})
    public ReturnResult<Map<String, Object>> capability(@PathVariable Long hostId) {
        return this.dockerService.capability(hostId);
    }

    @Operation(summary="\u5bb9\u5668\u5217\u8868")
    @GetMapping(value={"/containers"})
    public ReturnResult<List<Map<String, Object>>> containers(@PathVariable Long hostId, @RequestParam(required=false) Boolean all) {
        return this.dockerService.containers(hostId, all);
    }

    @Operation(summary="\u5bb9\u5668\u8be6\u60c5")
    @GetMapping(value={"/containers/{id}"})
    public ReturnResult<Map<String, Object>> containerDetail(@PathVariable Long hostId, @PathVariable String id) {
        return this.dockerService.containerDetail(hostId, id);
    }

    @Operation(summary="\u5bb9\u5668\u751f\u547d\u5468\u671f\u64cd\u4f5c")
    @PostMapping(value={"/containers/{id}/{action}"})
    public ReturnResult<Boolean> containerAction(@PathVariable Long hostId, @PathVariable String id, @PathVariable String action) {
        return this.dockerService.containerAction(hostId, id, action);
    }

    @Operation(summary="\u5220\u9664\u5bb9\u5668")
    @DeleteMapping(value={"/containers/{id}"})
    public ReturnResult<Boolean> removeContainer(@PathVariable Long hostId, @PathVariable String id, @RequestParam(required=false) Boolean force) {
        return this.dockerService.removeContainer(hostId, id, force);
    }

    @Operation(summary="\u5378\u8f7d\u5bb9\u5668\uff08SSE \u5b9e\u65f6\u56de\u663e\uff09")
    @PostMapping(value={"/containers/{id}/remove-stream"}, produces={"text/event-stream"})
    public SseEmitter removeContainerStream(@PathVariable Long hostId, @PathVariable String id, @RequestParam(required=false) Boolean force) {
        return this.dockerService.removeContainerStream(hostId, id, force);
    }

    @Operation(summary="\u521b\u5efa\u5e76\u542f\u52a8\u5bb9\u5668\uff08SSE \u5b9e\u65f6\u8fdb\u5ea6\uff09")
    @PostMapping(value={"/containers/run"}, produces={"text/event-stream"})
    public SseEmitter runContainer(@PathVariable Long hostId, @RequestBody DockerCreateRequest request) {
        return this.dockerService.runContainer(hostId, request);
    }

    @Operation(summary="\u5bb9\u5668\u65e5\u5fd7\uff08\u4e00\u6b21\u6027\uff09")
    @GetMapping(value={"/containers/{id}/logs"})
    public ReturnResult<String> containerLogs(@PathVariable Long hostId, @PathVariable String id, @RequestParam(required=false) Integer tail) {
        return this.dockerService.containerLogs(hostId, id, tail);
    }

    @Operation(summary="\u5bb9\u5668\u65e5\u5fd7\u5b9e\u65f6\u6d41\uff08SSE\uff09")
    @GetMapping(value={"/containers/{id}/logs/stream"}, produces={"text/event-stream"})
    public SseEmitter streamContainerLogs(@PathVariable Long hostId, @PathVariable String id, @RequestParam(required=false) Integer tail) {
        return this.dockerService.streamContainerLogs(hostId, id, tail);
    }

    @Operation(summary="\u8fdb\u5165\u5bb9\u5668\uff08SSE\uff09")
    @PostMapping(value={"/containers/{id}/exec"}, produces={"text/event-stream"})
    public SseEmitter execContainer(@PathVariable Long hostId, @PathVariable String id, @RequestBody(required=false) Map<String, String> body) {
        String command = body != null && body.get("command") != null ? body.get("command") : "/bin/sh";
        return this.dockerService.execContainer(hostId, id, command);
    }

    @Operation(summary="\u5bb9\u5668\u4ea4\u4e92\u8f93\u5165")
    @PostMapping(value={"/containers/{id}/exec/input"})
    public ReturnResult<Void> execInput(@PathVariable Long hostId, @PathVariable String id, @RequestBody Map<String, String> body) {
        return this.dockerService.execInput(hostId, id, body.get("sessionId"), body.get("input"));
    }

    @Operation(summary="\u5173\u95ed\u5bb9\u5668\u4ea4\u4e92\u4f1a\u8bdd")
    @PostMapping(value={"/containers/{id}/exec/close"})
    public ReturnResult<Void> execClose(@PathVariable Long hostId, @PathVariable String id, @RequestBody Map<String, String> body) {
        return this.dockerService.execClose(hostId, id, body.get("sessionId"));
    }

    @Operation(summary="\u955c\u50cf\u5217\u8868")
    @GetMapping(value={"/images"})
    public ReturnResult<List<Map<String, Object>>> images(@PathVariable Long hostId) {
        return this.dockerService.images(hostId);
    }

    @Operation(summary="\u62c9\u53d6\u955c\u50cf\uff08SSE \u5b9e\u65f6\u8fdb\u5ea6\uff09")
    @PostMapping(value={"/images/pull"}, produces={"text/event-stream"})
    public SseEmitter pullImage(@PathVariable Long hostId, @RequestParam String image, @RequestParam(required=false) String registryId) {
        return this.dockerService.pullImage(hostId, image, registryId);
    }

    @Operation(summary="\u5220\u9664\u955c\u50cf")
    @DeleteMapping(value={"/images/{imageId}"})
    public ReturnResult<Boolean> removeImage(@PathVariable Long hostId, @PathVariable String imageId, @RequestParam(required=false) Boolean force) {
        return this.dockerService.removeImage(hostId, imageId, force);
    }

    @Operation(summary="\u5378\u8f7d\u955c\u50cf\uff08SSE \u5b9e\u65f6\u56de\u663e\uff09")
    @PostMapping(value={"/images/{imageId}/remove-stream"}, produces={"text/event-stream"})
    public SseEmitter removeImageStream(@PathVariable Long hostId, @PathVariable String imageId, @RequestParam(required=false) Boolean force) {
        return this.dockerService.removeImageStream(hostId, imageId, force);
    }

    @Operation(summary="\u7f51\u7edc\u5217\u8868")
    @GetMapping(value={"/networks"})
    public ReturnResult<List<Map<String, Object>>> networks(@PathVariable Long hostId) {
        return this.dockerService.networks(hostId);
    }

    @Operation(summary="\u5377\u5217\u8868")
    @GetMapping(value={"/volumes"})
    public ReturnResult<List<Map<String, Object>>> volumes(@PathVariable Long hostId) {
        return this.dockerService.volumes(hostId);
    }

    @Operation(summary="\u6e05\u7406\u60ac\u7a7a\u8d44\u6e90")
    @PostMapping(value={"/prune"})
    public ReturnResult<Map<String, Object>> prune(@PathVariable Long hostId) {
        return this.dockerService.prune(hostId);
    }

    @Operation(summary="\u521b\u5efa\u7f51\u7edc")
    @PostMapping(value={"/networks"})
    public ReturnResult<Map<String, Object>> createNetwork(@PathVariable Long hostId, @RequestBody DockerNetworkRequest request) {
        return this.dockerService.createNetwork(hostId, request);
    }

    @Operation(summary="\u5220\u9664\u7f51\u7edc")
    @DeleteMapping(value={"/networks/{id}"})
    public ReturnResult<Boolean> removeNetwork(@PathVariable Long hostId, @PathVariable String id) {
        return this.dockerService.removeNetwork(hostId, id);
    }

    @Operation(summary="\u521b\u5efa\u5377")
    @PostMapping(value={"/volumes"})
    public ReturnResult<Map<String, Object>> createVolume(@PathVariable Long hostId, @RequestBody DockerVolumeRequest request) {
        return this.dockerService.createVolume(hostId, request);
    }

    @Operation(summary="\u5220\u9664\u5377")
    @DeleteMapping(value={"/volumes/{name}"})
    public ReturnResult<Boolean> removeVolume(@PathVariable Long hostId, @PathVariable String name) {
        return this.dockerService.removeVolume(hostId, name);
    }

    @Generated
    public DockerController(DockerService dockerService) {
        this.dockerService = dockerService;
    }
}


/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.chua.common.support.lang.code.ReturnResult
 *  org.springframework.web.servlet.mvc.method.annotation.SseEmitter
 */
package com.chua.starter.docker;

import com.chua.common.support.lang.code.ReturnResult;
import com.chua.starter.docker.DockerCreateRequest;
import com.chua.starter.docker.model.DockerNetworkRequest;
import com.chua.starter.docker.model.DockerVolumeRequest;
import java.util.List;
import java.util.Map;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

public interface DockerService {
    public ReturnResult<Map<String, Object>> capability(Long var1);

    public ReturnResult<List<Map<String, Object>>> containers(Long var1, Boolean var2);

    public ReturnResult<Map<String, Object>> containerDetail(Long var1, String var2);

    public ReturnResult<Boolean> containerAction(Long var1, String var2, String var3);

    public ReturnResult<Boolean> removeContainer(Long var1, String var2, Boolean var3);

    public SseEmitter removeContainerStream(Long var1, String var2, Boolean var3);

    public SseEmitter runContainer(Long var1, DockerCreateRequest var2);

    public ReturnResult<String> containerLogs(Long var1, String var2, Integer var3);

    public SseEmitter streamContainerLogs(Long var1, String var2, Integer var3);

    public SseEmitter execContainer(Long var1, String var2, String var3);

    public ReturnResult<Void> execInput(Long var1, String var2, String var3, String var4);

    public ReturnResult<Void> execClose(Long var1, String var2, String var3);

    public ReturnResult<List<Map<String, Object>>> images(Long var1);

    default public SseEmitter pullImage(Long hostId, String image) {
        return this.pullImage(hostId, image, null);
    }

    public SseEmitter pullImage(Long var1, String var2, String var3);

    public ReturnResult<Boolean> removeImage(Long var1, String var2, Boolean var3);

    public SseEmitter removeImageStream(Long var1, String var2, Boolean var3);

    public ReturnResult<List<Map<String, Object>>> networks(Long var1);

    public ReturnResult<List<Map<String, Object>>> volumes(Long var1);

    public ReturnResult<Map<String, Object>> createNetwork(Long var1, DockerNetworkRequest var2);

    public ReturnResult<Boolean> removeNetwork(Long var1, String var2);

    public ReturnResult<Map<String, Object>> createVolume(Long var1, DockerVolumeRequest var2);

    public ReturnResult<Boolean> removeVolume(Long var1, String var2);

    public ReturnResult<Map<String, Object>> prune(Long var1);
}


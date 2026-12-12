package com.chua.starter.docker;

import com.chua.common.support.lang.code.ReturnResult;
import com.chua.starter.docker.model.DockerNetworkRequest;
import com.chua.starter.docker.model.DockerVolumeRequest;
import java.util.List;
import java.util.Map;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

public interface DockerService {
   ReturnResult<Map<String, Object>> capability(Long hostId);

   ReturnResult<List<Map<String, Object>>> containers(Long hostId, Boolean all);

   ReturnResult<Map<String, Object>> containerDetail(Long hostId, String id);

   ReturnResult<Boolean> containerAction(Long hostId, String id, String action);

   ReturnResult<Boolean> removeContainer(Long hostId, String id, Boolean force);

   SseEmitter removeContainerStream(Long hostId, String id, Boolean force);

   SseEmitter runContainer(Long hostId, DockerCreateRequest request);

   ReturnResult<String> containerLogs(Long hostId, String id, Integer tail);

   SseEmitter streamContainerLogs(Long hostId, String id, Integer tail);

   SseEmitter execContainer(Long hostId, String id, String command);

   ReturnResult<Void> execInput(Long hostId, String id, String sessionId, String input);

   ReturnResult<Void> execClose(Long hostId, String id, String sessionId);

   ReturnResult<List<Map<String, Object>>> images(Long hostId);

   default SseEmitter pullImage(Long hostId, String image) {
      return this.pullImage(hostId, image, null);
   }

   SseEmitter pullImage(Long hostId, String image, String registryId);

   ReturnResult<Boolean> removeImage(Long hostId, String imageId, Boolean force);

   SseEmitter removeImageStream(Long hostId, String imageId, Boolean force);

   ReturnResult<List<Map<String, Object>>> networks(Long hostId);

   ReturnResult<List<Map<String, Object>>> volumes(Long hostId);

   ReturnResult<Map<String, Object>> createNetwork(Long hostId, DockerNetworkRequest request);

   ReturnResult<Boolean> removeNetwork(Long hostId, String id);

   ReturnResult<Map<String, Object>> createVolume(Long hostId, DockerVolumeRequest request);

   ReturnResult<Boolean> removeVolume(Long hostId, String name);

   ReturnResult<Map<String, Object>> prune(Long hostId);
}

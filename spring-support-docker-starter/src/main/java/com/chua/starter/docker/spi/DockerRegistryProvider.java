package com.chua.starter.docker.spi;

import java.util.List;
import java.util.Map;

public interface DockerRegistryProvider {
   String type();

   String displayName();

   List<Map<String, Object>> search(RegistryConfig cfg, String keyword, int limit);

   List<String> tags(RegistryConfig cfg, String image);

   String pullRef(RegistryConfig cfg, String image);

   boolean test(RegistryConfig cfg);
}

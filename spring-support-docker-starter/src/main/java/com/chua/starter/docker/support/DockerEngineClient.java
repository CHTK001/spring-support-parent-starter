package com.chua.starter.docker.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpRequest.Builder;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import lombok.Generated;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class DockerEngineClient {
   @Generated
   private static final Logger log = LoggerFactory.getLogger(DockerEngineClient.class);
   private static final int CONNECT_TIMEOUT_SECONDS = 5;
   private static final int REQUEST_TIMEOUT_SECONDS = 30;
   private static final int DEMUX_HEADER_LENGTH = 8;
   private static final int DEMUX_MAX_FRAME = 16777216;
   private static final ObjectMapper MAPPER = new ObjectMapper();
   private static final DateTimeFormatter CLI_DATE_FORMATTER = DateTimeFormatter
      .ofPattern("yyyy-MM-dd HH:mm:ss Z", Locale.ROOT);
   private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5L)).build();
   private final String baseUrl;

   public DockerEngineClient(String baseUrl) {
      String url = baseUrl == null ? "" : baseUrl.trim();

      while (url.endsWith("/")) {
         url = url.substring(0, url.length() - 1);
      }

      this.baseUrl = url;
   }

   public String version() throws IOException, InterruptedException {
      JsonNode node = this.getJson("/version");
      return node.path("Version").asText("");
   }

   public List<Map<String, Object>> listContainers(boolean all) throws IOException, InterruptedException {
      JsonNode root = this.getJson("/containers/json?all=" + (all ? 1 : 0));
      List<Map<String, Object>> list = new ArrayList<>();

      for (JsonNode item : root) {
         Map<String, Object> m = new LinkedHashMap<>();
         String id = item.path("Id").asText("");
         m.put("id", id.length() > 12 ? id.substring(0, 12) : id);
         String name = "";
         JsonNode names = item.path("Names");
         if (names.isArray() && names.size() > 0) {
            name = names.get(0).asText("");
            if (name.startsWith("/")) {
               name = name.substring(1);
            }
         }

         m.put("name", name);
         m.put("image", item.path("Image").asText(""));
         m.put("state", item.path("State").asText(""));
         m.put("status", item.path("Status").asText(""));
         m.put("ports", formatPorts(item.path("Ports")));
         m.put("network", firstNetwork(item));
         m.put("createdAt", epochToCliDate(item.path("Created").asLong(0L)));
         list.add(m);
      }

      return list;
   }

   public void containerAction(String containerId, String action) throws IOException, InterruptedException {
      this.postEmpty("/containers/" + urlEncode(containerId) + "/" + action);
   }

   public String containerLogs(String containerId, int tail) throws IOException, InterruptedException {
      HttpRequest request = this.request("/containers/" + urlEncode(containerId) + "/logs?stdout=1&stderr=1&timestamps=0&tail=" + tail).GET().build();
      HttpResponse<InputStream> response = HTTP.send(request, BodyHandlers.ofInputStream());
      if (response.statusCode() != 200) {
         throw new IOException("Docker API 返回 " + response.statusCode() + ": " + readError(response));
      } else {
         String var6;
         try (InputStream in = new DockerEngineClient.DemuxInputStream(response.body())) {
            var6 = new String(in.readAllBytes(), StandardCharsets.UTF_8);
         }

         return var6;
      }
   }

   public InputStream streamLogs(String containerId, int tail) throws IOException, InterruptedException {
      HttpRequest request = this.request("/containers/" + urlEncode(containerId) + "/logs?stdout=1&stderr=1&follow=1&timestamps=0&tail=" + tail).GET().build();
      HttpResponse<InputStream> response = HTTP.send(request, BodyHandlers.ofInputStream());
      if (response.statusCode() != 200) {
         throw new IOException("Docker API 返回 " + response.statusCode() + ": " + readError(response));
      } else {
         return new DockerEngineClient.DemuxInputStream(response.body());
      }
   }

   public List<Map<String, Object>> listImages() throws IOException, InterruptedException {
      JsonNode root = this.getJson("/images/json");
      List<Map<String, Object>> list = new ArrayList<>();

      for (JsonNode item : root) {
         Map<String, Object> m = new LinkedHashMap<>();
         String id = item.path("Id").asText("").replaceFirst("^sha256:", "");
         m.put("id", id.length() > 12 ? id.substring(0, 12) : id);
         String repository = "";
         String tag = "";
         JsonNode repoTags = item.path("RepoTags");
         if (repoTags.isArray() && repoTags.size() > 0) {
            String repoTag = repoTags.get(0).asText("");
            int idx = repoTag.lastIndexOf(58);
            if (idx > 0) {
               repository = repoTag.substring(0, idx);
               tag = repoTag.substring(idx + 1);
            } else {
               repository = repoTag;
            }
         }

         m.put("repository", repository);
         m.put("tag", tag);
         m.put("size", humanSize(item.path("Size").asLong(0L)));
         m.put("createdAt", epochToIso(item.path("Created").asLong(0L)));
         list.add(m);
      }

      return list;
   }

   public List<Map<String, Object>> listNetworks() throws IOException, InterruptedException {
      JsonNode root = this.getJson("/networks");
      List<Map<String, Object>> list = new ArrayList<>();

      for (JsonNode item : root) {
         Map<String, Object> m = new LinkedHashMap<>();
         m.put("id", item.path("Id").asText(""));
         m.put("name", item.path("Name").asText(""));
         m.put("driver", item.path("Driver").asText(""));
         m.put("scope", item.path("Scope").asText(""));
         m.put("internal", item.path("Internal").asBoolean(false));
         m.put("createdAt", isoOrNull(item.path("Created").asText("")));
         list.add(m);
      }

      return list;
   }

   public List<Map<String, Object>> listVolumes() throws IOException, InterruptedException {
      JsonNode root = this.getJson("/volumes");
      List<Map<String, Object>> list = new ArrayList<>();

      for (JsonNode item : root.path("Volumes")) {
         Map<String, Object> m = new LinkedHashMap<>();
         m.put("name", item.path("Name").asText(""));
         m.put("driver", item.path("Driver").asText(""));
         m.put("mountpoint", item.path("Mountpoint").asText(""));
         m.put("createdAt", isoOrNull(item.path("CreatedAt").asText("")));
         list.add(m);
      }

      return list;
   }

   public Map<String, Object> prune() throws IOException, InterruptedException {
      HttpRequest request = this.request("/system/prune?containers=1&images=1&networks=1&volumes=1")
         .timeout(Duration.ofSeconds(120L))
         .POST(BodyPublishers.noBody())
         .build();
      HttpResponse<String> response = HTTP.send(request, BodyHandlers.ofString());
      if (response.statusCode() != 200) {
         throw new IOException("Docker API 返回 " + response.statusCode() + ": " + response.body());
      } else {
         JsonNode node = MAPPER.readTree(response.body());
         StringBuilder sb = new StringBuilder();
         appendDeleted(sb, "Deleted Containers", node.path("ContainersDeleted"));
         appendDeleted(sb, "Deleted Images", node.path("ImagesDeleted"));
         appendDeleted(sb, "Deleted Networks", node.path("NetworksDeleted"));
         appendDeleted(sb, "Deleted Volumes", node.path("VolumesDeleted"));
         long reclaimed = node.path("SpaceReclaimed").asLong(0L);
         sb.append("Total reclaimed space: ").append(humanSize(reclaimed)).append('\n');
         Map<String, Object> out = new LinkedHashMap<>();
         out.put("output", sb.toString());
         return out;
      }
   }

   public JsonNode listContainersRaw(boolean all) throws IOException, InterruptedException {
      return this.getJson("/containers/json?all=" + (all ? 1 : 0));
   }

   public JsonNode inspectContainerRaw(String containerId) throws IOException, InterruptedException {
      return this.getJson("/containers/" + urlEncode(containerId) + "/json");
   }

   public void removeContainer(String containerId, boolean force) throws IOException, InterruptedException {
      this.delete("/containers/" + urlEncode(containerId) + (force ? "?force=1" : ""));
   }

   public String createContainer(String name, Map<String, Object> spec) throws IOException, InterruptedException {
      String path = "/containers/create" + (name != null && !name.isBlank() ? "?name=" + urlEncode(name) : "");
      HttpResponse<String> response = this.postJsonForResponse(path, spec);
      if (response.statusCode() != 200 && response.statusCode() != 201) {
         throw new IOException("Docker API 返回 " + response.statusCode() + ": " + response.body());
      } else {
         return MAPPER.readTree(response.body()).path("Id").asText("");
      }
   }

   public void startContainer(String containerId) throws IOException, InterruptedException {
      this.postEmpty("/containers/" + urlEncode(containerId) + "/start");
   }

   public InputStream pullImageStream(String fromImage, String tag, String registryAuth) throws IOException, InterruptedException {
      String path = "/images/create?fromImage=" + urlEncode(fromImage) + (tag != null && !tag.isBlank() ? "&tag=" + urlEncode(tag) : "");
      Builder builder = this.request(path).POST(BodyPublishers.noBody());
      if (registryAuth != null && !registryAuth.isBlank()) {
         builder.header("X-Registry-Auth", registryAuth);
      }

      HttpResponse<InputStream> response = HTTP.send(builder.build(), BodyHandlers.ofInputStream());
      if (response.statusCode() != 200) {
         throw new IOException("Docker API 返回 " + response.statusCode() + ": " + readError(response));
      } else {
         return response.body();
      }
   }

   public void removeImage(String imageName, boolean force) throws IOException, InterruptedException {
      this.delete("/images/" + urlEncode(imageName) + (force ? "?force=1" : ""));
   }

   public JsonNode listImagesRaw() throws IOException, InterruptedException {
      return this.getJson("/images/json");
   }

   public JsonNode listNetworksRaw() throws IOException, InterruptedException {
      return this.getJson("/networks");
   }

   public void createNetwork(Map<String, Object> spec) throws IOException, InterruptedException {
      HttpResponse<String> response = this.postJsonForResponse("/networks/create", spec);
      if (response.statusCode() != 200 && response.statusCode() != 201) {
         throw new IOException("Docker API 返回 " + response.statusCode() + ": " + response.body());
      }
   }

   public void removeNetwork(String id) throws IOException, InterruptedException {
      this.delete("/networks/" + urlEncode(id));
   }

   public JsonNode inspectNetworkRaw(String name) throws IOException, InterruptedException {
      return this.getJson("/networks/" + urlEncode(name));
   }

   public JsonNode listVolumesRaw() throws IOException, InterruptedException {
      return this.getJson("/volumes");
   }

   public void createVolume(Map<String, Object> spec) throws IOException, InterruptedException {
      HttpResponse<String> response = this.postJsonForResponse("/volumes/create", spec);
      if (response.statusCode() != 200 && response.statusCode() != 201) {
         throw new IOException("Docker API 返回 " + response.statusCode() + ": " + response.body());
      }
   }

   public void removeVolume(String name) throws IOException, InterruptedException {
      this.delete("/volumes/" + urlEncode(name));
   }

   public JsonNode inspectVolumeRaw(String name) throws IOException, InterruptedException {
      return this.getJson("/volumes/" + urlEncode(name));
   }

   private JsonNode getJson(String pathAndQuery) throws IOException, InterruptedException {
      HttpRequest request = this.request(pathAndQuery).GET().build();
      HttpResponse<String> response = HTTP.send(request, BodyHandlers.ofString());
      if (response.statusCode() != 200) {
         throw new IOException("Docker API 返回 " + response.statusCode() + ": " + response.body());
      } else {
         return MAPPER.readTree(response.body());
      }
   }

   private void postEmpty(String pathAndQuery) throws IOException, InterruptedException {
      HttpRequest request = this.request(pathAndQuery).POST(BodyPublishers.noBody()).build();
      HttpResponse<String> response = HTTP.send(request, BodyHandlers.ofString());
      if (response.statusCode() != 200 && response.statusCode() != 204) {
         throw new IOException("Docker API 返回 " + response.statusCode() + ": " + response.body());
      }
   }

   private HttpResponse<String> postJsonForResponse(String pathAndQuery, Map<String, Object> body) throws IOException, InterruptedException {
      HttpRequest request = this.request(pathAndQuery)
         .header("Content-Type", "application/json")
         .POST(BodyPublishers.ofString(MAPPER.writeValueAsString(body == null ? Map.of() : body)))
         .build();
      return HTTP.send(request, BodyHandlers.ofString());
   }

   private void delete(String pathAndQuery) throws IOException, InterruptedException {
      HttpRequest request = this.request(pathAndQuery).DELETE().build();
      HttpResponse<String> response = HTTP.send(request, BodyHandlers.ofString());
      if (response.statusCode() != 200 && response.statusCode() != 204) {
         throw new IOException("Docker API 返回 " + response.statusCode() + ": " + response.body());
      }
   }

   private Builder request(String pathAndQuery) {
      return HttpRequest.newBuilder(URI.create(this.baseUrl + pathAndQuery)).timeout(Duration.ofSeconds(30L));
   }

   private static String readError(HttpResponse<InputStream> response) {
      try {
         String var5;
         try (InputStream in = response.body()) {
            String body = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            JsonNode node = MAPPER.readTree(body);
            String message = node.path("message").asText("");
            if (!message.isBlank()) {
               return message;
            }

            var5 = body.length() > 200 ? body.substring(0, 200) : body;
         }

         return var5;
      } catch (Exception var8) {
         return "(无法读取错误详情)";
      }
   }

   private static String formatPorts(JsonNode ports) {
      if (ports.isArray() && !ports.isEmpty()) {
         StringBuilder sb = new StringBuilder();

         for (JsonNode p : ports) {
            if (sb.length() > 0) {
               sb.append(", ");
            }

            String ip = p.path("IP").asText("");
            int publicPort = p.path("PublicPort").asInt(0);
            int privatePort = p.path("PrivatePort").asInt(0);
            String type = p.path("Type").asText("tcp");
            if (publicPort > 0) {
               sb.append(ip).append(':').append(publicPort).append("->").append(privatePort).append('/').append(type);
            } else {
               sb.append(privatePort).append('/').append(type);
            }
         }

         return sb.toString();
      } else {
         return "";
      }
   }

   private static String firstNetwork(JsonNode item) {
      JsonNode networks = item.path("NetworkSettings").path("Networks");
      if (networks.isObject()) {
         Iterator<String> it = networks.fieldNames();
         if (it.hasNext()) {
            return it.next();
         }
      }

      return "";
   }

   private static String epochToCliDate(long epochSecond) {
      return epochSecond <= 0L
         ? ""
          : CLI_DATE_FORMATTER.withLocale(Locale.getDefault(Locale.Category.FORMAT))
             .withZone(ZoneId.systemDefault()).format(Instant.ofEpochSecond(epochSecond)) + " CST";
   }

   private static String epochToIso(long epochSecond) {
      return epochSecond <= 0L ? "" : Instant.ofEpochSecond(epochSecond).toString();
   }

   private static String isoOrNull(String iso) {
      return iso == null ? "" : iso;
   }

   private static String humanSize(long bytes) {
      if (bytes <= 0L) {
         return "0B";
      } else {
         String[] units = new String[]{"B", "KB", "MB", "GB", "TB"};
         double value = (double)bytes;

         int unit;
         for (unit = 0; value >= 1024.0 && unit < units.length - 1; unit++) {
            value /= 1024.0;
         }

         return unit == 0 ? (int)value + units[unit] : String.format("%.1f%s", value, units[unit]);
      }
   }

   private static void appendDeleted(StringBuilder sb, String title, JsonNode deleted) {
      if (deleted.isArray() && !deleted.isEmpty()) {
         sb.append(title).append(":\n");

         for (JsonNode item : deleted) {
            String text = item.isTextual() ? item.asText("") : item.toString();
            sb.append("  ").append(text).append('\n');
         }
      }
   }

   private static String urlEncode(String raw) {
      return URLEncoder.encode(raw == null ? "" : raw, StandardCharsets.UTF_8);
   }

   static class DemuxInputStream extends InputStream {
      private final InputStream in;
      private long frameRemaining = -1L;
      private boolean probed;
      private byte[] preamble;
      private int preamblePos;

      DemuxInputStream(InputStream in) {
         this.in = new BufferedInputStream(in, 8192);
      }

      @Override
      public int read() throws IOException {
         if (!this.probed) {
            this.probe();
         }

         if (this.preamble != null) {
            if (this.preamblePos < this.preamble.length) {
               return this.preamble[this.preamblePos++] & 0xFF;
            }

            this.preamble = null;
         }

         if (this.frameRemaining == 0L) {
            this.skipToNextFrame();
         }

         if (this.frameRemaining > 0L) {
            this.frameRemaining--;
            return this.in.read();
         } else {
            return this.in.read();
         }
      }

      @Override
      public int read(byte[] buffer, int offset, int length) throws IOException {
         if (!this.probed) {
            this.probe();
         }

         if (this.preamble != null) {
            int n = Math.min(length, this.preamble.length - this.preamblePos);
            System.arraycopy(this.preamble, this.preamblePos, buffer, offset, n);
            this.preamblePos += n;
            if (this.preamblePos >= this.preamble.length) {
               this.preamble = null;
            }

            return n;
         } else {
            if (this.frameRemaining == 0L) {
               this.skipToNextFrame();
            }

            if (this.frameRemaining > 0L) {
               int want = (int)Math.min((long)length, this.frameRemaining);
               int n = this.in.read(buffer, offset, want);
               if (n > 0) {
                  this.frameRemaining -= (long)n;
               }

               return n;
            } else {
               return this.in.read(buffer, offset, length);
            }
         }
      }

      private void probe() throws IOException {
         this.probed = true;
         this.in.mark(9);
         byte[] head = new byte[8];
         int read = 0;

         while (read < 8) {
            int n = this.in.read(head, read, 8 - read);
            if (n < 0) {
               this.in.reset();
               this.frameRemaining = -1L;
               return;
            }

            read += n;
         }

         int type = head[0] & 255;
         boolean paddingZero = head[1] == 0 && head[2] == 0 && head[3] == 0;
         long frameLen = ((long)head[4] & 255L) << 24 | ((long)head[5] & 255L) << 16 | ((long)head[6] & 255L) << 8 | (long)head[7] & 255L;
         if ((type == 0 || type == 1 || type == 2) && paddingZero && frameLen > 0L && frameLen <= 16777216L) {
            this.frameRemaining = frameLen;
         } else {
            this.in.reset();
            this.preamble = head;
            this.preamblePos = 0;
            this.frameRemaining = -1L;
         }
      }

      private void skipToNextFrame() throws IOException {
         byte[] head = new byte[8];
         int read = 0;

         while (read < 8) {
            int n = this.in.read(head, read, 8 - read);
            if (n < 0) {
               this.frameRemaining = -1L;
               return;
            }

            read += n;
         }

         int type = head[0] & 255;
         long frameLen = ((long)head[4] & 255L) << 24 | ((long)head[5] & 255L) << 16 | ((long)head[6] & 255L) << 8 | (long)head[7] & 255L;
         if ((type == 0 || type == 1 || type == 2) && frameLen <= 16777216L) {
            this.frameRemaining = frameLen;
         } else {
            this.preamble = head;
            this.preamblePos = 0;
            this.frameRemaining = -1L;
         }
      }
   }
}

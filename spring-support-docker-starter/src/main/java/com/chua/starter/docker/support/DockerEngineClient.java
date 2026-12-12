/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.fasterxml.jackson.databind.JsonNode
 *  com.fasterxml.jackson.databind.ObjectMapper
 *  lombok.Generated
 *  org.slf4j.Logger
 *  org.slf4j.LoggerFactory
 */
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
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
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
    private static final int DEMUX_MAX_FRAME = 0x1000000;
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5L)).build();
    private final String baseUrl;

    public DockerEngineClient(String baseUrl) {
        String url;
        String string = url = baseUrl == null ? "" : baseUrl.trim();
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
        ArrayList<Map<String, Object>> list = new ArrayList<Map<String, Object>>();
        for (JsonNode item : root) {
            LinkedHashMap<String, String> m = new LinkedHashMap<String, String>();
            String id = item.path("Id").asText("");
            m.put("id", id.length() > 12 ? id.substring(0, 12) : id);
            String name = "";
            JsonNode names = item.path("Names");
            if (names.isArray() && names.size() > 0 && (name = names.get(0).asText("")).startsWith("/")) {
                name = name.substring(1);
            }
            m.put("name", name);
            m.put("image", item.path("Image").asText(""));
            m.put("state", item.path("State").asText(""));
            m.put("status", item.path("Status").asText(""));
            m.put("ports", DockerEngineClient.formatPorts(item.path("Ports")));
            m.put("network", DockerEngineClient.firstNetwork(item));
            m.put("createdAt", DockerEngineClient.epochToCliDate(item.path("Created").asLong(0L)));
            list.add(m);
        }
        return list;
    }

    public void containerAction(String containerId, String action) throws IOException, InterruptedException {
        this.postEmpty("/containers/" + DockerEngineClient.urlEncode(containerId) + "/" + action);
    }

    public String containerLogs(String containerId, int tail) throws IOException, InterruptedException {
        HttpRequest request = this.request("/containers/" + DockerEngineClient.urlEncode(containerId) + "/logs?stdout=1&stderr=1&timestamps=0&tail=" + tail).GET().build();
        HttpResponse<InputStream> response = HTTP.send(request, HttpResponse.BodyHandlers.ofInputStream());
        if (response.statusCode() != 200) {
            throw new IOException("Docker API \u8fd4\u56de " + response.statusCode() + ": " + DockerEngineClient.readError(response));
        }
        try (DemuxInputStream in = new DemuxInputStream(response.body());){
            String string = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            return string;
        }
    }

    public InputStream streamLogs(String containerId, int tail) throws IOException, InterruptedException {
        HttpRequest request = this.request("/containers/" + DockerEngineClient.urlEncode(containerId) + "/logs?stdout=1&stderr=1&follow=1&timestamps=0&tail=" + tail).GET().build();
        HttpResponse<InputStream> response = HTTP.send(request, HttpResponse.BodyHandlers.ofInputStream());
        if (response.statusCode() != 200) {
            throw new IOException("Docker API \u8fd4\u56de " + response.statusCode() + ": " + DockerEngineClient.readError(response));
        }
        return new DemuxInputStream(response.body());
    }

    public List<Map<String, Object>> listImages() throws IOException, InterruptedException {
        JsonNode root = this.getJson("/images/json");
        ArrayList<Map<String, Object>> list = new ArrayList<Map<String, Object>>();
        for (JsonNode item : root) {
            LinkedHashMap<String, String> m = new LinkedHashMap<String, String>();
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
            m.put("size", DockerEngineClient.humanSize(item.path("Size").asLong(0L)));
            m.put("createdAt", DockerEngineClient.epochToIso(item.path("Created").asLong(0L)));
            list.add(m);
        }
        return list;
    }

    public List<Map<String, Object>> listNetworks() throws IOException, InterruptedException {
        JsonNode root = this.getJson("/networks");
        ArrayList<Map<String, Object>> list = new ArrayList<Map<String, Object>>();
        for (JsonNode item : root) {
            LinkedHashMap<String, Object> m = new LinkedHashMap<String, Object>();
            m.put("id", item.path("Id").asText(""));
            m.put("name", item.path("Name").asText(""));
            m.put("driver", item.path("Driver").asText(""));
            m.put("scope", item.path("Scope").asText(""));
            m.put("internal", item.path("Internal").asBoolean(false));
            m.put("createdAt", DockerEngineClient.isoOrNull(item.path("Created").asText("")));
            list.add(m);
        }
        return list;
    }

    public List<Map<String, Object>> listVolumes() throws IOException, InterruptedException {
        JsonNode root = this.getJson("/volumes");
        ArrayList<Map<String, Object>> list = new ArrayList<Map<String, Object>>();
        for (JsonNode item : root.path("Volumes")) {
            LinkedHashMap<String, String> m = new LinkedHashMap<String, String>();
            m.put("name", item.path("Name").asText(""));
            m.put("driver", item.path("Driver").asText(""));
            m.put("mountpoint", item.path("Mountpoint").asText(""));
            m.put("createdAt", DockerEngineClient.isoOrNull(item.path("CreatedAt").asText("")));
            list.add(m);
        }
        return list;
    }

    public Map<String, Object> prune() throws IOException, InterruptedException {
        HttpRequest request = this.request("/system/prune?containers=1&images=1&networks=1&volumes=1").timeout(Duration.ofSeconds(120L)).POST(HttpRequest.BodyPublishers.noBody()).build();
        HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IOException("Docker API \u8fd4\u56de " + response.statusCode() + ": " + response.body());
        }
        JsonNode node = MAPPER.readTree(response.body());
        StringBuilder sb = new StringBuilder();
        DockerEngineClient.appendDeleted(sb, "Deleted Containers", node.path("ContainersDeleted"));
        DockerEngineClient.appendDeleted(sb, "Deleted Images", node.path("ImagesDeleted"));
        DockerEngineClient.appendDeleted(sb, "Deleted Networks", node.path("NetworksDeleted"));
        DockerEngineClient.appendDeleted(sb, "Deleted Volumes", node.path("VolumesDeleted"));
        long reclaimed = node.path("SpaceReclaimed").asLong(0L);
        sb.append("Total reclaimed space: ").append(DockerEngineClient.humanSize(reclaimed)).append('\n');
        LinkedHashMap<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("output", sb.toString());
        return out;
    }

    public JsonNode listContainersRaw(boolean all) throws IOException, InterruptedException {
        return this.getJson("/containers/json?all=" + (all ? 1 : 0));
    }

    public JsonNode inspectContainerRaw(String containerId) throws IOException, InterruptedException {
        return this.getJson("/containers/" + DockerEngineClient.urlEncode(containerId) + "/json");
    }

    public void removeContainer(String containerId, boolean force) throws IOException, InterruptedException {
        this.delete("/containers/" + DockerEngineClient.urlEncode(containerId) + (force ? "?force=1" : ""));
    }

    public String createContainer(String name, Map<String, Object> spec) throws IOException, InterruptedException {
        String path = "/containers/create" + (String)(name == null || name.isBlank() ? "" : "?name=" + DockerEngineClient.urlEncode(name));
        HttpResponse<String> response = this.postJsonForResponse(path, spec);
        if (response.statusCode() != 200 && response.statusCode() != 201) {
            throw new IOException("Docker API \u8fd4\u56de " + response.statusCode() + ": " + response.body());
        }
        return MAPPER.readTree(response.body()).path("Id").asText("");
    }

    public void startContainer(String containerId) throws IOException, InterruptedException {
        this.postEmpty("/containers/" + DockerEngineClient.urlEncode(containerId) + "/start");
    }

    public InputStream pullImageStream(String fromImage, String tag, String registryAuth) throws IOException, InterruptedException {
        HttpResponse<InputStream> response;
        String path = "/images/create?fromImage=" + DockerEngineClient.urlEncode(fromImage) + (String)(tag == null || tag.isBlank() ? "" : "&tag=" + DockerEngineClient.urlEncode(tag));
        HttpRequest.Builder builder = this.request(path).POST(HttpRequest.BodyPublishers.noBody());
        if (registryAuth != null && !registryAuth.isBlank()) {
            builder.header("X-Registry-Auth", registryAuth);
        }
        if ((response = HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofInputStream())).statusCode() != 200) {
            throw new IOException("Docker API \u8fd4\u56de " + response.statusCode() + ": " + DockerEngineClient.readError(response));
        }
        return response.body();
    }

    public void removeImage(String imageName, boolean force) throws IOException, InterruptedException {
        this.delete("/images/" + DockerEngineClient.urlEncode(imageName) + (force ? "?force=1" : ""));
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
            throw new IOException("Docker API \u8fd4\u56de " + response.statusCode() + ": " + response.body());
        }
    }

    public void removeNetwork(String id) throws IOException, InterruptedException {
        this.delete("/networks/" + DockerEngineClient.urlEncode(id));
    }

    public JsonNode inspectNetworkRaw(String name) throws IOException, InterruptedException {
        return this.getJson("/networks/" + DockerEngineClient.urlEncode(name));
    }

    public JsonNode listVolumesRaw() throws IOException, InterruptedException {
        return this.getJson("/volumes");
    }

    public void createVolume(Map<String, Object> spec) throws IOException, InterruptedException {
        HttpResponse<String> response = this.postJsonForResponse("/volumes/create", spec);
        if (response.statusCode() != 200 && response.statusCode() != 201) {
            throw new IOException("Docker API \u8fd4\u56de " + response.statusCode() + ": " + response.body());
        }
    }

    public void removeVolume(String name) throws IOException, InterruptedException {
        this.delete("/volumes/" + DockerEngineClient.urlEncode(name));
    }

    public JsonNode inspectVolumeRaw(String name) throws IOException, InterruptedException {
        return this.getJson("/volumes/" + DockerEngineClient.urlEncode(name));
    }

    private JsonNode getJson(String pathAndQuery) throws IOException, InterruptedException {
        HttpRequest request = this.request(pathAndQuery).GET().build();
        HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IOException("Docker API \u8fd4\u56de " + response.statusCode() + ": " + response.body());
        }
        return MAPPER.readTree(response.body());
    }

    private void postEmpty(String pathAndQuery) throws IOException, InterruptedException {
        HttpRequest request = this.request(pathAndQuery).POST(HttpRequest.BodyPublishers.noBody()).build();
        HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200 && response.statusCode() != 204) {
            throw new IOException("Docker API \u8fd4\u56de " + response.statusCode() + ": " + response.body());
        }
    }

    private HttpResponse<String> postJsonForResponse(String pathAndQuery, Map<String, Object> body) throws IOException, InterruptedException {
        HttpRequest request = this.request(pathAndQuery).header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(MAPPER.writeValueAsString(body == null ? Map.of() : body))).build();
        return HTTP.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private void delete(String pathAndQuery) throws IOException, InterruptedException {
        HttpRequest request = this.request(pathAndQuery).DELETE().build();
        HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200 && response.statusCode() != 204) {
            throw new IOException("Docker API \u8fd4\u56de " + response.statusCode() + ": " + response.body());
        }
    }

    private HttpRequest.Builder request(String pathAndQuery) {
        return HttpRequest.newBuilder(URI.create(this.baseUrl + pathAndQuery)).timeout(Duration.ofSeconds(30L));
    }

    /*
     * Enabled aggressive block sorting
     * Enabled unnecessary exception pruning
     * Enabled aggressive exception aggregation
     */
    private static String readError(HttpResponse<InputStream> response) {
        try (InputStream in = response.body();){
            String body = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            JsonNode node = MAPPER.readTree(body);
            String message = node.path("message").asText("");
            if (!message.isBlank()) {
                String string2 = message;
                return string2;
            }
            String string = body.length() > 200 ? body.substring(0, 200) : body;
            return string;
        }
        catch (Exception e) {
            return "(\u65e0\u6cd5\u8bfb\u53d6\u9519\u8bef\u8be6\u60c5)";
        }
    }

    private static String formatPorts(JsonNode ports) {
        if (!ports.isArray() || ports.isEmpty()) {
            return "";
        }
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
                continue;
            }
            sb.append(privatePort).append('/').append(type);
        }
        return sb.toString();
    }

    private static String firstNetwork(JsonNode item) {
        Iterator it;
        JsonNode networks = item.path("NetworkSettings").path("Networks");
        if (networks.isObject() && (it = networks.fieldNames()).hasNext()) {
            return (String)it.next();
        }
        return "";
    }

    private static String epochToCliDate(long epochSecond) {
        if (epochSecond <= 0L) {
            return "";
        }
        return DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss Z").withZone(ZoneId.systemDefault()).format(Instant.ofEpochSecond(epochSecond)) + " CST";
    }

    private static String epochToIso(long epochSecond) {
        if (epochSecond <= 0L) {
            return "";
        }
        return Instant.ofEpochSecond(epochSecond).toString();
    }

    private static String isoOrNull(String iso) {
        return iso == null ? "" : iso;
    }

    private static String humanSize(long bytes) {
        int unit;
        if (bytes <= 0L) {
            return "0B";
        }
        String[] units = new String[]{"B", "KB", "MB", "GB", "TB"};
        double value = bytes;
        for (unit = 0; value >= 1024.0 && unit < units.length - 1; value /= 1024.0, ++unit) {
        }
        if (unit == 0) {
            return (int)value + units[unit];
        }
        return String.format("%.1f%s", value, units[unit]);
    }

    private static void appendDeleted(StringBuilder sb, String title, JsonNode deleted) {
        if (!deleted.isArray() || deleted.isEmpty()) {
            return;
        }
        sb.append(title).append(":\n");
        for (JsonNode item : deleted) {
            String text = item.isTextual() ? item.asText("") : item.toString();
            sb.append("  ").append(text).append('\n');
        }
    }

    private static String urlEncode(String raw) {
        return URLEncoder.encode(raw == null ? "" : raw, StandardCharsets.UTF_8);
    }

    static class DemuxInputStream
    extends InputStream {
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
                --this.frameRemaining;
                return this.in.read();
            }
            return this.in.read();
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
            }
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
            }
            return this.in.read(buffer, offset, length);
        }

        private void probe() throws IOException {
            int n;
            this.probed = true;
            this.in.mark(9);
            byte[] head = new byte[8];
            for (int read = 0; read < 8; read += n) {
                n = this.in.read(head, read, 8 - read);
                if (n >= 0) continue;
                this.in.reset();
                this.frameRemaining = -1L;
                return;
            }
            int type = head[0] & 0xFF;
            boolean paddingZero = head[1] == 0 && head[2] == 0 && head[3] == 0;
            long frameLen = ((long)head[4] & 0xFFL) << 24 | ((long)head[5] & 0xFFL) << 16 | ((long)head[6] & 0xFFL) << 8 | (long)head[7] & 0xFFL;
            if ((type == 0 || type == 1 || type == 2) && paddingZero && frameLen > 0L && frameLen <= 0x1000000L) {
                this.frameRemaining = frameLen;
                return;
            }
            this.in.reset();
            this.preamble = head;
            this.preamblePos = 0;
            this.frameRemaining = -1L;
        }

        private void skipToNextFrame() throws IOException {
            int n;
            byte[] head = new byte[8];
            for (int read = 0; read < 8; read += n) {
                n = this.in.read(head, read, 8 - read);
                if (n >= 0) continue;
                this.frameRemaining = -1L;
                return;
            }
            int type = head[0] & 0xFF;
            long frameLen = ((long)head[4] & 0xFFL) << 24 | ((long)head[5] & 0xFFL) << 16 | ((long)head[6] & 0xFFL) << 8 | (long)head[7] & 0xFFL;
            if ((type == 0 || type == 1 || type == 2) && frameLen <= 0x1000000L) {
                this.frameRemaining = frameLen;
            } else {
                this.preamble = head;
                this.preamblePos = 0;
                this.frameRemaining = -1L;
            }
        }
    }
}


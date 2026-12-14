package com.chua.starter.filesystem.support.server;

import com.chua.common.support.network.http.HttpHeader;
import com.chua.common.support.network.http.HttpMethod;
import com.chua.common.support.network.server.filter.ReactiveFilterChain;
import com.chua.common.support.network.server.request.ServerRequest;
import com.chua.common.support.network.server.response.ServerResponse;
import com.chua.common.support.storage.FileStorage;
import com.chua.common.support.storage.MultipartStorage;
import com.chua.common.support.storage.metadata.Metadata;
import com.chua.common.support.storage.request.ExistObjectRequest;
import com.chua.common.support.storage.request.GetObjectRequest;
import com.chua.common.support.storage.request.ListObjectRequest;
import com.chua.common.support.storage.request.MultipartUploadPartRequest;
import com.chua.common.support.storage.request.PutObjectRequest;
import com.chua.common.support.storage.result.DeleteObjectResult;
import com.chua.common.support.storage.result.ExistObjectResult;
import com.chua.common.support.storage.result.GetObjectResult;
import com.chua.common.support.storage.result.ListObjectResult;
import com.chua.common.support.storage.result.MultipartPartResult;
import com.chua.common.support.storage.result.ObjectResult;
import com.chua.common.support.storage.result.PutObjectResult;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 文件服务器门户测试：只经 {@link FileStorageServerFilter#doFilter} 公开分发口断言业务结论
 * （206 区间、416 越界、If-Range 回退、200 直吐、zip 流式可解），不测过滤器内部实现。
 *
 * <p>存储后端是外部不可控依赖，用门户公开的 {@code addFileStorage} 注册内存替身注入
 * （supportsRange 两种实现对照下推/skip 两条链路）。请求/响应是框架契约，用手写桩
 * 复刻框架合并语义（body 优先、rawOutput 次之），不引 Mockito。</p>
 */
class FileStorageServerFilterPortalTest {

    /** 固定 1000 字节对象（内容即下标校验值，便于逐字节断言区间正确）。 */
    private static byte[] sampleBytes() {
        byte[] data = new byte[1000];
        for (int i = 0; i < data.length; i++) {
            data[i] = (byte) (i % 251);
        }
        return data;
    }

    private FileStorageServerFilter newFilter(FileStorage storage) {
        FileStorageSetting setting = FileStorageSetting.builder()
                .openPreview(true)
                .openDownload(true)
                .openRange(true)
                .openPathGuard(true)
                .build();
        FileStorageServerFilter filter = new FileStorageServerFilter(setting);
        filter.addFileStorage("default", storage);
        return filter;
    }

    private StubResponse dispatch(FileStorageServerFilter filter, StubRequest request) throws Exception {
        StubResponse response = new StubResponse();
        // ReactiveFilterChain 的 doFilter 返回 CompletionStage（非函数式 void），
        // 链尾直接放行：返回已完成阶段
        ReactiveFilterChain chain = (req, resp) -> CompletableFuture.completedFuture(null);
        filter.doFilter(request, response, chain).toCompletableFuture().join();
        return response;
    }

    @Test
    void rangeReturnsOnlyRequestedSliceWith206() throws Exception {
        MemFileStorage storage = new MemFileStorage(true);
        storage.put("a.bin", sampleBytes());
        FileStorageServerFilter filter = newFilter(storage);

        StubResponse resp = dispatch(filter, new StubRequest(HttpMethod.GET, "/default/a.bin")
                .header("Range", "bytes=100-199"));

        assertEquals(206, resp.status);
        assertEquals("bytes 100-199/1000", resp.header("Content-Range"));
        assertEquals("100", resp.header("Content-Length"));
        assertArrayEquals(java.util.Arrays.copyOfRange(sampleBytes(), 100, 200), resp.body());
        // 原生支持 Range 的后端必须收到 offset/length 下推，而不是整读
        assertEquals(100L, storage.lastOffset);
        assertEquals(100L, storage.lastLength);
    }

    @Test
    void rangeWithoutNativeSupportStillServesSlice() throws Exception {
        MemFileStorage storage = new MemFileStorage(false);
        storage.put("a.bin", sampleBytes());
        FileStorageServerFilter filter = newFilter(storage);

        StubResponse resp = dispatch(filter, new StubRequest(HttpMethod.GET, "/default/a.bin")
                .header("Range", "bytes=900-999"));

        assertEquals(206, resp.status);
        assertEquals("bytes 900-999/1000", resp.header("Content-Range"));
        assertArrayEquals(java.util.Arrays.copyOfRange(sampleBytes(), 900, 1000), resp.body());
        // 不支持原生偏移：走整流 skip，不能误把 offset 下推给存储
        assertEquals(-1L, storage.lastOffset);
    }

    @Test
    void rangeBeyondEndReturns416() throws Exception {
        MemFileStorage storage = new MemFileStorage(true);
        storage.put("a.bin", sampleBytes());
        FileStorageServerFilter filter = newFilter(storage);

        StubResponse resp = dispatch(filter, new StubRequest(HttpMethod.GET, "/default/a.bin")
                .header("Range", "bytes=1000-1100"));

        assertEquals(416, resp.status);
        assertEquals("bytes */1000", resp.header("Content-Range"));
        assertEquals(0, resp.body().length);
    }

    @Test
    void ifRangeMismatchFallsBackToFull200() throws Exception {
        MemFileStorage storage = new MemFileStorage(true);
        storage.put("a.bin", sampleBytes());
        FileStorageServerFilter filter = newFilter(storage);

        StubResponse resp = dispatch(filter, new StubRequest(HttpMethod.GET, "/default/a.bin")
                .header("Range", "bytes=100-199")
                .header("If-Range", "\"stale-etag\""));

        assertEquals(200, resp.status);
        assertEquals("1000", resp.header("Content-Length"));
        assertEquals(1000, resp.body().length);
    }

    @Test
    void plainGetStreamsWholeObject() throws Exception {
        MemFileStorage storage = new MemFileStorage(true);
        storage.put("a.bin", sampleBytes());
        FileStorageServerFilter filter = newFilter(storage);

        StubResponse resp = dispatch(filter, new StubRequest(HttpMethod.GET, "/default/a.bin"));

        assertEquals(200, resp.status);
        assertEquals("1000", resp.header("Content-Length"));
        assertArrayEquals(sampleBytes(), resp.body());
    }

    @Test
    void zipActionProducesDecodableArchive() throws Exception {
        MemFileStorage storage = new MemFileStorage(true);
        storage.put("a.txt", "hello-a".getBytes(StandardCharsets.UTF_8));
        storage.put("b.txt", "hello-b".getBytes(StandardCharsets.UTF_8));

        StubResponse resp = dispatch(newFilter(storage),
                new StubRequest(HttpMethod.GET, "/default")
                        .param("action", "zip")
                        .param("sources", "a.txt\nb.txt"));

        assertEquals(200, resp.status);
        assertTrue(resp.header("Content-Type").contains("zip"));
        List<String> names = new ArrayList<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(resp.body()), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                names.add(entry.getName());
                zis.readAllBytes();
            }
        }
        assertTrue(names.contains("a.txt/a.txt"), names.toString());
        assertTrue(names.contains("b.txt/b.txt"), names.toString());
    }

    // ---------- 替身：内存存储（外部依赖注入点，复刻 SPI 契约语义） ----------

    /** 内存 {@link FileStorage} 替身；{@code nativeRange} 决定是否真执行 offset/length。 */
    static class MemFileStorage implements FileStorage {
        private final Map<String, byte[]> objects = new LinkedHashMap<>();
        private final boolean nativeRange;
        long lastOffset = -1L;
        long lastLength = -1L;

        MemFileStorage(boolean nativeRange) {
            this.nativeRange = nativeRange;
        }

        void put(String key, byte[] data) {
            objects.put(key, data);
        }

        @Override
        public boolean supportsRange() {
            return nativeRange;
        }

        @Override
        public PutObjectResult putObject(PutObjectRequest request) {
            return PutObjectResult.builder().resultCode(ObjectResult.ResultCode.SUCCESS).build();
        }

        @Override
        public GetObjectResult getObject(GetObjectRequest request) {
            String key = request.getKey();
            byte[] data = objects.get(key);
            if (data == null) {
                return GetObjectResult.builder()
                        .resultCode(ObjectResult.ResultCode.FAILURE)
                        .message("not found: " + key)
                        .build();
            }
            Metadata meta = Metadata.builder()
                    .name(key.substring(key.lastIndexOf('/') + 1))
                    .path(key.contains("/") ? key.substring(0, key.lastIndexOf('/')) : "")
                    .size(data.length)
                    .lastModified(1700000000000L)
                    .etag("\"" + Long.toHexString(data.length) + "-1\"")
                    .build();
            long offset = nativeRange ? request.getOffset() : 0L;
            long length = nativeRange ? request.getLength() : -1L;
            lastOffset = nativeRange ? request.getOffset() : -1L;
            lastLength = nativeRange ? request.getLength() : -1L;
            byte[] slice;
            if (length < 0) {
                slice = java.util.Arrays.copyOfRange(data, (int) offset, data.length);
            } else {
                slice = java.util.Arrays.copyOfRange(data, (int) offset,
                        (int) Math.min(data.length, offset + length));
            }
            return GetObjectResult.builder()
                    .resultCode(ObjectResult.ResultCode.SUCCESS)
                    .inputStream(new ByteArrayInputStream(slice))
                    .metadata(meta)
                    .build();
        }

        @Override
        public GetObjectResult getObject(String key) {
            // GetObjectRequest.getKey() 只拼 filePath/fileName、忽略 key 字段，
            // 故按真实拼法拆成两段再走请求版（与 FileSystemFileStorage 同口径）
            int slash = key.lastIndexOf('/');
            if (slash < 0) {
                return getObject(GetObjectRequest.builder().fileName(key).build());
            }
            return getObject(GetObjectRequest.builder()
                    .filePath(key.substring(0, slash))
                    .fileName(key.substring(slash + 1))
                    .build());
        }

        @Override
        public DeleteObjectResult deleteObject(String key) {
            objects.remove(key);
            return DeleteObjectResult.builder().resultCode(ObjectResult.ResultCode.SUCCESS).build();
        }

        @Override
        public ExistObjectResult existObject(ExistObjectRequest request) {
            return ExistObjectResult.builder()
                    .resultCode(ObjectResult.ResultCode.SUCCESS)
                    .exists(objects.containsKey(request.getKey()))
                    .build();
        }

        @Override
        public ListObjectResult listObject(ListObjectRequest request) {
            String dir = request.getFilePath() == null ? "" : request.getFilePath();
            List<Metadata> items = new ArrayList<>();
            for (Map.Entry<String, byte[]> e : objects.entrySet()) {
                String k = e.getKey();
                String parent = k.contains("/") ? k.substring(0, k.lastIndexOf('/')) : "";
                if (dir.equals(parent)) {
                    items.add(Metadata.builder()
                            .name(k.substring(k.lastIndexOf('/') + 1))
                            .path(parent)
                            .size(e.getValue().length)
                            .lastModified(1700000000000L)
                            .build());
                }
            }
            return ListObjectResult.builder()
                    .resultCode(ObjectResult.ResultCode.SUCCESS)
                    .metadata(items)
                    .total(items.size())
                    .build();
        }

        @Override
        public MultipartStorage createMultipartStorage() {
            return null;
        }

        @Override
        public void close() {
            // 无资源
        }
    }

    // ---------- 桩：框架请求/响应契约（复刻 resolveBody 合并语义） ----------

    /** 最小 {@link ServerRequest} 桩：字段驱动，只实现过滤器实际读取面。 */
    static class StubRequest implements ServerRequest {
        private final HttpMethod method;
        private final String path;
        private final Map<String, String> headers = new HashMap<>();
        private final Map<String, String> params = new HashMap<>();
        private final Map<String, Object> attributes = new HashMap<>();

        StubRequest(HttpMethod method, String path) {
            this.method = method;
            this.path = path;
        }

        StubRequest header(String name, String value) {
            headers.put(name, value);
            return this;
        }

        StubRequest param(String name, String value) {
            params.put(name, value);
            return this;
        }

        @Override public String getUri() { return path; }
        @Override public String getPath() { return path; }
        @Override public HttpMethod getMethod() { return method; }
        @Override public String getHeader(String name) { return headers.get(name); }
        @Override public HttpHeader getHeaders() { return HttpHeader.create(); }
        @Override public Map<String, String> getParams() { return params; }
        @Override public String getParam(String name) { return params.get(name); }
        @Override public String getContentType() { return null; }
        @Override public long getContentLength() { return -1L; }
        @Override public byte[] getBody() { return new byte[0]; }
        @Override public String getBodyString() { return null; }
        @Override public InputStream getInputStream() { return new ByteArrayInputStream(new byte[0]); }
        @Override public String getRemoteAddress() { return "127.0.0.1"; }
        @Override public int getRemotePort() { return 0; }
        @Override public Map<String, Object> getAttributes() { return attributes; }
        @Override public Object getAttribute(String name) { return attributes.get(name); }
        @Override public void setAttribute(String name, Object value) { attributes.put(name, value); }
    }

    /**
     * {@link ServerResponse} 桩：输出流落 {@link ByteArrayOutputStream}，
     * {@link #body()} 按框架 {@code resolveBody} 同口径（body 非空优先、其次 rawOutput）。
     */
    static class StubResponse implements ServerResponse {
        int status = 200;
        private final Map<String, String> headers = new LinkedHashMap<>();
        private byte[] body;
        private final ByteArrayOutputStream raw = new ByteArrayOutputStream();
        private boolean ended;

        String header(String name) { return headers.get(name); }

        byte[] body() {
            if (body != null) {
                return body;
            }
            return raw.toByteArray();
        }

        @Override public ServerResponse setStatus(int statusCode) { this.status = statusCode; return this; }
        @Override public int getStatus() { return status; }
        @Override public ServerResponse setHeader(String name, String value) { headers.put(name, value); return this; }
        @Override public String getHeader(String name) { return headers.get(name); }
        @Override public HttpHeader getHeaders() { return HttpHeader.create(); }
        @Override public ServerResponse setContentType(String contentType) { return setHeader("Content-Type", contentType); }
        @Override public String getContentType() { return getHeader("Content-Type"); }
        @Override public ServerResponse setBody(byte[] b) { this.body = b; return this; }
        @Override public ServerResponse setBody(String b) { this.body = b == null ? null : b.getBytes(StandardCharsets.UTF_8); return this; }
        @Override public byte[] getBody() { return body(); }
        @Override public OutputStream getOutputStream() { return raw; }
        @Override public ServerResponse sendRedirect(String location) { setStatus(302); setHeader("Location", location); return this; }
        @Override public ServerResponse sendError(int code, String message) { setStatus(code); setBody(message); return this; }
        @Override public void flush() { /* 桩无通道 */ }
        @Override public boolean isCommitted() { return ended; }
        @Override public boolean isEnded() { return ended; }
        @Override public void end() { this.ended = true; }
        @Override public ServerResponse end(String b) { setBody(b); end(); return this; }
        @Override public ServerResponse end(int code, String b) { setStatus(code); setBody(b); end(); return this; }
        @Override public ServerResponse end(byte[] b) { setBody(b); end(); return this; }
        @Override public ServerResponse end(java.nio.ByteBuffer b) { return end((byte[]) null); }
        @Override public void writeRaw(byte[] bytes) {
            try {
                raw.write(bytes);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }
        @Override public ServerResponse sse() { setContentType("text/event-stream"); return this; }
        @Override public void sseEvent(String event, String data) { /* 桩忽略 */ }
        @Override public void sseClose() { end(); }
        @Override public ServerResponse reset() { return this; }
    }
}

package com.chua.starter.osgi.controller;

import com.chua.common.support.osgi.OsgiBundle;
import com.chua.common.support.osgi.OsgiLauncher;
import com.chua.common.support.osgi.OsgiServiceDescriptor;
import com.chua.starter.logger.event.OsgiLogEvent;
import com.chua.starter.osgi.properties.OsgiProperties;
import com.chua.starter.osgi.support.realtime.OsgiLogPublisher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpStatus;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link OsgiMonitorController} 生命周期与批量操作单元测试。
 *
 * <p>不依赖 Mockito / spring-test：启动器与 bundle 用手写 Fake 实现，
 * 上传文件用手写 Stub 实现；全部用例经控制器公开端点或包内静态门禁入口驱动，
 * 不通过反射调用私有助手。</p>
 *
 * <p>覆盖点（对应本轮加固）：
 * <ul>
 *   <li>批量端点：空列表 / 超 100 条 / 混合成败 / 不存在 bundle / 根因解包</li>
 *   <li>生命周期：成功 / 异常重抛 / Error 重抛 / 超时报错 / &le;0 直通（经公开 start）</li>
 *   <li>上传限额：空文件拒绝 / 未超 / 超限（错误信息含 max-upload-bytes）/ &le;0 不限（经公开 install）</li>
 *   <li>jars 索引：按 location 关联 bundle、重复取首个、未安装回填 MANIFEST</li>
 *   <li>卸载：成功 / bundle 不存在 / 启动器返回 false（经公开 uninstall）</li>
 *   <li>manage-enabled 开关关闭时拒绝变更</li>
 * </ul></p>
 *
 * @author CH
 * @since 4.0.0.51
 */
class OsgiMonitorControllerTest {

    private FakeLauncher launcher;
    private OsgiProperties properties;
    private RecordingPublisher publisher;
    private OsgiMonitorController controller;

    @BeforeEach
    void setUp() {
        launcher = new FakeLauncher();
        properties = new OsgiProperties();
        publisher = new RecordingPublisher();
        controller = new OsgiMonitorController(launcher, null, properties, publisher, null);
    }

    // ------------------------------------------------------------------
    // 管理端点访问门禁（@ModelAttribute 调用的静态判定本体）
    // ------------------------------------------------------------------

    @Test
    void endpointAccessRejectsPublicAddressWhenNoToken() {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> OsgiMonitorController.checkEndpointAccess("", true, null, null, "8.8.8.8"));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatusCode());
        assertTrue(ex.getReason() != null && ex.getReason().contains("plugin.osgi.endpoint.access-token"),
                "拒绝原因应告知如何配置访问令牌: " + ex.getReason());
    }

    @Test
    void endpointAccessRejectsPrivateNetworkWhenNotAllowed() {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> OsgiMonitorController.checkEndpointAccess("", false, null, null, "172.16.9.194"));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatusCode());
        // 关闭内网放行后只有回环仍可通过；打开内网放行后 RFC1918 / IPv6 ULA 来源可通过
        assertDoesNotThrow(() -> OsgiMonitorController.checkEndpointAccess("", false, null, null, "127.0.0.1"));
        assertDoesNotThrow(() -> OsgiMonitorController.checkEndpointAccess("", true, null, null, "172.16.9.194"));
        assertDoesNotThrow(() -> OsgiMonitorController.checkEndpointAccess("", true, null, null, "192.168.50.101"));
        assertDoesNotThrow(() -> OsgiMonitorController.checkEndpointAccess("", true, null, null, "10.1.2.3"));
        assertDoesNotThrow(() -> OsgiMonitorController.checkEndpointAccess("", true, null, null, "::1"));
        assertDoesNotThrow(() -> OsgiMonitorController.checkEndpointAccess("", true, null, null, "fd00::1"));
    }

    @Test
    void endpointAccessRequiresTokenFromAnyOriginOnceConfigured() {
        assertThrows(ResponseStatusException.class,
                () -> OsgiMonitorController.checkEndpointAccess("s3cret", true, null, null, "127.0.0.1"));
        assertThrows(ResponseStatusException.class,
                () -> OsgiMonitorController.checkEndpointAccess("s3cret", true, "wrong", null, "127.0.0.1"));
        assertDoesNotThrow(() -> OsgiMonitorController.checkEndpointAccess(" s3cret ", true, "s3cret", null, "8.8.8.8"));
        assertDoesNotThrow(() -> OsgiMonitorController.checkEndpointAccess("s3cret", true, null, "Bearer s3cret", "8.8.8.8"));
        assertDoesNotThrow(() -> OsgiMonitorController.checkEndpointAccess("s3cret", true, null, "bearer   s3cret ", "8.8.8.8"));
    }

    @Test
    void endpointAccessRejectsNonLiteralRemoteAddress() {
        // 非 IP 字面量不做 DNS 解析，按拒绝处理（fail-closed），也不阻塞请求线程
        assertThrows(ResponseStatusException.class,
                () -> OsgiMonitorController.checkEndpointAccess("", true, null, null, "example.com"));
    }

    // ------------------------------------------------------------------
    // 批量启动 / 批量卸载（公共端点 → requireManageEnabled + 锁 + doBatch）
    // ------------------------------------------------------------------

    @Test
    void batchStartMixedResults() {
        FakeBundle started = launcher.addBundle("plugin.a", "RESOLVED");
        FakeBundle active = launcher.addBundle("plugin.b", "ACTIVE");
        FakeBundle broken = launcher.addBundle("plugin.bad", "RESOLVED");
        broken.startError = new IllegalStateException("启动炸了",
                new IllegalArgumentException("底层根因"));

        Map<String, Object> result = controller.batchStart(List.of("plugin.a", "missing", "plugin.b", "plugin.bad"));

        assertEquals(4, result.get("total"));
        assertEquals(2, result.get("successCount"));
        assertEquals(2, result.get("failureCount"));

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) result.get("items");
        assertEquals("plugin.a", items.get(0).get("symbolicName"));
        assertEquals(Boolean.TRUE, items.get(0).get("success"));
        assertEquals("missing", items.get(1).get("symbolicName"));
        assertEquals(Boolean.FALSE, items.get(1).get("success"));
        assertEquals("bundle 不存在: missing", items.get(1).get("error"));
        assertEquals(Boolean.TRUE, items.get(2).get("success"));
        assertEquals(Boolean.FALSE, items.get(3).get("success"));
        // 根因解包：报错给出最底层原因，而不是包装层的「启动炸了」
        assertEquals("底层根因", items.get(3).get("error"));

        // RESOLVED 的被启动；已 ACTIVE 的跳过启动
        assertEquals(1, started.startCount);
        assertEquals(0, active.startCount);
        // 批量日志：一条 start + 一条 success 汇总
        assertTrue(publisher.hasStatus("batch-start", "start"));
        assertTrue(publisher.hasStatus("batch-start", "success"));
    }

    @Test
    void batchStartRejectsEmptyList() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> controller.batchStart(List.of()));
        assertEquals("批量操作目标不能为空", ex.getMessage());
    }

    @Test
    void batchStartRejectsNullList() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> controller.batchStart(null));
        assertEquals("批量操作目标不能为空", ex.getMessage());
    }

    @Test
    void batchStartRejectsOverLimit() {
        List<String> names = new ArrayList<>();
        for (int i = 0; i < 101; i++) {
            names.add("plugin." + i);
        }
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> controller.batchStart(names));
        assertEquals("批量操作一次最多 100 个 bundle: 101", ex.getMessage());
    }

    @Test
    void batchOperationsRejectedWhenManageDisabled() {
        properties.getEndpoint().setManageEnabled(false);
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> controller.batchStart(List.of("plugin.a")));
        assertTrue(ex.getMessage().contains("manage-enabled=true"));
        assertThrows(IllegalStateException.class, () -> controller.batchStop(List.of("plugin.a")));
        assertThrows(IllegalStateException.class, () -> controller.batchUninstall(List.of("plugin.a")));
    }

    @Test
    void batchUninstallReportsPerItemFailure() {
        launcher.addBundle("plugin.a", "ACTIVE");
        launcher.addBundle("plugin.b", "ACTIVE");
        launcher.uninstallFailures.add("plugin.b");

        Map<String, Object> result = controller.batchUninstall(List.of("plugin.a", "plugin.b"));

        assertEquals(2, result.get("total"));
        assertEquals(1, result.get("successCount"));
        assertEquals(1, result.get("failureCount"));

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) result.get("items");
        assertEquals(Boolean.TRUE, items.get(0).get("success"));
        assertEquals(Boolean.FALSE, items.get(1).get("success"));
        assertEquals("bundle 卸载失败: plugin.b", items.get(1).get("error"));
        assertTrue(launcher.uninstalled.contains("plugin.a"));
        assertFalse(launcher.uninstalled.contains("plugin.b"));
    }

    // ------------------------------------------------------------------
    // 卸载（公开端点 uninstall → requireManageEnabled + 锁 + doUninstall）
    // ------------------------------------------------------------------

    @Test
    void uninstallSuccess() {
        launcher.addBundle("plugin.a", "ACTIVE");
        Map<String, Object> result = controller.uninstall("plugin.a");
        assertEquals("plugin.a", result.get("symbolicName"));
        assertEquals(Boolean.TRUE, result.get("success"));
        assertTrue(launcher.uninstalled.contains("plugin.a"));
        assertTrue(publisher.hasStatus("uninstall", "success"));
    }

    @Test
    void uninstallMissingBundleRejected() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> controller.uninstall("nope"));
        assertEquals("bundle 不存在: nope", ex.getMessage());
    }

    @Test
    void uninstallLauncherFailurePropagates() {
        launcher.addBundle("plugin.a", "ACTIVE");
        launcher.uninstallResult = false;
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> controller.uninstall("plugin.a"));
        assertEquals("bundle 卸载失败: plugin.a", ex.getMessage());
        assertTrue(publisher.hasStatus("uninstall", "failure"));
        // 卸载失败不允许动框架状态
        assertFalse(launcher.uninstalled.contains("plugin.a"));
    }

    // ------------------------------------------------------------------
    // 生命周期：经公开 start / stop 驱动限时执行器
    // ------------------------------------------------------------------

    @Test
    void lifecycleTimeoutSuccess() {
        FakeBundle bundle = launcher.addBundle("plugin.a", "RESOLVED");
        Map<String, Object> result = controller.start("plugin.a");
        assertEquals(1, bundle.startCount);
        assertEquals("ACTIVE", bundle.state);
        assertEquals("ACTIVE", result.get("state"));
        assertTrue(publisher.hasStatus("start", "success"));
    }

    @Test
    void lifecycleTimeoutRethrowsRuntimeException() {
        FakeBundle bundle = launcher.addBundle("plugin.a", "RESOLVED");
        RuntimeException boom = new IllegalStateException("boom");
        bundle.startError = boom;
        RuntimeException ex = assertThrows(IllegalStateException.class,
                () -> controller.start("plugin.a"));
        assertSame(boom, ex);
        assertTrue(publisher.hasStatus("start", "failure"));
        assertEquals(0, bundle.stopCount);
    }

    @Test
    void lifecycleTimeoutRethrowsError() {
        FakeBundle bundle = launcher.addBundle("plugin.a", "RESOLVED");
        bundle.startError = new AssertionError("fatal");
        AssertionError ex = assertThrows(AssertionError.class,
                () -> controller.start("plugin.a"));
        assertEquals("fatal", ex.getMessage());
        assertFalse(publisher.hasStatus("start", "success"));
    }

    @Test
    void lifecycleTimeoutGivesUpWaiting() {
        properties.getEndpoint().setLifecycleTimeoutSeconds(1);
        FakeBundle bundle = launcher.addBundle("plugin.slow", "RESOLVED");
        bundle.startDelayMillis = 3000;
        long begin = System.currentTimeMillis();
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> controller.start("plugin.slow"));
        long cost = System.currentTimeMillis() - begin;
        assertTrue(ex.getMessage().contains("超过 1s 未完成"));
        assertTrue(ex.getMessage().contains("plugin.slow"));
        // 限时生效：约 1 秒放弃等待，而不是等满 3 秒
        assertTrue(cost < 2800, "应在超时后尽快返回，实际 " + cost + "ms");
        assertTrue(publisher.hasStatus("start", "failure"));
        assertEquals(1, bundle.startCount);
    }

    @Test
    void lifecycleTimeoutNonPositiveRunsInline() {
        properties.getEndpoint().setLifecycleTimeoutSeconds(0);
        FakeBundle bundle = launcher.addBundle("plugin.a", "RESOLVED");
        controller.start("plugin.a");
        // ≤0 不起工作线程，动作在调用线程上直接执行
        assertSame(Thread.currentThread(), bundle.lastStartThread);
        assertEquals(1, bundle.startCount);
    }

    // ------------------------------------------------------------------
    // 上传限额：经公开 install 入口驱动校验与落盘
    // ------------------------------------------------------------------

    @Test
    void uploadNullFileRejectedAsEmpty() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> controller.install(null, false));
        assertEquals("插件文件不能为空", ex.getMessage());
        assertNull(launcher.lastInstalled);
        assertTrue(publisher.hasStatus("install", "failure"));
    }

    @Test
    void uploadSizeUnderLimitInstallsBundle(@TempDir Path tempDir) throws IOException {
        properties.getDeploy().setDirectory(tempDir.toString());
        properties.getEndpoint().setMaxUploadBytes(1000);
        byte[] jar = osgiJar("probe.small");
        assertTrue(jar.length <= 1000, "样本应在上限内，实际 " + jar.length);

        Map<String, Object> result = controller.install(
                new StubMultipartFile("probe-small.jar", jar), false);

        assertEquals("INSTALLED", result.get("state"));
        assertTrue(Files.exists(tempDir.resolve("probe-small.jar")));
        assertEquals(launcher.lastInstalled, launcher.bundles.get("probe.fake"));
    }

    @Test
    void uploadSizeOverLimitRejected(@TempDir Path tempDir) throws IOException {
        properties.getDeploy().setDirectory(tempDir.toString());
        properties.getEndpoint().setMaxUploadBytes(1000);
        byte[] jar = osgiJar("probe.big", 2000);
        assertTrue(jar.length > 1000);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> controller.install(new StubMultipartFile("probe-big.jar", jar), false));

        assertTrue(ex.getMessage().contains("插件文件超过大小上限"));
        assertTrue(ex.getMessage().contains(jar.length + " > 1000"));
        // 错误信息必须带出配置项，便于使用方自行调整
        assertTrue(ex.getMessage().contains("max-upload-bytes"));
        assertFalse(Files.exists(tempDir.resolve("probe-big.jar")));
        assertNull(launcher.lastInstalled);
        assertTrue(publisher.hasStatus("install", "failure"));
    }

    @Test
    void uploadSizeNonPositiveLimitMeansUnlimited(@TempDir Path tempDir) throws IOException {
        properties.getDeploy().setDirectory(tempDir.toString());
        byte[] jarA = osgiJar("probe.unlimited.a", 3000);
        byte[] jarB = osgiJar("probe.unlimited.b", 3000);

        properties.getEndpoint().setMaxUploadBytes(0);
        Map<String, Object> zeroLimit = controller.install(
                new StubMultipartFile("unlimited-zero.jar", jarA), false);
        assertEquals("INSTALLED", zeroLimit.get("state"));
        assertTrue(Files.exists(tempDir.resolve("unlimited-zero.jar")));

        properties.getEndpoint().setMaxUploadBytes(-1);
        Map<String, Object> negativeLimit = controller.install(
                new StubMultipartFile("unlimited-negative.jar", jarB), false);
        assertEquals("INSTALLED", negativeLimit.get("state"));
        assertTrue(Files.exists(tempDir.resolve("unlimited-negative.jar")));
    }

    // ------------------------------------------------------------------
    // jars：公开端点按 location 关联 bundle（重复 location 首个生效、缺 location 跳过）
    // ------------------------------------------------------------------

    @Test
    @SuppressWarnings("unchecked")
    void jarsIndexesBundlesByLocationFirstWinsAndSkipsNull(@TempDir Path tempDir) throws IOException {
        properties.getDeploy().setDirectory(tempDir.toString());
        Path firstJar = tempDir.resolve("plugin-a.jar");
        Path secondJar = tempDir.resolve("plugin-b.jar");
        Files.write(firstJar, osgiJar("manifest.a"));
        Files.write(secondJar, osgiJar("manifest.b"));

        FakeBundle first = launcher.addBundle("plugin.first", "ACTIVE");
        first.location = firstJar.toUri().toString();
        FakeBundle duplicate = launcher.addBundle("plugin.duplicate", "RESOLVED");
        duplicate.location = first.location;
        FakeBundle anonymous = launcher.addBundle("plugin.anonymous", "RESOLVED");
        anonymous.location = null;

        List<Map<String, Object>> jars = controller.jars();

        assertEquals(2, jars.size());
        Map<String, Object> a = jars.stream()
                .filter(item -> "plugin-a.jar".equals(item.get("fileName")))
                .findFirst().orElseThrow();
        assertEquals(Boolean.TRUE, a.get("installed"));
        assertEquals("plugin.first", a.get("symbolicName"));
        assertEquals("ACTIVE", a.get("state"));
        Map<String, Object> b = jars.stream()
                .filter(item -> "plugin-b.jar".equals(item.get("fileName")))
                .findFirst().orElseThrow();
        assertEquals(Boolean.FALSE, b.get("installed"));
        assertEquals("manifest.b", b.get("symbolicName"));
        assertNull(b.get("state"));
    }

    // ------------------------------------------------------------------
    // install：start=false 只落框架不启动（回归：launcher 自动启动架空参数语义）
    // ------------------------------------------------------------------

    @Test
    void installStartFalseLeavesBundleInactive(@TempDir Path tempDir) throws IOException {
        properties.getDeploy().setDirectory(tempDir.toString());

        Map<String, Object> result = controller.install(
                new StubMultipartFile("probe-fake.jar", osgiJar("probe.fake")), false);

        assertFalse(launcher.lastAutoStart);
        assertEquals("probe.fake", launcher.lastInstalled.getSymbolicName());
        assertTrue(launcher.lastInstalledUrl.endsWith("probe-fake.jar"));
        assertEquals("INSTALLED", result.get("state"));
        assertFalse(launcher.bundles.get("probe.fake").isActive());
        // jar 已落盘到部署目录
        assertTrue(Files.exists(tempDir.resolve("probe-fake.jar")));
        assertTrue(publisher.hasStatus("install", "success"));
    }

    @Test
    void installStartTrueActivatesBundleWithoutDoubleStart(@TempDir Path tempDir) throws IOException {
        properties.getDeploy().setDirectory(tempDir.toString());

        Map<String, Object> result = controller.install(
                new StubMultipartFile("probe-fake.jar", osgiJar("probe.fake")), true);

        assertTrue(launcher.lastAutoStart);
        assertEquals("ACTIVE", result.get("state"));
        // launcher 安装时已启动（state=ACTIVE），controller 不得再重复 start
        FakeBundle installed = (FakeBundle) launcher.bundles.get("probe.fake");
        assertEquals(0, installed.startCount);
    }

    /**
     * 构造最小可用 OSGi bundle jar：仅含带 Bundle-SymbolicName 的 MANIFEST。
     */
    private byte[] osgiJar(String symbolicName) throws IOException {
        return osgiJar(symbolicName, 0);
    }

    /**
     * 构造指定体积的 OSGi bundle jar：用 marker 条目撑大文件，便于覆盖上传大小限制分支。
     */
    private byte[] osgiJar(String symbolicName, int payloadBytes) throws IOException {
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().putValue("Manifest-Version", "1.0");
        manifest.getMainAttributes().putValue("Bundle-SymbolicName", symbolicName);
        manifest.getMainAttributes().putValue("Bundle-Version", "1.0.0");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (JarOutputStream jar = new JarOutputStream(out, manifest)) {
            jar.putNextEntry(new JarEntry("marker.txt"));
            if (payloadBytes > 0) {
                // 用不可压缩的确定性字节撑大文件，避免 DEFLATE 把全零载荷压到阈值以内
                byte[] payload = new byte[payloadBytes];
                new Random(42L).nextBytes(payload);
                jar.write(payload);
            } else {
                jar.write("ok".getBytes(StandardCharsets.UTF_8));
            }
            jar.closeEntry();
        }
        return out.toByteArray();
    }

    // ------------------------------------------------------------------
    // 测试替身
    // ------------------------------------------------------------------

    /**
     * 手写启动器替身：维护符号名 → bundle 的内存表，支持注入卸载结果。
     */
    static class FakeLauncher implements OsgiLauncher {

        final Map<String, OsgiBundle> bundles = new LinkedHashMap<>();
        final List<String> uninstalled = new ArrayList<>();
        final Set<String> uninstallFailures = new HashSet<>();
        boolean uninstallResult = true;
        boolean active = true;

        FakeBundle addBundle(String symbolicName, String state) {
            FakeBundle bundle = new FakeBundle(bundles.size() + 1, symbolicName,
                    "file:/opt/plugins/" + symbolicName + ".jar", state);
            bundles.put(symbolicName, bundle);
            return bundle;
        }

        @Override
        public OsgiBundle getBundle(String symbolicName) {
            return bundles.get(symbolicName);
        }

        @Override
        public OsgiBundle getBundle(long bundleId) {
            for (OsgiBundle bundle : bundles.values()) {
                if (bundle.getBundleId() == bundleId) {
                    return bundle;
                }
            }
            return null;
        }

        @Override
        public List<OsgiBundle> getBundlesByLocation(String location) {
            List<OsgiBundle> result = new ArrayList<>();
            for (OsgiBundle bundle : bundles.values()) {
                if (bundle.getLocation() != null && bundle.getLocation().equals(location)) {
                    result.add(bundle);
                }
            }
            return result;
        }

        @Override
        public List<OsgiBundle> getBundlesByState(String state) {
            List<OsgiBundle> result = new ArrayList<>();
            for (OsgiBundle bundle : bundles.values()) {
                if (bundle.getState().equals(state)) {
                    result.add(bundle);
                }
            }
            return result;
        }

        @Override
        public List<OsgiBundle> getActiveBundles() {
            return getBundlesByState("ACTIVE");
        }

        @Override
        public long getBundleCount() {
            return bundles.size();
        }

        @Override
        public Map<String, Object> getFrameworkStats() {
            Map<String, Object> stats = new LinkedHashMap<>();
            stats.put("bundleCount", bundles.size());
            stats.put("active", active);
            return stats;
        }

        @Override
        public boolean uninstallBundle(String bundleSymbolicName) {
            if (!bundles.containsKey(bundleSymbolicName) || !uninstallResult
                    || uninstallFailures.contains(bundleSymbolicName)) {
                return false;
            }
            bundles.remove(bundleSymbolicName);
            uninstalled.add(bundleSymbolicName);
            return true;
        }

        @Override
        public boolean isActive() {
            return active;
        }

        @Override
        public void start(Map<String, String> config) {
            active = true;
        }

        @Override
        public void stop() {
            active = false;
        }

        @Override
        public <T> List<T> getServices(Class<T> type) {
            return new ArrayList<>();
        }

        @Override
        public <T> T getService(Class<T> type) {
            return null;
        }

        @Override
        public void releaseServices(Class<?> type) {
        }

        @Override
        public void releaseAllServices() {
        }

        @Override
        public List<OsgiBundle> getBundles() {
            return new ArrayList<>(bundles.values());
        }

        @Override
        public List<String> getRegisteredServiceTypes() {
            return List.of();
        }

        @Override
        public List<OsgiServiceDescriptor> getServiceDescriptors() {
            return List.of();
        }

        OsgiBundle lastInstalled;
        String lastInstalledUrl;
        boolean lastAutoStart = true;

        @Override
        public OsgiBundle installBundle(String url) {
            throw new UnsupportedOperationException("单测未覆盖");
        }

        /**
         * 双参安装：尊重 autoStart 语义——false 时 bundle 停在 INSTALLED，
         * 用于回归「install(start=false) 被 launcher 自动启动架空」的缺陷。
         */
        @Override
        public OsgiBundle installBundle(String url, boolean autoStart) {
            this.lastInstalledUrl = url;
            this.lastAutoStart = autoStart;
            FakeBundle bundle = new FakeBundle(bundles.size() + 1, "probe.fake", url,
                    autoStart ? "ACTIVE" : "INSTALLED");
            bundles.put("probe.fake", bundle);
            this.lastInstalled = bundle;
            return bundle;
        }

        @Override
        public OsgiBundle updateBundle(String bundleSymbolicName, String url) {
            throw new UnsupportedOperationException("单测未覆盖");
        }

        @Override
        public boolean isAutoStartInstalledBundles() {
            return false;
        }

        @Override
        public void setAutoStartInstalledBundles(boolean autoStart) {
        }
    }

    /**
     * 手写 bundle 替身：状态迁移可注入延迟与异常，用于超时与失败路径。
     */
    static class FakeBundle implements OsgiBundle {

        private final long bundleId;
        private final String symbolicName;
        private final String version = "1.0.0";
        String location;
        String state;
        long startDelayMillis;
        Throwable startError;
        RuntimeException stopError;
        int startCount;
        int stopCount;
        volatile Thread lastStartThread;

        FakeBundle(long bundleId, String symbolicName, String location, String state) {
            this.bundleId = bundleId;
            this.symbolicName = symbolicName;
            this.location = location;
            this.state = state;
        }

        @Override
        public long getBundleId() {
            return bundleId;
        }

        @Override
        public String getSymbolicName() {
            return symbolicName;
        }

        @Override
        public String getVersion() {
            return version;
        }

        @Override
        public String getLocation() {
            return location;
        }

        @Override
        public Map<String, String> getHeaders() {
            Map<String, String> headers = new LinkedHashMap<>();
            headers.put("Bundle-SymbolicName", symbolicName);
            headers.put("Bundle-Version", version);
            return headers;
        }

        @Override
        public String getState() {
            return state;
        }

        @Override
        public boolean isActive() {
            return "ACTIVE".equals(state);
        }

        @Override
        public void start() {
            lastStartThread = Thread.currentThread();
            startCount++;
            if (startDelayMillis > 0) {
                try {
                    Thread.sleep(startDelayMillis);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("start interrupted", ex);
                }
            }
            if (startError instanceof RuntimeException runtime) {
                throw runtime;
            }
            if (startError instanceof Error error) {
                throw error;
            }
            if (startError != null) {
                throw new IllegalStateException(startError);
            }
            state = "ACTIVE";
        }

        @Override
        public void stop() {
            stopCount++;
            if (stopError != null) {
                throw stopError;
            }
            state = "RESOLVED";
        }

        @Override
        public void uninstall() {
            state = "UNINSTALLED";
        }

        @Override
        public void update(String url) {
            throw new UnsupportedOperationException("单测未覆盖");
        }

        @Override
        public <T> void registerService(Class<T> type, T service) {
            throw new UnsupportedOperationException("单测未覆盖");
        }

        @Override
        public <T> void registerService(Class<T> type, T service, Map<String, Object> properties) {
            throw new UnsupportedOperationException("单测未覆盖");
        }

        @Override
        public <T> boolean unregisterService(Class<T> type, T service) {
            return false;
        }

        @Override
        public <T> List<T> getServices(Class<T> type) {
            return List.of();
        }

        @Override
        public List<String> getRegisteredServiceTypes() {
            return List.of();
        }
    }

    /**
     * 记录型日志发布器：捕获全部事件供断言，不影响业务结果。
     */
    static class RecordingPublisher implements OsgiLogPublisher {

        final List<OsgiLogEvent> events = new ArrayList<>();

        @Override
        public void publish(OsgiLogEvent event) {
            if (event != null) {
                events.add(event);
            }
        }

        boolean hasStatus(String action, String status) {
            for (OsgiLogEvent event : events) {
                if (action.equals(event.action()) && status.equals(event.status())) {
                    return true;
                }
            }
            return false;
        }
    }

    /**
     * 手写上传文件替身：仅提供控制器读取大小与流所需的字节数据。
     */
    static class StubMultipartFile implements MultipartFile {

        private final String filename;
        private final byte[] content;

        StubMultipartFile(String filename, byte[] content) {
            this.filename = filename;
            this.content = content;
        }

        public String getName() {
            return "file";
        }

        public String getOriginalFilename() {
            return filename;
        }

        public String getContentType() {
            return "application/java-archive";
        }

        public boolean isEmpty() {
            return content.length == 0;
        }

        public long getSize() {
            return content.length;
        }

        public byte[] getBytes() {
            return content;
        }

        public InputStream getInputStream() {
            return new ByteArrayInputStream(content);
        }

        public void transferTo(File dest) throws IOException {
            Files.write(dest.toPath(), content);
        }

        public void transferTo(Path dest) throws IOException {
            Files.write(dest, content);
        }
    }

    // ------------------------------------------------------------------
    // 测试辅助
    // ------------------------------------------------------------------

}

package com.chua.job.powerjob.acceptance;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.chua.starter.job.powerjob.support.PowerJobEngineAdapter;
import com.chua.starter.job.powerjob.support.PowerJobProperties;
import com.chua.starter.job.support.dispatch.JobQuery;
import com.chua.starter.job.support.dispatch.JobRuntime;
import com.chua.starter.job.support.dispatch.JobSpec;
import com.chua.starter.job.support.engine.JobEngineCapabilities;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import tech.powerjob.client.ClientConfig;
import tech.powerjob.client.PowerJobClient;
import tech.powerjob.client.common.Protocol;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * PowerJob 引擎适配器验收（模拟层）：真实 JDK HttpServer 扮演 PowerJob OpenAPI，
 * 真实 HTTP 往返（真实 PowerJobClient、真实反序列化路径），不 mock 客户端类。
 *
 * <p>跑法（无需任何 PowerJob Server 实例）：</p>
 * <pre>
 * cd spring-support-job-powerjob-starter/src/acceptance
 * mvn -o -q test -Dtest=PowerJobAdapterMockServerTest -DfailIfNoTests=false -DskipTests=false
 * </pre>
 *
 * <p>断言重点：请求体里的映射字段、按名幂等 upsert（二次保存带同一 jobId）、
 * 回包解析成 JobRuntime、NONE 强制停用、SKIP 并发上限、分页与失败语义。</p>
 *
 * <p>请求/回包按 PowerJob 真实序列化口径区分：请求体里枚举是名字（CRON），
 * Server 回包里是编码值（2）——模拟层因此不会掩盖 fastjson 兼容层的反序列化问题。</p>
 */
public final class PowerJobAdapterMockServerTest {

    private static final List<String> results = new ArrayList<>();
    private static int pass;
    private static int fail;

    private static final Map<String, JSONObject> jobs = new ConcurrentHashMap<>();
    private static final AtomicLong seq = new AtomicLong(1000);
    private static final AtomicLong lastAssignedId = new AtomicLong();
    private static final List<String> calls = Collections.synchronizedList(new ArrayList<>());

    public static void main(String[] args) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/openApi/assert", ex -> respond(ex, ok(null)));
        server.createContext("/openApi/authApp", ex -> {
            JSONObject data = new JSONObject();
            data.put("appId", 777L);
            data.put("token", "probe-token");
            data.put("extra", new JSONObject());
            respond(ex, ok(data));
        });
        server.createContext("/openApi/queryJob", ex -> {
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            JSONObject q = JSON.parseObject(body == null || body.isBlank() ? "{}" : body);
            List<JSONObject> matched = new ArrayList<>();
            for (JSONObject job : jobs.values()) {
                String nameEq = q.getString("jobNameEq");
                String nameLike = q.getString("jobNameLike");
                String tagEq = q.getString("tagEq");
                if (nameEq != null && !nameEq.equals(job.getString("jobName"))) {
                    continue;
                }
                if (nameLike != null && !job.getString("jobName").contains(nameLike)) {
                    continue;
                }
                if (tagEq != null && !tagEq.equals(job.getString("tag"))) {
                    continue;
                }
                matched.add(job);
            }
            respond(ex, ok(matched));
        });
        server.createContext("/openApi/saveJob", ex -> {
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            calls.add("saveJob:" + body);
            JSONObject req = JSON.parseObject(body);
            long id = req.getLongValue("id") > 0 ? req.getLongValue("id") : seq.incrementAndGet();
            lastAssignedId.set(id);
            jobs.put(req.getString("jobName"), toServerShape(req, id));
            respond(ex, ok(id));
        });
        server.createContext("/openApi/fetchJob", ex -> {
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            long id = formValue(body, "jobId");
            JSONObject found = null;
            for (JSONObject job : jobs.values()) {
                if (job.getLongValue("id") == id) {
                    found = job;
                }
            }
            if (found == null) {
                JSONObject r = new JSONObject();
                r.put("success", false);
                r.put("message", "job not found");
                respond(ex, r);
            } else {
                respond(ex, ok(toServerShape(found, found.getLongValue("id"))));
            }
        });
        server.createContext("/openApi/runJob", ex ->
                respond(ex, ok(90001L)));
        server.createContext("/openApi/enableJob", ex ->
                respond(ex, ok(null)));
        server.createContext("/openApi/disableJob", ex ->
                respond(ex, ok(null)));
        server.createContext("/openApi/deleteJob", ex -> {
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            long id = formValue(body, "jobId");
            jobs.values().removeIf(job -> job.getLongValue("id") == id);
            respond(ex, ok(null));
        });
        server.start();

        String base = "127.0.0.1:" + server.getAddress().getPort();
        PowerJobProperties properties = new PowerJobProperties();
        check("addressList 默认 127.0.0.1:7700", "127.0.0.1:7700",
                properties.normalizedAddresses().get(0));
        check("password 默认 123456", "123456", properties.resolvePassword());
        SimpleEnvironment env = new SimpleEnvironment();
        env.props.put("spring.application.name", "acc-app");
        check("appName 默认取 spring.application.name", "acc-app", properties.resolveAppName(env));
        check("显式 appName 优先于 spring.application.name", "explicit-app", runWithExplicitAppName(env, properties));
        check("无 spring.application.name 时回落内置应用", "powerjob-agent-test",
                properties.resolveAppName(new SimpleEnvironment()));
        properties.setAddressList(List.of("https://" + base + "/"));
        check("https 地址自动选 HTTPS 协议", "HTTPS", properties.resolveProtocol().name());
        check("带 scheme 的地址被归一化为 host:port", base, properties.normalizedAddresses().get(0));
        properties.setAddressList(List.of("http://" + base + "/"));
        properties.setAppName("probe-app");
        properties.setPassword("probe-pass");
        properties.setMaxInstanceNum(5);
        check("归一化后配置视为齐全", true, properties.normalizedAddresses().contains(base));
        ClientConfig config = new ClientConfig()
                .setAddressList(properties.normalizedAddresses())
                .setAppName("probe-app")
                .setPassword("probe-pass")
                .setProtocol(Protocol.HTTP)
                .setConnectionTimeout(3000)
                .setReadTimeout(10000)
                .setWriteTimeout(10000);
        PowerJobClient client = new PowerJobClient(config);
        PowerJobEngineAdapter engine = new PowerJobEngineAdapter(client, properties);

        try {
            check("引擎名", PowerJobEngineAdapter.NAME, engine.name());
            JobEngineCapabilities caps = engine.capabilities();
            check("能力只含 STANDALONE", true, caps.supports("STANDALONE") && !caps.supports("BROADCAST"));

            JobSpec spec = new JobSpec();
            spec.setJobKey("probe-cron");
            spec.setJobName("探针任务");
            spec.setDesc("探针描述");
            spec.setGroup("g1");
            spec.setScheduleType(JobSpec.TYPE_CRON);
            spec.setScheduleTime("0 0/5 * * * ?");
            spec.setEnabled(Boolean.TRUE);
            spec.setExecuteParam("{\"a\":1}");
            spec.setFailRetry(2);
            spec.setExecuteTimeout(30);
            spec.setConcurrentPolicy(JobSpec.CONCURRENT_ALLOW);
            check("declare 返回 true", true, engine.declare(spec));

            JSONObject saved = lastCall("saveJob:");
            check("映射 jobName=jobKey", "probe-cron", saved.getString("jobName"));
            check("映射 tag=group", "g1", saved.getString("tag"));
            check("CRON→timeExpressionType=CRON", "CRON", saved.getString("timeExpressionType"));
            check("executeType 恒 STANDALONE", "STANDALONE", saved.getString("executeType"));
            check("processorType 恒 EXTERNAL", "EXTERNAL", saved.getString("processorType"));
            check("processorInfo=jobKey", "probe-cron", saved.getString("processorInfo"));
            check("ALLOW→maxInstanceNum=配置值", 5, saved.getIntValue("maxInstanceNum"));
            check("超时秒→毫秒", 30000L, saved.getLongValue("instanceTimeLimit"));
            check("failRetry→instanceRetryNum", 2, saved.getIntValue("instanceRetryNum"));
            check("启用时 enable=true", true, saved.getBooleanValue("enable"));
            long firstId = lastAssignedId.get();

            check("二次 declare 成功", true, engine.declare(spec));
            JSONObject saved2 = lastCall("saveJob:");
            check("按名 upsert 复用 jobId", firstId, saved2.getLongValue("id"));
            check("PowerJob 侧只有一条", 1, jobs.size());

            JobRuntime runtime = engine.runtime("probe-cron");
            check("runtime 非空", true, runtime != null);
            check("runtime 调度类型回解为 CRON", JobSpec.TYPE_CRON, runtime.getScheduleType());
            check("runtime 分组", "g1", runtime.getGroup());
            check("runtime 并发策略回解 ALLOW", JobSpec.CONCURRENT_ALLOW, runtime.getConcurrentPolicy());
            check("runtime 超时回解为秒", 30, runtime.getExecuteTimeout());
            check("runtime 启用态", true, runtime.isEnabled());

            JobSpec skipSpec = new JobSpec();
            skipSpec.setJobKey("probe-skip");
            skipSpec.setGroup("g1");
            skipSpec.setScheduleType(JobSpec.TYPE_FIXED);
            skipSpec.setScheduleTime("60000");
            skipSpec.setEnabled(Boolean.TRUE);
            skipSpec.setConcurrentPolicy(JobSpec.CONCURRENT_SKIP);
            engine.declare(skipSpec);
            JSONObject skipSaved = lastCall("saveJob:");
            check("SKIP→maxInstanceNum=1", 1, skipSaved.getIntValue("maxInstanceNum"));
            check("FIXED→timeExpressionType=FIXED_RATE", "FIXED_RATE", skipSaved.getString("timeExpressionType"));

            JobSpec noneSpec = new JobSpec();
            noneSpec.setJobKey("probe-none");
            noneSpec.setGroup("g2");
            noneSpec.setScheduleType(JobSpec.TYPE_NONE);
            noneSpec.setEnabled(Boolean.TRUE);
            engine.declare(noneSpec);
            JSONObject noneSaved = lastCall("saveJob:");
            check("NONE→timeExpressionType=API", "API", noneSaved.getString("timeExpressionType"));
            check("NONE 强制 enable=false", false, noneSaved.getBooleanValue("enable"));

            List<JobRuntime> g1 = engine.list("g1");
            check("按分组 list 命中 2 条", 2, g1.size());
            List<JobRuntime> all = engine.list(null);
            check("全量 list 命中 3 条", 3, all.size());

            JobQuery query = new JobQuery();
            query.setPageNum(2);
            query.setPageSize(2);
            var page = engine.page(query);
            check("分页总数 3", 3L, page.getTotal());
            check("第 2 页 1 条", 1, page.getData().size());
            check("第 2 页页码", 2, page.getPageNo());

            // 任务类型：NONE 且停用才算派发任务（DISPATCH），其余算默认调度任务（SCHEDULED）
            JobQuery scheduled = new JobQuery();
            scheduled.setTaskType("SCHEDULED");
            check("默认任务类型 SCHEDULED 命中 2 条（NONE+停用不算）", 2L, engine.page(scheduled).getTotal());
            JobQuery dispatch = new JobQuery();
            dispatch.setTaskType("DISPATCH");
            check("派发任务类型 DISPATCH 命中 1 条", 1L, engine.page(dispatch).getTotal());

            check("trigger 返回 true", true, engine.trigger("probe-skip"));
            check("changeStatus(false) 返回 true", true, engine.changeStatus("probe-skip", false));
            check("remove 返回 true", true, engine.remove("probe-none"));
            check("删除后 PowerJob 侧剩 2 条", 2, jobs.size());
            check("runtime 不存在返回 null", true, engine.runtime("probe-none") == null);

            boolean threw = false;
            try {
                engine.trigger("no-such-job");
            } catch (IllegalStateException expected) {
                threw = true;
            }
            check("未登记任务触发抛异常", true, threw);
        } finally {
            client.close();
            server.stop(0);
        }

        StringBuilder sb = new StringBuilder();
        for (String line : results) {
            sb.append(line).append('\n');
        }
        sb.append("PASS=").append(pass).append(" FAIL=").append(fail).append('\n');
        System.out.println(sb);
        if (fail > 0) {
            System.exit(1);
        }
    }

    private static String runWithExplicitAppName(SimpleEnvironment env,
                                                 PowerJobProperties properties) {
        properties.setAppName("explicit-app");
        String resolved = properties.resolveAppName(env);
        properties.setAppName(null);
        return resolved;
    }

    /** 最小 Environment 实现，避免夹具多引 spring-test。 */
    private static final class SimpleEnvironment implements org.springframework.core.env.Environment {
        private final java.util.Map<String, String> props = new java.util.HashMap<>();

        @Override public String getProperty(String key) { return props.get(key); }
        @Override public String getProperty(String key, String defaultValue) { return props.getOrDefault(key, defaultValue); }
        @Override public <T> T getProperty(String key, Class<T> targetType) {
            String value = props.get(key);
            return value == null ? null : targetType.cast(value);
        }
        @Override public <T> T getProperty(String key, Class<T> targetType, T defaultValue) {
            String value = props.get(key);
            return value == null ? defaultValue : targetType.cast(value);
        }
        @Override public String getRequiredProperty(String key) { return props.get(key); }
        @Override public <T> T getRequiredProperty(String key, Class<T> targetType) { return getProperty(key, targetType); }
        @Override public boolean containsProperty(String key) { return props.containsKey(key); }
        @Override public String resolvePlaceholders(String text) { return text; }
        @Override public String resolveRequiredPlaceholders(String text) { return text; }
        @Override public String[] getActiveProfiles() { return new String[0]; }
        @Override public String[] getDefaultProfiles() { return new String[0]; }
        @Override public boolean acceptsProfiles(String... profiles) { return false; }
        @Override public boolean acceptsProfiles(org.springframework.core.env.Profiles profiles) { return false; }
    }

    private static JSONObject ok(Object data) {
        JSONObject r = new JSONObject();
        r.put("success", true);
        r.put("data", data);
        return r;
    }

    private static JSONObject toServerShape(JSONObject src, long id) {
        JSONObject dto = (JSONObject) src.clone();
        dto.put("id", id);
        dto.put("timeExpressionType", codeOfTimeType(src.getString("timeExpressionType")));
        dto.put("executeType", 1);
        dto.put("processorType", 1);
        dto.put("dispatchStrategy", 1);
        dto.put("status", src.getBooleanValue("enable") ? 1 : 2);
        dto.put("gmtModified", new java.util.Date());
        dto.put("nextTriggerTime", System.currentTimeMillis() + 60000L);
        return dto;
    }

    private static int codeOfTimeType(String name) {
        if (name == null || name.isBlank()) {
            return 4;
        }
        try {
            return Integer.parseInt(name.trim());
        } catch (NumberFormatException ignored) {
            return tech.powerjob.common.enums.TimeExpressionType.valueOf(name.trim()).getV();
        }
    }

    private static long formValue(String body, String key) {
        for (String pair : body.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0 && key.equals(pair.substring(0, eq))) {
                return Long.parseLong(pair.substring(eq + 1));
            }
        }
        throw new IllegalStateException("form 里没有 " + key + ": " + body);
    }

    private static JSONObject lastCall(String prefix) {
        synchronized (calls) {
            for (int i = calls.size() - 1; i >= 0; i--) {
                String call = calls.get(i);
                if (call.startsWith(prefix)) {
                    return JSON.parseObject(call.substring(prefix.length()));
                }
            }
        }
        throw new IllegalStateException("未捕获到调用: " + prefix);
    }

    private static void respond(HttpExchange ex, JSONObject payload) throws java.io.IOException {
        byte[] bytes = payload.toJSONString().getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json");
        ex.sendResponseHeaders(200, bytes.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(bytes);
        }
    }

    private static void check(String name, Object expected, Object actual) {
        boolean ok = expected == null ? actual == null : expected.equals(actual);
        if (ok) {
            pass++;
            results.add("PASS  " + name);
        } else {
            fail++;
            results.add("FAIL  " + name + " 期望=" + expected + " 实际=" + actual);
        }
    }
}

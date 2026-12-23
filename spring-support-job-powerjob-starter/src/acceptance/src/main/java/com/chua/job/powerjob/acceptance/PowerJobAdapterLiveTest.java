package com.chua.job.powerjob.acceptance;

import com.chua.starter.job.powerjob.support.PowerJobEngineAdapter;
import com.chua.starter.job.powerjob.support.PowerJobProperties;
import com.chua.starter.job.support.dispatch.JobRuntime;
import com.chua.starter.job.support.dispatch.JobSpec;
import tech.powerjob.client.ClientConfig;
import tech.powerjob.client.PowerJobClient;
import tech.powerjob.client.common.Protocol;

import java.util.ArrayList;
import java.util.List;

/**
 * PowerJob 引擎适配器验收（真实 Server 层）：连真实 PowerJob Server 的 OpenAPI 跑全链路。
 *
 * <p><b>没有 Server 时不要跑本类</b>：连接失败会让全部断言变红，结论无效。
 * 无 Server 环境请跑 {@link PowerJobAdapterMockServerTest}（模拟层，39 项断言）。</p>
 *
 * <h3>前置（真实 Server 侧）</h3>
 * <ol>
 *   <li>PowerJob Server 已部署并可访问（Console 7700 / OpenAPI 同端口）；</li>
 *   <li>Console 里已建好应用 {@code acc-pj-app} 并设置密码；Worker 至少注册一个
 *       {@code EXTERNAL} 处理器（本适配器按 {@code processorInfo=jobKey} 派发，
 *       处理器名必须与 jobKey 完全一致，否则任务登记成功但执行报处理器不存在）；</li>
 *   <li>OpenAPI 若开启了鉴权（生产建议开启），本探针的 app-name/password 即为鉴权材料。</li>
 * </ol>
 *
 * <h3>跑法</h3>
 * <pre>
 * cd spring-support-job-powerjob-starter/src/acceptance
 * mvn -o -q compile
 * mvn -o -q exec:java \
 *   -Dexec.mainClass=com.chua.job.powerjob.acceptance.PowerJobAdapterLiveTest \
 *   -Dexec.cleanupDaemonThreads=false \
 *   -Dpj.address=&lt;host:port&gt; -Dpj.app=acc-pj-app -Dpj.password=&lt;应用密码&gt;
 * </pre>
 *
 * <p>所有任务行以 {@code acc-pj-} 前缀命名，收尾统一按前缀清理，不会碰库里已有任务。</p>
 */
public final class PowerJobAdapterLiveTest {

    private static final List<String> results = new ArrayList<>();

    public static void main(String[] args) {
        String address = System.getProperty("pj.address");
        String appName = System.getProperty("pj.app", "acc-pj-app");
        String password = System.getProperty("pj.password", "");
        if (address == null || address.isBlank()) {
            System.out.println("SKIP  未提供 -Dpj.address（无 Server 环境请跑 PowerJobAdapterMockServerTest）");
            System.out.println("PASS=0 FAIL=0 SKIP=1");
            return;
        }

        PowerJobProperties properties = new PowerJobProperties();
        properties.setAddressList(List.of(address.trim()));
        properties.setAppName(appName);
        properties.setPassword(password);
        properties.setMaxInstanceNum(5);
        if (!properties.normalizedAddresses().contains(address.trim())) {
            System.out.println("FAIL  连接地址归一化失败");
            System.exit(1);
        }
        ClientConfig config = new ClientConfig()
                .setAddressList(properties.normalizedAddresses())
                .setAppName(properties.getAppName())
                .setPassword(properties.getPassword())
                .setProtocol(Protocol.HTTP)
                .setConnectionTimeout(5000)
                .setReadTimeout(15000)
                .setWriteTimeout(15000);
        PowerJobClient client = new PowerJobClient(config);
        PowerJobEngineAdapter engine = new PowerJobEngineAdapter(client, properties);

        String jobKey = "acc-pj-" + System.currentTimeMillis();
        try {
            // 1) declare：登记 CRON 任务
            JobSpec spec = new JobSpec();
            spec.setJobKey(jobKey);
            spec.setJobName("适配器验收任务");
            spec.setDesc("PowerJob 适配器端到端验收（自动清理）");
            spec.setGroup("acc-pj");
            spec.setScheduleType(JobSpec.TYPE_CRON);
            spec.setScheduleTime("0 0/5 * * * ?");
            spec.setEnabled(Boolean.TRUE);
            spec.setConcurrentPolicy(JobSpec.CONCURRENT_ALLOW);
            check("declare 登记成功", true, engine.declare(spec));

            // 2) runtime：回读映射字段
            JobRuntime runtime = engine.runtime(jobKey);
            check("runtime 回读非空", true, runtime != null);
            if (runtime != null) {
                check("runtime 调度类型回解为 CRON", JobSpec.TYPE_CRON, runtime.getScheduleType());
                check("runtime 分组", "acc-pj", runtime.getGroup());
                check("runtime 启用态", true, runtime.isEnabled());
            }

            // 3) changeStatus / trigger：真实启停与手动触发
            check("停用成功", true, engine.changeStatus(jobKey, false));
            JobRuntime stopped = engine.runtime(jobKey);
            check("停用后 runtime.enabled=false", true, stopped != null && !stopped.isEnabled());
            check("手动触发受理", true, engine.trigger(jobKey));

            // 4) 幂等 upsert：同名再 declare 不新增行
            check("二次 declare 成功", true, engine.declare(spec));
            List<JobRuntime> group = engine.list("acc-pj");
            long sameKey = group.stream().filter(r -> jobKey.equals(r.getJobKey())).count();
            check("按名 upsert 后同名仍只有一条", 1L, sameKey);

            // 5) 收尾清理：删掉本次造的任务行
            check("删除成功", true, engine.remove(jobKey));
            check("删除后 runtime 为 null", true, engine.runtime(jobKey) == null);
        } finally {
            try {
                engine.remove(jobKey);
            } catch (RuntimeException ignored) {
                // 收尾兜底：已删过则忽略
            }
            try {
                client.close();
            } catch (java.io.IOException ignored) {
                // 关闭失败不影响验收结论
            }
        }

        long fail = results.stream().filter(l -> l.startsWith("FAIL")).count();
        StringBuilder sb = new StringBuilder();
        for (String line : results) {
            sb.append(line).append('\n');
        }
        sb.append("PASS=").append(results.size() - fail).append(" FAIL=").append(fail).append('\n');
        System.out.println(sb);
        if (fail > 0) {
            System.exit(1);
        }
    }

    private static void check(String name, Object expected, Object actual) {
        if (expected.equals(actual)) {
            results.add("PASS  " + name);
        } else {
            results.add("FAIL  " + name + " 期望=" + expected + " 实际=" + actual);
        }
    }
}

# PowerJob 适配器验收指南

本目录是独立的验收夹具（`src/acceptance`），刻意**不登记进父 POM 的 `<modules>`**，不参与正式 reactor 构建；它继承父 POM 以复用单源版本管理，被测适配器版本在依赖处直写（测试夹具例外）。

## 前置

先在父仓安装基座与本模块：

```bash
cd spring-support-parent-starter
mvn -o -pl spring-support-job-starter,spring-support-job-powerjob-starter clean install -DskipTests
```

## 情形 A：没有 PowerJob Server 实例（当前环境）

跑模拟层 `PowerJobAdapterMockServerTest`：真实 JDK `HttpServer` 扮演 PowerJob OpenAPI，真实 `PowerJobClient` 发 HTTP、真实 fastjson2 兼容层反序列化，不 mock 客户端类。请求体里枚举是名字（`CRON`），回包里是编码值（`2`），按真实 Server 的序列化口径区分，因此不会掩盖反序列化问题。

```bash
cd spring-support-job-powerjob-starter/src/acceptance
mvn -o -q compile
mvn -o -q dependency:build-classpath -Dmdep.outputFile=cp.txt
java -cp "target/classes;$(cat cp.txt)" com.chua.job.powerjob.acceptance.PowerJobAdapterMockServerTest
```

实测：**PASS=47 FAIL=0**（覆盖连接参数默认值与 `spring.application.name` 解析、协议自动选择、10 方法映射、幂等 upsert、NONE 强制停用、SKIP 并发上限、`SCHEDULED/DISPATCH` 任务类型过滤、分页、未登记任务抛异常、地址归一化）。

验证结果：模拟层测的是「适配器与 PowerJob 客户端协议是否正确」，**不能替代真实 Server 的鉴权、应用注册（authApp）、Worker 执行闭环**——这三项仍需情形 B。

无 Server 时也可跑 `PowerJobAdapterLiveTest` 观察 SKIP 分支（未提供 `-Dpj.address` 时输出 `PASS=0 FAIL=0 SKIP=1`，不会连接任何地址）：

```bash
java -cp "target/classes;$(cat cp.txt)" com.chua.job.powerjob.acceptance.PowerJobAdapterLiveTest
```

## 情形 B：有真实 PowerJob Server 实例

前置（Server 侧）：

1. PowerJob Server 已部署并能访问 OpenAPI（Console 7700 / OpenAPI 同端口）；
2. Console 里已建好应用 `acc-pj-app` 并设置密码；
3. 至少有一个 Worker 注册了 `EXTERNAL` 处理器（适配器按 `processorInfo=jobKey` 派发，处理器名必须与 `jobKey` 一致，否则任务登记成功但执行报处理器不存在）；
4. OpenAPI 若开启鉴权（生产建议开启），`pj.password` 即为该应用的鉴权材料。

跑真实层：

```bash
cd spring-support-job-powerjob-starter/src/acceptance
mvn -o -q compile
mvn -o -q exec:java \
  -Dexec.mainClass=com.chua.job.powerjob.acceptance.PowerJobAdapterLiveTest \
  -Dexec.cleanupDaemonThreads=false \
  -Dpj.address=<host:port> -Dpj.app=acc-pj-app -Dpj.password=<应用密码>
```

断言链路：declare 登记 CRON 任务 → runtime 回读调度类型/分组/启用态 → 停用与手动触发 → 二次 declare 幂等（同名仍只有一条）→ remove 并回读为 null。所有任务行以 `acc-pj-` 前缀命名，finally 按 jobKey 清理，不碰库里已有任务。

注意：`pj.address` 必须是 `host:port`（不带 `http://`）；`PowerJobProperties.normalizedAddresses()` 已做归一化，但 `PowerJobAdapterLiveTest` 直接构造 `ClientConfig`，需按规范写。

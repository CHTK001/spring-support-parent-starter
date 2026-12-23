# spring-support-job-powerjob-starter

PowerJob 调度引擎实现：把基座 `JobEngine` 契约翻译成 PowerJob OpenAPI 调用。宿主引入本 starter 并设 `plugin.job.engine=powerjob` 即选中；缺省 `local` 时本模块不装配任何 Bean，任务定义事实源仍是基座 `sys_job` 台账。

## 接入

```yaml
plugin:
  job:
    engine: powerjob
    powerjob:
      address-list:
        - 127.0.0.1:7700             # 默认即此项；写 http://127.0.0.1:7700 也会被自动剥掉 scheme
      app-name: chua-job           # 默认取 spring.application.name，再回落 powerjob-agent-test
      password: ******             # 默认 123456（PowerJob 内置应用默认密码），生产必须覆盖
      max-instance-num: 10         # concurrentPolicy=ALLOW 时的并发实例上限
      connection-timeout-ms: 3000
      read-timeout-ms: 10000
      write-timeout-ms: 10000
```

前置：

1. PowerJob Server 独立部署（Console 7700 / OpenAPI，依赖其自有 MySQL），本模块只做客户端，不引 worker；
2. `appName` 默认取 `spring.application.name`（**不是 `server.name`**，后者非 Spring 标准属性），无 `spring.application.name` 时回落 PowerJob 内置应用 `powerjob-agent-test` / 密码 `123456`；生产环境必须建自己的应用并覆盖密码；
3. Worker 侧需实现同名 Processor（`processorType=EXTERNAL`，`processorInfo=<jobKey>`），否则任务登记成功但执行报处理器不存在；
4. 地址必须是 `host:port`——客户端自己拼 `protocol://host:port/openApi/...`，带 `http://` 会拼成双层 scheme 直接 `UnknownHostException`（属性类已做归一化，仍建议按规范写）。

## 映射口径

| 基座 | PowerJob |
| --- | --- |
| `jobKey` | `jobName`（按名幂等 upsert） |
| `group` | `tag` |
| `CRON` / `FIXED` / `DELAY` / `NONE` | `CRON` / `FIXED_RATE` / `FIXED_DELAY` / `API + enable=false` |
| `executeType` | 恒 `STANDALONE` |
| `processorType` / `processorInfo` | 恒 `EXTERNAL` / `jobKey` |
| `concurrentPolicy` | `SKIP→maxInstanceNum=1`，`ALLOW→配置值` |
| `executeTimeout`（秒） | `instanceTimeLimit`（毫秒） |
| `failRetry` | `instanceRetryNum` |

## 依赖说明

- `powerjob-client 5.1.7`（纯 HTTP OpenAPI，无 worker 侧依赖）；
- 排除其自带的 `com.alibaba:fastjson:1.2.84`，显式引 `com.alibaba:fastjson:2.0.66`（fastjson2 官方兼容层，全 API 覆盖）；
- 不引 `powerjob-worker`（绑 Spring 5.3.31，与宿主 Boot 4.1.2 冲突）。

## 验收

`src/acceptance` 提供两层验收夹具（继承父 POM 复用版本管理，刻意不登记进 `<modules>`，不参与 reactor）：

- 无 Server 环境：`PowerJobAdapterMockServerTest` —— 真实 JDK HttpServer 扮演 PowerJob OpenAPI + 真实 `PowerJobClient` 发 HTTP + 真实反序列化，**47/47 PASS**；
- 有真实 Server：`PowerJobAdapterLiveTest -Dpj.address=<host:port> -Dpj.app=<app> -Dpj.password=<pwd>` —— 覆盖 declare/runtime/停用/触发/幂等/删除，任务行 `acc-pj-` 前缀自动清理；无 `-Dpj.address` 时输出 `PASS=0 FAIL=0 SKIP=1`。

完整命令与前置见 `src/acceptance/README.md`。真实 Server 的执行闭环（鉴权、Worker EXTERNAL 处理器派发）尚需在有 Server 的环境实测。

## 已知边界

- 执行模式只声明 `STANDALONE`；广播 / MAP / MAP_REDUCE 与工作流 DAG 待引擎侧执行上下文接入后再开；
- `JobInfoQuery` 无分页：`list` 全量拉回后本地切片；
- `runtime` 的 `lastFireMs` 取 `gmtModified`，仅作展示读数，权威执行历史仍在 `sys_job_log`。

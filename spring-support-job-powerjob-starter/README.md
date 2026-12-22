# spring-support-job-powerjob-starter

PowerJob 调度引擎实现：把基座 `JobEngine` 契约翻译成 PowerJob OpenAPI 调用。宿主引入本 starter 并设 `plugin.job.engine=powerjob` 即选中；缺省 `local` 时本模块不装配任何 Bean，任务定义事实源仍是基座 `sys_job` 台账。

## 接入

```yaml
plugin:
  job:
    engine: powerjob
    powerjob:
      address-list:
        - 127.0.0.1:7700             # host:port；写 http://127.0.0.1:7700 也会被自动剥掉 scheme
      app-name: chua-job           # Console 里已建好的应用名
      password: ******
      max-instance-num: 10         # concurrentPolicy=ALLOW 时的并发实例上限
      connection-timeout-ms: 3000
      read-timeout-ms: 10000
      write-timeout-ms: 10000
```

前置：

1. PowerJob Server 独立部署（Console 7700 / OpenAPI，依赖其自有 MySQL），本模块只做客户端，不引 worker；
2. `appName` / `password` 必须与 Console 中的应用一致（客户端首次调用换 `appId`）；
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

## 已知边界

- 执行模式只声明 `STANDALONE`；广播 / MAP / MAP_REDUCE 与工作流 DAG 待引擎侧执行上下文接入后再开；
- `JobInfoQuery` 无分页：`list` 全量拉回后本地切片；
- `runtime` 的 `lastFireMs` 取 `gmtModified`，仅作展示读数，权威执行历史仍在 `sys_job_log`。

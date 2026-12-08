# Spring 宿主与动态 SPI 生命周期验收

`verify-spring-bridge.ps1` 使用真实 `GenericApplicationContext`、Felix 与生产发布器，执行 15 项生命周期断言。探针不启动 Spring Boot、HTTP 或 SSH 监听，不访问业务数据库，不使用 mock。

先分别编译工作区最新 `utils-support-common-starter`、`utils-support-osgi-starter` 与本模块，再执行：

```powershell
pwsh -NoProfile -File ./src/acceptance/verify-spring-bridge.ps1
```

脚本以 `--release 21` 编译验收源码；工作区 utils 和本模块 `target/classes` 优先于 Maven 仓库旧 jar。运行需要可执行已编译模块字节码的 JDK，当前实际验证环境为 JDK25。全部生成文件写入工作区 `temp/engine-concurrency/spring-acceptance/`。

API 由宿主提供，v1/v2 分别独立打包，仅包含实现与扩展索引。安装不发布，启动后自动发布；停止和卸载摘除服务；重启替换实例，更新到 v2 后既有代理调用新版实现。异步 bundle 事件以最多 5 秒条件轮询等待落定。

成功标记为 `RESULT springBridgeTotal=15 fail=0`。这组结果只验证真实容器显式装配的发布链，不表示完整 Spring Boot 自动装配、任意插件资源释放或并发升级已完成验收。

## JieMaHao 短信页诊断

`harness/JieMaHaoDiagProbe.java` 与 `verify-jiemahao-diag.ps1` 是源码级诊断资产，不参与产品打包。探针打开真实 jiemahao 号码页，采集页面标题、Turnstile token、Turnstile 组件、登录表单、短信节点数，并输出四类判定：

| 判定 | 依据 |
|---|---|
| `HAS_SMS` | `.direct-chat-msg` 节点数 > 0 |
| `LOGIN_REQUIRED` | 同时存在 `input[name=user_login]` 与 `input[name=password]` |
| `BLOCKED_OR_NO_TOKEN` / `BLOCKED` | Turnstile widget、Cloudflare 挑战标题或 “Verify you are human” 等 |
| `NO_SMS` | 页面正常、无登录表单、无 Cloudflare 特征、短信节点 0 |

注意：仅存在 `input[name=cf-turnstile-response]` 不等于 Cloudflare 拦截；必须结合 `TURNSTILE_WIDGET`、标题与挑战文案判断。

### 前置条件

- JDK 25；`utils-support-common-starter`、`utils-support-datasearch-starter`、`utils-support-datasearch-sms-jiemahao-starter` 可编译。
- Playwright 1.63 的 `driver-*.jar` / `driver-bundle-*.jar` 在本地 Maven 仓库；脚本会解包 `driver/package` 与 `driver/win32_x64/node.exe` 到 `temp/jiemahao-diag/driver`。
- 本机 `%LOCALAPPDATA%\ms-playwright\chromium-*\chrome-win64\chrome.exe` 可用；否则传 `-ChromeExe`。
- 能访问 `jiemahao.com`。

### 运行

```powershell
pwsh -NoProfile -File ./src/acceptance/verify-jiemahao-diag.ps1 -MaxSamples 4
```

可选参数：

```text
-MaxSamples <n>       默认 4
-ChromeExe <path>     覆盖 Chromium 可执行文件
-DriverDir <path>     复用已解包的 Playwright driver 目录
-ListUrl <url>        默认 https://jiemahao.com/phone-numbers/
-StorageState <path>  Playwright storageState JSON，复用已登录会话
```

复用已登录态：

```powershell
pwsh -NoProfile -File ./src/acceptance/verify-jiemahao-diag.ps1 -MaxSamples 4 -StorageState D:\path\jiemahao-storage-state.json
```

未传 `-StorageState` 时探针使用全新浏览器上下文；传了但文件不存在会直接报错，不会静默降级。探针只读取 storageState 文件，不打印其内容。

脚本生成：

```text
temp/jiemahao-diag/diag.log      探针原始输出
temp/jiemahao-diag/driver/       Playwright driver 解包（可复用）
temp/jiemahao-diag/classes/      验收探针编译产物
```

### 输出与判定

每个号码一行：

```text
PHONE_n=<号码> URL=<短信页> TITLE=<标题> TITLE_HAS_CLOUDFLARE=<bool>
TOKEN_LEN=<n> TURNSTILE_INPUT=<bool> TURNSTILE_WIDGET=<bool>
CF_CHALLENGE=<bool> CF_MENTIONED=<bool> LOGIN_FORM=<bool>
INPUTS=<...> BUTTONS=<...> SUBMIT_CLICKED=<bool>
SMS_BEFORE=<n> SMS_NODES=<n> VERDICT=<...>
```

末尾输出：

```text
RESULT jiemahaoDiag total=<n> hasSms=<n> loginRequired=<n> blocked=<n> noSms=<n> errors=<n>
```

2026-12-04 实测 4 个样本全部为 `LOGIN_REQUIRED`：标题无 Cloudflare、无 Turnstile widget，但存在 `user_login/password` 登录表单，短信节点 0。该结果说明当时无法区分“号码无短信”与“已登录但无短信”，需要有效登录态后重跑。

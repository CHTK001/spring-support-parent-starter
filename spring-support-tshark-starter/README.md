# spring-support-tshark-starter

网络抓包完整业务：会话捕获、报文存储（SQLite）与检索端点（`/ms/monitor/tshark`）。装配 tshark 运行时探测/便携安装、抓包会话与报文检索，并提供捕获会话的实时与历史分析面。

```xml
<dependency>
    <groupId>com.chua</groupId>
    <artifactId>spring-support-tshark-starter</artifactId>
    <version>4.0.0.51</version>
</dependency>
```

## 1. 架构与装配

- **装配入口**：`AutoConfiguration.imports` 登记抓包服务配置（控制器 `TsharkCaptureController` + 运行时/保留配置组件）。类级无总开关、不写配置即随宿主装配；是否真能抓包取决于 `tshark` 本体是否探测到（或按 §2 自动补齐便携包）。
- **二进制探测链**（`bin` 留空时）：环境变量 `TSHARK_BIN` → 配置显式 `bin` → 自动安装目录 → 系统常见安装路径 → `PATH`，命中即用，免配。
- **便携包而非安装包**：自动补齐只下 tshark 本体（解压到用户目录即可用），不写注册表、不装 Npcap 内核驱动、不要求管理员；实时抓包需要驱动时只探测并在页面明示，不静默装驱动。下载/解压/自检在虚拟线程执行，进度经 SSE 推页面，总超时 `timeout-seconds`（缺省 600 秒）。
- **报文存储**：会话级 SQLite 报文库 + 原始 pcap + 抓包日志同目录管理；会话结束/过期清理是整组删除（会话 + 报文 + pcap + 日志 + SQLite 库一起删，不留碎片）。

```mermaid
flowchart LR
    probe["探测链<br/>TSHARK_BIN→bin→自动目录→PATH"] --> bin{"tshark 可用？"}
    bin -->|"否且 auto-install"| dl["下载便携包→解压→自检<br/>SSE 推进度"]
    dl --> cap["TsharkCaptureController<br/>/ms/monitor/tshark/**"]
    bin -->|"是"| cap
    cap --> sqlite["会话 SQLite 报文库 + pcap"]
    cap -.->|"过期/超限"| clean["retention 清理（整组删）"]
```

## 2. 配置

两组配置类均为 `@Component` + `@ConfigurationProperties`，无门控开关、不写即走缺省：

**运行时（`plugin.monitor.tshark.*`，`TsharkInstallProperties`）**

| 配置项 | 默认值 | 说明 |
|---|---|---|
| `bin` | `""` | 显式 tshark 路径；空走探测链 |
| `auto-install` | `true` | 探测不到时是否自动下载便携包；关后只探测提示、不下载 |
| `install-dir` | `""` → `~/spring-support/tshark` | 便携版解压目录（普通用户可写目录，不用 `/opt`） |
| `package-url` / `package-url-windows` / `package-url-linux` | `""` | 便携包下载地址（zip）；平台专用未配回退本项；空且未配本地包时自检标“缺少安装包”并给出处理办法 |
| `package-path` / `package-path-windows` / `package-path-linux` | `""` | 本地便携包路径（离线部署），优先于 `package-url` |
| `timeout-seconds` | `600` | 下载 + 解压 + 自检总超时（秒） |
| `tls-keylog-file` | `""` | TLS keylog 文件（NSS keylog 格式） |
| `json-restore` | `true` | 解析 pcap 时回填 `rawData` / `restoredText` |

**保留清理（`plugin.monitor.tshark.retention.*`，`TsharkRetentionProperties`）**

| 配置项 | 默认值 | 说明 |
|---|---|---|
| `days` | `7` | 抓包文件保留天数上限 |
| `size-mb` | `512` | 抓包目录空间上限（MB） |
| `enabled` | `true` | 是否启用自动清理；关闭时只统计空间、不删文件（过期与超限任一满足即删） |

```yaml
plugin:
  monitor:
    tshark:
      auto-install: true            # 可省（缺省即 true）
      # bin: /opt/wireshark/tshark  # 已装系统 tshark 时可省，留空走探测链
      retention:
        days: 7                     # 可省
        size-mb: 512                # 可省
        enabled: true               # 可省
```

## 3. HTTP 端点

类级路径 `/ms/monitor/tshark`（`TsharkCaptureController`）：

| 分组 | 端点 |
|---|---|
| 运行时 | `GET /check` 自检、`GET /status` 状态、`POST /install` 触发补齐、`GET /install/stream` 安装进度 SSE、`GET /restore/capabilities` 恢复能力 |
| 接口与捕获 | `GET /interfaces` 网卡列表、`POST /capture` 起抓、`POST /capture/{id}/stop` 停抓、`GET /stream` 实时报文流 |
| 会话与报文 | `GET /sessions` 会话列表、`DELETE /sessions/{id}` 删会话、`GET /sessions/retention/cleanup` 保留清理、`GET /sessions/{id}/packets[/{packetId}]` 报文列表/详情、`GET /sessions/{id}/packets/stream` 报文 SSE、`GET /sessions/{sessionId}/packets/{packetId}/handshake` 握手、`/http-transaction` HTTP 事务、`GET /sessions/{id}/pcap` 原始包下载 |
| 导入与 TLS | `POST /pcap/import` 导入 pcap、`GET /tls/keylog`、`POST /sessions/{id}/tls-keylog` 绑定 keylog |
| 统计 | `GET /sessions/{id}/stats/protocol` 协议统计、`GET /sessions/{id}/stats/top` Top、`GET /sessions/{id}/stats/timeline` 时序、`GET /sessions/{id}/stats/anomalies` 异常 |

## 4. 能力矩阵

| 功能 | 状态 | 依据 |
|---|---|---|
| 配置开关 | 支持 | 无总开关、随宿主装配；清理子开关 `plugin.monitor.tshark.retention.enabled`（缺省 true，关后只统计不删），详见下开关表 |
| HTTP 端点 | 支持 | `/ms/monitor/tshark` 全集（运行时/捕获/会话报文/统计四组，见 §3） |
| tshark 自动补齐 | 支持 | 探测链 + 便携包下载/解压/自检 + SSE 进度（`TsharkInstallProperties`）；驱动只探测不静默安装 |
| SPI 提供与消费 | 未实测 | 代码扫描未发现 SPI 索引与 `@Spi` 注解（见 §3） |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 配置开关

| 开关 | 装配条件 | 不配置时 |
|---|---|---|
| （无总开关） | 控制器与运行时组件经 imports 无条件登记（类级无 `@ConditionalOnProperty`） | 随宿主装配生效；抓包可用性另取决于 tshark 探测/补齐（见 §1） |
| `plugin.monitor.tshark.retention.enabled` | `@ConfigurationProperties` 字段（缺省 `true`），非装配门控、只门控自动清理动作 | 开启（到期/超限即整组删） |

## HTTP 端点

| 控制器 | 路径 |
|---|---|
| TsharkCaptureController | /ms/monitor/tshark |

## SPI

| SPI 接口 | 别名 | 实现类 | 状态 |
| --- | --- | --- | --- |
| 本模块无 SPI 提供与消费 | - | - | 未实测 |

模块级上下文见 [docs/MODULE.md](docs/MODULE.md)。

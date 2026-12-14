# spring-support-control-starter

WebRTC 远程控制模块：把 `utils-support-webrtc-starter` 的 WebSocket 信令、桌面采集与键鼠注入装配成 Spring Bean，并对外提供 `/control/**` 的会话 / 屏幕 / 配置辅助 REST 接口；媒体流与键鼠控制只走 WebSocket 信令 + WebRTC DataChannel，REST 只做辅助管理且要求管理员。在 spring-support 体系中，它是「桌面远控」能力的 Spring Boot 装配入口：向下装配 `utils-support-webrtc-starter`，向上被 `spring-api-support-monitor-starter` 聚合（自动配置自带 `@Import(ControlController)`，供前端 `@pages/control` 使用）。默认关闭，必须显式配置 `enabled=true` 且提供信令令牌后才装配。

- 模块坐标：`com.chua:spring-support-control-starter:4.0.0.51`（父 POM `spring-support-parent-starter`，基线 Spring Boot `4.1.2` / Java 25）
- 自动装配登记：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` → `ControlAutoConfiguration`（Boot 3+/4 方式，无 `spring.factories`）

## 1. 架构图

```mermaid
flowchart LR
    subgraph HOST["宿主应用"]
        MON["spring-api-support-monitor-starter<br/>聚合本模块"]
        APP["普通 Spring Boot 宿主<br/>未显式启用时不装配"]
    end
    subgraph MOD["spring-support-control-starter（本模块）"]
        ACFG["装配层：ControlAutoConfiguration<br/>@Conditional(ControlEnabledCondition)"]
        PROP["配置层：ControlProperties<br/>@ConfigurationProperties(control.webrtc)"]
        REST["接口层：ControlController /control/**<br/>管理员鉴权 + SessionView / ScreenView"]
    end
    subgraph WEBRTC["utils-support-webrtc-starter（SPI 能力层）"]
        SRV["WebRtcServer（@Spi(webrtc)）<br/>信令 + 会话"]
        CAP["ScreenCaptureService 桌面采集"]
        KBD["ControlService 键鼠注入"]
    end
    subgraph COMMON["utils-support-common-starter（底层）"]
        ABS["AbstractServer / ServerSetting / PortBindRetry"]
        RR["ReturnResult"]
    end
    B["浏览器（@pages/control）"]

    APP --> ACFG
    MON -->|"依赖"| ACFG
    ACFG --> PROP
    ACFG -->|"@Import"| REST
    ACFG -->|"@Bean webRtcServer"| SRV
    REST --> SRV
    REST --> RR
    SRV --> CAP
    SRV --> KBD
    SRV --> ABS
    B -->|"REST /control/**"| REST
    B -->|"ws /webrtc + DataChannel"| SRV
```

依赖方向：宿主 → 本模块 → `utils-support-webrtc-starter` / `utils-support-common-starter`。本模块只做「Spring 装配 + REST 辅助接口」，采集与注入能力全部在下游 webrtc 模块。

## 2. 核心流程图

本模块的本质是 starter 装配，选自动装配流程：

```mermaid
flowchart TD
    A["Spring Boot 启动"] --> B["读 AutoConfiguration.imports<br/>注册 ControlAutoConfiguration"]
    B --> C{"enabled=true 且 token 非空？<br/>ControlEnabledCondition"}
    C -->|"否"| Z["整模块不装配"]
    C -->|"是"| D["@EnableConfigurationProperties<br/>绑定 ControlProperties"]
    D --> E{"容器已有 WebRtcService？<br/>@ConditionalOnMissingBean"}
    E -->|"已有"| F["让位，宿主自定义实例生效"]
    E -->|"没有"| G["new WebRtcServer(ServerSetting)<br/>host / port / protocol=WS，setAutoClose(true)"]
    G --> J["使用配置的 token"]
    J --> K["setSignalingToken(token)"]
    K --> L["setCaptureRate(frame-rate)<br/>失败仅 warn，不阻断"]
    L --> M{"auto-start=true？"}
    M -->|"是"| N["server.start() 绑定信令端口<br/>失败仅 error 日志，应用继续启动"]
    M -->|"否"| O["Bean 已创建但未 start()"]
    N --> P["自动配置 @Import 注册 ControlController<br/>接口要求 ADMIN/SUPER_ADMIN"]
    O --> P
    F --> P
```

运行期数据流（文字版）：管理员浏览器先 `GET /control/config` 取 `wsUrl` 与 `token` → 与 `ws://{host}:{port}/webrtc?token=...` 握手（`WebRtcSignalingHandler#isAuthorized` 校验，不匹配回 403）→ offer / answer / ice-candidate 经 `WebRtcServer#receiveSignaling` 协商 → 连接建立后 `ScreenCaptureService` 向浏览器推桌面 VideoTrack，键鼠事件只走 DataChannel 由 `ControlService#onControlEvent`（`java.awt.Robot`）注入；不存在 REST 键鼠直达通道。

## 3. 能力清单

| 能力域 | 关键类 | 入口 / 触发方式 |
|---|---|---|
| 自动装配 | `com.chua.starter.control.configuration.ControlAutoConfiguration` | `AutoConfiguration.imports` 登记，容器启动触发 |
| 配置绑定 | `com.chua.starter.control.properties.ControlProperties` | 配置前缀 `control.webrtc` |
| 信令服务装配 | `ControlAutoConfiguration#webRtcServer` → `com.chua.webrtc.server.WebRtcServer` | Bean `webRtcServer`（`destroyMethod="stop"`）；`ws://{host}:{port}/webrtc` |
| 会话管理 REST | `com.chua.starter.control.controller.ControlController#sessions` / `#createSession` / `#destroySession` | `GET /control/sessions`、`POST /control/session/create?sessionId=...&peerId=...`（签发会话级短时令牌）、`DELETE /control/session/destroy/{sessionId}` |
| 桌面采集源查询与选择 | `ControlController#screens` / `#selectScreen` | `GET /control/screens`（失败返回空列表，不报错）、`POST /control/screens/{screenId}/select` |
| 信令配置下发 | `ControlController#config` | `GET /control/config`（管理员；host / port / path / wsUrl / token / frameRate / width / height / running / iceServers / selectedScreenId） |
| WebSocket 信令 | `com.chua.webrtc.server.WebRtcServer`（`SIGNALING_PATH="/webrtc"`） | `ws://{host}:{port}/webrtc?sessionId=...&peerId=...&token=...`（会话级短时令牌） |
| 视图模型 | `com.chua.starter.control.model.SessionView`、`ScreenView` | 控制器返回的 `record` |

返回值统一包在 `com.chua.common.support.lang.code.ReturnResult` 中；`SessionView` 字段 `sessionId` / `peerCount` / `capturing`（按 `ScreenCaptureService#videoTrack() != null` 判定）/ `sessionToken`（仅创建响应下发，列表为空），`ScreenView` 字段 `id` / `name` / `width` / `height`。同一会话支持多个 Peer 并存（上限 4），信令帧带 `sessionId` + `peerId` 路由，桌面轨道由采集服务复用同一份。

## 4. Bean 能力矩阵

| Bean 名 | 类型 | 装配条件（含默认值） | 可否覆盖 | 典型用途 |
|---|---|---|---|---|
| `webRtcServer` | `com.chua.webrtc.spi.WebRtcService`（实现 `WebRtcServer`） | 类级 `ControlEnabledCondition`（`enabled=true` 且 `token` 非空，缺省关闭）；方法级 `@ConditionalOnMissingBean(WebRtcService.class)` | 可覆盖：宿主注册同契约 Bean 后本模块让位（令牌与启停由宿主自理） | 信令服务与会话管理；经 `extensions()` 取采集 / 注入能力 |
| `control.webrtc-com.chua.starter.control.properties.ControlProperties` | `com.chua.starter.control.properties.ControlProperties` | `@EnableConfigurationProperties(ControlProperties.class)`，随自动配置的条件生效 | 否（绑定式注册，改值走 `control.webrtc.*`） | 读取远控配置；构造注入到 `ControlController` |
| `controlController` | `com.chua.starter.control.controller.ControlController` | 自动配置 `@Import(ControlController.class)`，随 `ControlEnabledCondition` 生效；依赖 `WebRtcService` 与 `ControlProperties` | 否（注册权在本模块） | `/control/**` 管理员辅助接口；不建议业务代码注入 |

补充：`webRtcServer` 的 `destroyMethod="stop"` 走 `AbstractServer#stop()`（`final synchronized`、幂等，未启动直接返回），完成销毁会话、停采集、关信令端口、释放 `PeerConnectionFactory`。`extensions()` 返回的 `DefaultExtensions` 不是 Spring Bean，每次调用都新建，只是 `ScreenCaptureService`（默认 `JavaScreenCaptureService`）与 `ControlService`（默认 `JavaInputSender`，headless 回落 `NoopControlService`）的访问门面。`ControlController` 构造依赖 `WebRtcService`、`ControlProperties` 与 `ObjectProvider<AuthService>`；未启用时整模块不装配，不要在宿主侧无条件导入它。

## 5. 完整配置

配置类：`com.chua.starter.control.properties.ControlProperties`，`@ConfigurationProperties(prefix = "control.webrtc")`，无嵌套类，全部字段如下（无其他隐藏配置项）：

| 配置路径 | 类型 | 默认值 | 说明 |
|---|---|---|---|
| `control.webrtc.enabled` | `boolean` | `false` | 总开关，默认关闭；必须显式 `true` 且令牌非空才装配 |
| `control.webrtc.token` | `String` | `""` | 信令令牌；启用时必填，为空拒绝装配，随管理员接口 `/control/config` 下发 |
| `control.webrtc.host` | `String` | `0.0.0.0` | 信令监听地址 |
| `control.webrtc.port` | `int` | `10000` | 信令端口，独立于 `server.port` |
| `control.webrtc.auto-start` | `boolean` | `true` | 是否随应用启动信令服务 |
| `control.webrtc.frame-rate` | `int` | `15` | 桌面采集帧率，装配时调用 `setCaptureRate` |
| `control.webrtc.width` | `int` | `1280` | 采集最大宽度；当前仅随 `/control/config` 下发，未参与采集设置 |
| `control.webrtc.height` | `int` | `720` | 采集最大高度；同上 |
| `control.webrtc.ice-servers` | `List<IceServer>` | `[]` | ICE 服务器列表（STUN/TURN），浏览器与服务端共用；为空时仅同网直连 |

### 5.1 逐项配置示例

按功能分组给出每个配置项的含义、默认值与 YAML 写法；未列出的项保持默认值。

**开关与装配**

| 配置项 | 含义 | 默认值 |
|---|---|---|
| `control.webrtc.enabled` | 模块总开关，默认关闭；`false` 或未配置时整模块不装配（无 `WebRtcService` Bean、不绑定信令端口、不注册控制器） | `false` |
| `control.webrtc.auto-start` | 是否随应用启动信令服务；`false` 时 Bean 已创建但不调用 `start()`，需自行触发 | `true` |

```yaml
control:
  webrtc:
    enabled: true      # 默认 false，必须显式开启且配置 token
    auto-start: true   # 改为 false 时需在合适时机手动 start()
```

**信令网络**

| 配置项 | 含义 | 默认值 |
|---|---|---|
| `control.webrtc.host` | 信令服务（`/webrtc` WebSocket）监听地址；`/control/config` 下发的 `wsUrl` 用请求 Host 拼接，不受该值影响 | `0.0.0.0` |
| `control.webrtc.port` | 信令服务监听端口，独立于 `server.port`；绑定失败仅记录 error 日志，应用继续启动（远控不可用） | `10000` |

```yaml
control:
  webrtc:
    host: 0.0.0.0   # 仅本机使用时可收紧为 127.0.0.1
    port: 10000     # 注意防火墙放行
```

**安全**

| 配置项 | 含义 | 默认值 |
|---|---|---|
| `control.webrtc.token` | WebSocket 信令握手令牌（`?token=`，不匹配回 403）；启用时必填，为空拒绝装配，随管理员接口 `GET /control/config` 下发 | `""`（未配置） |

```yaml
control:
  webrtc:
    token: change-me-to-a-long-random-string   # 必填，请替换为足够长的随机串
```

**采集参数**

| 配置项 | 含义 | 默认值 |
|---|---|---|
| `control.webrtc.frame-rate` | 桌面采集帧率，装配时经 `setCaptureRate` 下发，设置失败仅 warn 不阻断 | `15` |
| `control.webrtc.width` | 采集最大宽度；当前仅随 `GET /control/config` 下发，未参与采集设置 | `1280` |
| `control.webrtc.height` | 采集最大高度；同上 | `720` |

```yaml
control:
  webrtc:
    frame-rate: 15   # 带宽/机器紧张时可降到 5~10
    width: 1280
    height: 720
```

## 6. 使用方式

Maven 坐标（`utils-support-webrtc-starter` 版本由父工程 `dependencyManagement` 托管，继承 `spring-support-parent-starter` 时可省略版本号）：

```xml
<dependency>
    <groupId>com.chua</groupId>
    <artifactId>spring-support-control-starter</artifactId>
    <version>4.0.0.51</version>
</dependency>
```

最小启用示例（引入依赖 + 配置即可；控制器由本模块自带 `@Import` 注册）：

```java
@SpringBootApplication
public class DemoApplication {
    public static void main(String[] args) {
        SpringApplication.run(DemoApplication.class, args);
    }
}
```

```yaml
control:
  webrtc:
    enabled: true
    host: 0.0.0.0
    port: 10000
    auto-start: true
    frame-rate: 15
    token: change-me-to-a-long-random-string   # 必填；管理员页面先 GET /control/config 取 token 再连 ws
```

启动后先取信令配置再连 WebSocket，返回值统一包在 `ReturnResult`（`code` / `msg` / `data` 三层，业务字段在 `data`）：

```bash
curl http://127.0.0.1:8080/control/config
# {"code":"00000","msg":"操作成功","data":{"host":"0.0.0.0","port":10000,"path":"/webrtc",
#  "wsUrl":"ws://127.0.0.1:10000/webrtc","token":"...","frameRate":15,"width":1280,"height":720}}
```

编程式使用（注入 `WebRtcServer`）：

```java
WebRtcSession session = webRtcServer.createSession("demo-1");   // 同 ID 复用已有会话
webRtcServer.destroySession("demo-1");
ScreenCaptureService capture = webRtcServer.extensions().screenCaptureService();
boolean capturing = capture.videoTrack() != null;
```

可选依赖说明（缺失后果）：

| 依赖 | optional | 缺失后果 |
|---|---|---|
| `utils-support-webrtc-starter` | 否（compile） | 本模块直接依赖并传递，缺失时编译/装配失败 |
| `spring-boot-configuration-processor` | provided | 仅失去 `control.webrtc.*` 的 IDE 配置元数据提示，不影响运行 |
| `lombok` | provided | 仅编译期需要；直接依赖本模块二进制 jar 时无需关心 |
| 宿主 Web 容器（`spring-boot-webmvc` 的运行时实现） | 否 | 无 MVC 运行时，`/control/**` 接口不可用 |
| `spring-support-common-starter` | 否 | `ReturnResult` 与 `AuthService` 鉴权契约缺失，编译不通过 |

### 6.1 完整 YAML 示例

生产环境推荐的完整配置（本模块全部配置项；`/control/**` REST 走宿主常规 Web 端口，无需额外配置）：

```yaml
control:
  webrtc:
    enabled: true                               # 模块总开关（默认 false，必须显式开启）
    host: 0.0.0.0                               # 信令监听地址（默认 0.0.0.0）；仅本机使用改 127.0.0.1
    port: 10000                                 # 信令端口，独立于 server.port（默认 10000）
    auto-start: true                            # 随应用启动信令服务（默认 true）
    token: change-me-to-a-long-random-string    # 固定信令令牌（占位符，请替换为足够长的随机串）
    frame-rate: 15                              # 桌面采集帧率（默认 15）
    width: 1280                                 # 采集最大宽度（默认 1280，仅随 /control/config 下发）
    height: 720                                 # 采集最大高度（默认 720，仅随 /control/config 下发）
    # ice-servers:                              # 可选 STUN/TURN，浏览器与服务端共用
    #   - urls: [stun:stun.example.com:3478]
```

### 6.2 生产注意事项

- **令牌与鉴权**：`token` 启用时必填，为空时 `ControlEnabledCondition` 直接拒绝装配，不生成随机令牌、不放行无令牌信令。`/control/**` 只对 `ADMIN`/`SUPER_ADMIN` 开放，宿主未装配鉴权时 fail-closed。全局令牌只作签发密钥；浏览器连接用 `POST /control/session/create` 签发的会话级短时令牌（绑定 `sessionId+peerId`，300 秒过期），握手带 `sessionId` 时后端只认短时令牌。跨网部署需另行配置 `ice-servers` 的 STUN/TURN。
- **最小权限**：远控等于把宿主机键鼠交给管理员浏览器，只在内网或可信环境开启；仅本机排障时把 `host` 收紧为 `127.0.0.1`，并可通过管理员接口 `GET /control/sessions` 审计活跃会话。
- **端口与防火墙**：信令端口（默认 10000）独立于 `server.port`，需在防火墙放行；绑定失败只记录 error 日志、应用照常启动但远控不可用，`/control/config` 的 `running` 字段可区分“已装配”与“已启动”。
- **资源开销**：`frame-rate` 直接决定采集的 CPU 与带宽占用，弱网 / 低配机器建议降到 5~10；采集与注入依赖真实桌面会话，headless 环境注入自动降级为只读（`NoopControlService`）。
- **依赖完整性**：`utils-support-webrtc-starter` 是本模块的 compile 依赖并传递给宿主；本模块基于 Spring Boot 4.x / Jakarta，不兼容 Boot 2.x（`javax.*`）。

## 7. 使用场景

适用：

- 浏览器远程查看 / 控制服务器桌面：运维远控、监控端远程排查、无人值守设备管理。
- 已在 `spring-api-support-monitor-starter` 体系内：宿主聚合本模块，自动配置自带控制器导入，前端 `@pages/control` 在管理员登录且显式启用后可用。
- 需要「信令 + 采集 + 注入」一条龙的 Spring Boot 宿主：本模块负责装配、配置与辅助 REST。

不适用 / 慎用：

- headless / 无桌面环境：键鼠注入降级为只读（`NoopControlService`），采集能力取决于平台实现（Windows DXGI Desktop Duplication、Linux X11/PipeWire、macOS VideoToolbox）。
- 通用 WebRTC 信令中转（音视频通话、直播）：信令服务于「桌面采集 + 键鼠注入」闭环，不是通用 SFU；跨机级联远控编排也不在范围内。

与相邻模块的取舍：

- 直接用 `utils-support-webrtc-starter`：非 Spring 环境或要完全自管生命周期 → `new WebRtcServer(setting)` + `start()`；要自动装配、`control.webrtc.*` 配置与 `/control/**` 辅助接口 → 本模块。
- `spring-support-monitor-starter`：本模块的真实宿主 / 聚合方（还聚合 docker、cdp 等）；只要远控能力不必引入整个 monitor。
- `spring-support-docker-starter` / `spring-support-cdp-starter`：并列能力（容器管理 / 浏览器调试 / 桌面远控），互不依赖，monitor 中并列引入。

## 8. 扩展点

本模块自身不定义 SPI：`META-INF` 下只有 `AutoConfiguration.imports`，没有 `META-INF/services/*`，也没有自定义扩展接口或抽象类。可行的扩展方式：

1. **覆盖 `WebRtcService` Bean**：`webRtcServer` 标注 `@ConditionalOnMissingBean(WebRtcService.class)`，宿主声明自己的服务 Bean 后本模块让位，适合替换信令实现、加统一鉴权、接管启停时机（仅支持单实例；自定义实例的令牌与启停由宿主自理）。
2. **消费下游能力接口**（来自 `utils-support-webrtc-starter`，本模块只是使用方）：`com.chua.webrtc.spi.media.ScreenCaptureService`（采集，控制器与帧率设置使用）、`com.chua.webrtc.control.ControlService`（注入，支持 `register(ControlEventListener)` 监听事件）、`com.chua.webrtc.spi.WebRtcService`（`WebRtcServer` 标注 `@Spi("webrtc")` + `@SpiDefault`，供 SPI 体系按名发现）。
3. **自定义控制事件解析**：键鼠事件只经 WebRTC DataChannel 进入下游 `DefaultControlEventFactory`（支持 `mouse` / `keyboard` 两类）；需要更多事件类型应扩展下游 `ControlEvent` 体系，而不是在本模块新增 REST 直达通道。

## 9. 常见问题

**Q1：引入 starter 后 `GET /control/sessions` 404 / 报 "No static resource control/sessions"？**
先看是否显式启用：`ControlAutoConfiguration` 的 `ControlEnabledCondition` 要求 `control.webrtc.enabled=true` 且 `control.webrtc.token` 非空，缺省关闭时控制器不注册。另外接口要求当前用户为 `ADMIN`/`SUPER_ADMIN`，未登录回 401、无管理员角色回 403。

**Q2：`control.webrtc.enabled=false` 到底关掉什么？**
整模块不装配：`WebRtcService` Bean、`ControlProperties` 绑定、`/control/**` 控制器与 `/webrtc` 信令端口都不发生。本模块也不再依赖宿主侧组件扫描或手动导入控制器。

**Q3：信令端口和 Web 端口是什么关系？被占用会怎样？**
信令走独立端口 `control.webrtc.port`（默认 10000、路径 `/webrtc`），与 `server.port` 无关。端口被占用时 `AbstractServer#start()` 先按 `PortBindRetry` 策略重试绑定，仍失败则抛出；自动配置捕获后只记录 error 日志（"远程控制信令启动失败"），应用继续启动但远控不可用（`isRunning()` 为 `false`，`/control/config` 返回连不上的 `wsUrl`）。`auto-start: false` 时同理：Bean 已创建但未 `start()`，需自行调用。

**Q4：token 怎么配？与 Spring Boot 4 / 兄弟模块同用要注意什么？**
`token` 启用时必填且不自动生成；为空时 `ControlEnabledCondition` 直接拒绝装配。它只保护 `/webrtc` 信令握手（查询参数 `?token=`，不匹配回 403）；`/control/**` 只允许管理员访问，宿主未装配鉴权时拒绝。兼容性方面：本模块基于 Spring Boot `4.1.2` / Java 25，自动装配只走 `AutoConfiguration.imports`（Boot 3+/4 已移除 `spring.factories` 注册自动配置的方式），Servlet 用 `jakarta.servlet`，自动配置类为 `@Configuration(proxyBeanMethods = false)`；Boot 4.x + Jakarta 宿主可直接引入，Boot 2.x（`javax.*`）不兼容。与 monitor 等兄弟模块同用不会重复装配：`webRtcServer` 有 `@ConditionalOnMissingBean(WebRtcService.class)`，且整模块受同一启用开关控制。

## 能力矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关 | — | 无独立总开关，随宿主装配生效（细节见模块 README） |
| HTTP 端点 | 支持 | /control |
| SPI 提供与消费 | 未实测 | 代码扫描未发现 SPI 索引与 Spi 注解（见 §3） |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 配置开关

| 开关 | 不配置时 |
| --- | --- |
| （无） | 无独立开关 |


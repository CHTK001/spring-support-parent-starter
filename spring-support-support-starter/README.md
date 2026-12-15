# spring-support-support-starter

认证对象分片分发的 Spring 装配层。它只负责配置绑定与 Bean 装配：协议、分片、验签、重组、动态创建和热替换全部复用 `utils-support-support-starter`，本模块不重复实现传输或对象创建逻辑。

版本 `4.0.0.51`，包名 `com.chua.starter.support.support`。

## 安装

```xml
<dependency>
    <groupId>com.chua</groupId>
    <artifactId>spring-support-support-starter</artifactId>
    <version>4.0.0.51</version>
</dependency>
```

动态对象要真正编译出来，宿主 classpath 还须提供 `ScriptMarker` 实现，例如引入 `utils-support-asm-starter` 后使用 `dynamic`。仅引入本模块不会内置标记器。

## 装配

`SupportAutoConfiguration` 在 `plugin.support.enabled=true`（默认开启）时装配：

| Bean | 条件 | 说明 |
| --- | --- | --- |
| `SupportPayloadStore` | 服务端开启且宿主未提供 | 内存存储；`sources-base64` 种子在启动时发布 |
| `SupportAuthenticator` | 服务端开启且宿主未提供 | 默认 appkey 实现；宿主提供同类型 Bean 时以宿主为准 |
| `JdkTcpServer` | 服务端开启且宿主未提供 | keylog 流式加密 + 分片帧处理 |
| `SupportObjectClient` | 客户端开启且宿主未提供 | 本地登记对象并定时拉取；宿主 `SupportUpdateListener` Bean 自动挂入 |
| `supportObjectHolders` | 始终（客户端缺失时为空表） | `objectId → SupportObjectHolder` 只读注册表视图 |

后续接 OAuth 时，不改协议与客户端契约：服务端新增一个 `SupportAuthenticator` Bean，自动配置默认实现自动让位。

## 配置

前缀 `plugin.support`。密钥只应来自环境变量、配置中心等受保护载体，不要写入代码或日志。

```yaml
plugin:
  support:
    enabled: true
    server:
      enabled: true
      host: 127.0.0.1
      port: 18080
      private-key-hex: ${SUPPORT_PRIVATE_KEY_HEX}
      manifest-sign-secret: ${SUPPORT_MANIFEST_SECRET}
      auth-window-millis: 300000
      fragment-size: 8192
      allow-plaintext: false
      app-keys:
        demo-app: ${SUPPORT_APP_SECRET}
      sources-base64:
        demo.object: <源码 UTF-8 的单行 Base64>
    client:
      enabled: true
      host: 127.0.0.1
      port: 18080
      app-key: demo-app
      secret: ${SUPPORT_APP_SECRET}
      manifest-verify-secret: ${SUPPORT_MANIFEST_SECRET}
      public-key-binding: ${SUPPORT_PUBLIC_KEY_BINDING}
      manifest-max-age-millis: 300000
      max-source-bytes: 8388608
      interval-millis: 5000
      initial-delay-millis: 500
      registrations:
        - object-id: demo.object
          marker: dynamic
          args: []
```

### 关键口径

- 服务端未配置 keylog 私钥且 `server.allow-plaintext=false`（默认）时，上下文启动直接失败，不静默降级明文。
- 客户端 `public-key-binding` 支持裸公钥、`client:<公钥>` 或完整 `client:<公钥>#<指纹>`；生产应填完整指纹绑定。
- `manifest-sign-secret` 与 appkey 共享密钥分离：清单由服务端签发密钥签名，客户端用同一值验签。
- 服务端与客户端可独立开关；同进程回环时两者共用配置中的同一个端口，客户端在上下文启动时按该端口连接。
- `sources-base64` 只用于单机种子；生产宿主注入自己的 `SupportPayloadStore` Bean 后，本默认内存存储不装配。

## 取对象

```java
@Resource
private SupportObjectClient supportObjectClient;

Object current = supportObjectClient.get("demo.object");
long version = supportObjectClient.currentVersion("demo.object");
```

实时取值走 `SupportObjectClient` 门户；`supportObjectHolders` 注册表只提供登记对象到 Holder 的视图。监听器实现 `com.chua.support.support.spi.SupportUpdateListener` 并注册为 Bean，即会在对象换入后收到 `onUpdated`，失败时收到 `onFailed` 且旧对象继续服务。

## 构建与测试

真实上下文测试 `SupportContextPortalTest` 覆盖：同进程 Server+Client 经 keylog 回环建对象、注册表与监听触发、`plugin.support.enabled=false` 时零装配、缺私钥时明文默认拒绝。测试使用普通 `SpringApplication` 上下文，不依赖离线仓缺失的 `spring-boot-starter-test`。

## 能力矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关（共 3 处 ConditionalOnProperty） | 支持 | `plugin.support.enabled`（`SupportAutoConfiguration` 类级，`havingValue="true"` + `matchIfMissing=true`）、`plugin.support.server.enabled`（服务端 Bean 级，同款 matchIfMissing）、`plugin.support.client.enabled`（客户端 Bean 级，同款 matchIfMissing，详见模块 README 开关表） |
| SPI 提供与消费 | 未实测 | 代码扫描未发现 SPI 索引与 Spi 注解（见 §3） |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 配置开关

| 开关 | 不配置时 |
| --- | --- |
| `plugin.support.enabled` | `@ConditionalOnProperty(prefix="plugin.support", name="enabled", havingValue="true", matchIfMissing=true)`（`SupportAutoConfiguration` 类级总开关） | 开启（不配置即装配） |
| `plugin.support.server.enabled` | `@ConditionalOnProperty(prefix="plugin.support.server", name="enabled", havingValue="true", matchIfMissing=true)`（服务端 Bean 级） | 开启 |
| `plugin.support.client.enabled` | `@ConditionalOnProperty(prefix="plugin.support.client", name="enabled", havingValue="true", matchIfMissing=true)`（客户端 Bean 级） | 开启 |


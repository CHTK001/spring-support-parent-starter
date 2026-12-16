# spring-support-osgi-bundle-starter

OSGi Bundle 生命周期管理 Starter：以 Maven 坐标（`groupId:artifactId:version`）为入口，提供 Bundle 的安装、原地升级、卸载与状态查询，并把「启动时批量装卸」收敛成一组配置项。

**模块定位**：本模块属于 `spring-support-parent-starter` 生态的业务 starter 层，是宿主应用与底层 OSGi 能力（`utils-support-osgi-starter` / Apache Felix）之间的薄适配层——把「按 Maven 坐标装卸 Bundle」包装成 Spring Bean 能力，不重复实现框架功能，也不暴露任何 Web 端点。
在 spring-support 体系中，它是业务 starter 层的一枚「轻装配」模块：自身不启动 OSGi 框架，只把底层 `OsgiLauncher` 包装成 Maven 坐标驱动的管理服务；无 Controller、无 REST 端点、不监听端口，全部能力以 Spring Bean 形式供宿主注入使用。坐标 `com.chua:spring-support-osgi-bundle-starter:4.0.0.51`，首次引入于 `4.0.0.43`。

## 1. 架构图

依赖方向遵循生态分层：`spring-support-api-*` → `spring-support-parent-starter` → `utils-support-*`。一张图同时看体系位置与模块内部分层：

```mermaid
flowchart TB
    APP["宿主应用（Spring Boot 4.1.2 / Java 25）<br/>业务代码注入 BundleManagerService"]

    subgraph MOD["spring-support-osgi-bundle-starter 内部分层"]
        direction TB
        CFG["自动装配层<br/>BundleAutoConfiguration<br/>@AutoConfiguration + @ConditionalOnClass + @ConditionalOnProperty"]
        PRP["配置层<br/>BundleProperties（前缀 plugin.bundle）"]
        SVC["核心服务层<br/>BundleManagerService<br/>install / uninstall / getStatus / InstallResult"]
        SIC["服务信息登记<br/>bundleServiceInfoContributor → ServiceInfoRegistry"]
        CFG -->|"@EnableConfigurationProperties"| PRP
        CFG -->|"@Bean 创建"| SVC
        CFG -->|"@Bean 创建"| SIC
    end

    OSGI["兄弟模块 spring-support-osgi-starter<br/>OsgiAutoConfiguration#osgiLauncher"]
    ITF["OsgiLauncher 契约<br/>（utils-support-common-starter）"]
    IMP["FelixOsgiLauncher 实现<br/>（utils-support-osgi-starter）"]
    FELIX["Apache Felix Framework"]

    APP -->|"Maven 依赖"| CFG
    SVC -->|"构造注入 OsgiLauncher"| ITF
    ITF -.->|"实现"| IMP
    SVC ==>|"installBundle / updateBundle / uninstallBundle / getBundles"| FELIX
    OSGI ==>|"运行期提供 osgiLauncher Bean"| SVC
```

要点：

- **编译期依赖**为 `spring-support-osgi-starter` 与 `spring-boot-autoconfigure`（见 `pom.xml`）；前者已传递提供 logger 的 `ServiceInfoContributor`、Felix 实现和 OSGi 契约，不重复声明底层实现，也不再经 common 引入无关 Web/鉴权设施。`spring-boot-configuration-processor` 仅用于构建。
- **运行期协作**：本模块不创建 `OsgiLauncher`，只消费它。`spring-support-osgi-starter` 由本模块直接依赖，其 `OsgiAutoConfiguration#osgiLauncher` 注册启动器（`@Bean(destroyMethod = "stop")`）。该配置要求 `plugin.osgi.enabled=true`（缺省 true）且 `plugin.osgi.server.enabled=true`（缺省 false）；启用 bundle 管理时必须同时开启服务器设施或提供自己的启动器 Bean。
- 宿主只需引入本模块即可获得所需的 Spring OSGi 装配依赖；框架启动仍受原有属性门控，不由新增直接依赖自动开启。

## 2. 核心流程图

最核心的流程是 `install(coords)` 的安装 / 升级数据流。升级策略（`BundleManagerService` 类注释口径）：检测到同符号名高版本坐标时，优先走框架原生 `updateBundle` 原地升级（保留 bundle 标识与已解析依赖）；仅当原生升级失败才回退「卸载旧版 + 安装新版」，回退路径轮询等待旧 bundle 真正进入已卸载状态，不使用固定时长休眠。

```mermaid
flowchart TB
    S0["install(coords)"] --> S1{"launcher.isActive()?"}
    S1 -->|"否"| F1["InstallResult.fail：OSGi 框架未激活"]
    S1 -->|"是"| S2{"MAVEN_COORDS_PATTERN<br/>解析 groupId:artifactId:version"}
    S2 -->|"失败"| F2["InstallResult.fail：坐标格式错误"]
    S2 -->|"成功"| S3["toMavenUrl：仓库基址 + groupId 点换斜杠 /<br/>artifactId / version / artifactId-version.jar"]
    S3 --> S4{"findExisting(artifactId)<br/>符号名精确 → 文件名匹配 → 子串退化"}
    S4 -->|"未安装"| S7["launcher.installBundle(url)"]
    S4 -->|"已安装"| S5{"autoUpgrade=true 且<br/>新版本高于已装版本?"}
    S5 -->|"否"| OK1["InstallResult.success（已是最新，跳过安装）"]
    S5 -->|"是"| S6["tryUpdateInPlace：<br/>launcher.updateBundle(符号名, url)"]
    S6 -->|"成功"| OK2["InstallResult.success（原地升级）"]
    S6 -->|"失败"| S8["reinstall 回退：uninstallBundle →<br/>awaitUninstalled（最长 5000ms、每 50ms 轮询）<br/>→ installBundle(url)"]
    S7 --> M["markManaged：managedBundles 符号名 → artifactId"]
    S8 --> M
    M --> OK3["InstallResult.success"]
```

自动装配与启动期流程（文字版）：Spring Boot 启动读取 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 加载 `BundleAutoConfiguration`；类路径缺 `FelixOsgiLauncher`/`OsgiLauncher`（`@ConditionalOnClass`）或 `plugin.bundle.enabled=false`（默认）时整体不生效、不注册任何 Bean；条件满足时依次注册 `bundleManagerService`、`bundleStartupProcessor`、`bundleServiceInfoContributor`；容器单例就绪后 `bundleStartupProcessor` 先按符号名卸载 `uninstall-at-startup`，再按坐标安装 `install-at-startup`，单项失败仅 warn，不阻断应用启动。

## 3. 能力清单

| 能力域 | 关键类 | 入口/触发方式 |
|---|---|---|
| 自动配置装配 | `com.chua.starter.bundle.configuration.BundleAutoConfiguration` | `META-INF/spring/...AutoConfiguration.imports` |
| 坐标安装 / 原地升级 | `com.chua.starter.bundle.service.BundleManagerService#install(String)`、`#installAll(List)` | Java 调用（无 REST） |
| 卸载 / 批量卸载 | `BundleManagerService#uninstall(String)`、`#uninstallAll(List)` | Java 调用（无 REST） |
| 运行状态查询 | `BundleManagerService#getStatus()`、`#isInstalled(String)` | Java 调用（无 REST） |
| 托管清单查询 | `BundleManagerService#getManagedBundles()` | Java 调用（无 REST） |
| 启动期批量装卸 | `BundleAutoConfiguration#bundleStartupProcessor`（`SmartInitializingSingleton`） | `plugin.bundle.install-at-startup` / `plugin.bundle.uninstall-at-startup` |
| 安装结果模型 | `BundleManagerService.InstallResult`（`record`） | 由 `install` / `installAll` 返回 |
| 服务信息登记 | `BundleAutoConfiguration#bundleServiceInfoContributor` | `ServiceInfoContributor.registerFlag("bundle", "OSGi Bundle", true, "OSGi Bundle 生命周期管理")` |

## 4. Bean 能力矩阵

| Bean 名 | 类型 | 装配条件（含默认值） | 可否覆盖 | 典型用途 |
|---|---|---|---|---|
| `bundleManagerService` | `com.chua.starter.bundle.service.BundleManagerService` | 类级 `@ConditionalOnClass({FelixOsgiLauncher, OsgiLauncher})` + `@ConditionalOnProperty(prefix="plugin.bundle", name="enabled", havingValue="true")`（默认 `false`，不开不装配）；方法参数还需容器已有 `OsgiLauncher` Bean | **无** `@ConditionalOnMissingBean`；同名覆盖需 `spring.main.allow-bean-definition-overriding=true` | 注入后按 Maven 坐标安装/升级/卸载/查询 Bundle |
| `bundleStartupProcessor` | `org.springframework.beans.factory.SmartInitializingSingleton`（lambda） | 同类级条件，随 `bundleManagerService` 一起注册 | 同上（无 `@ConditionalOnMissingBean`） | 一般不注入；单例就绪后按配置批量装卸 |
| `bundleServiceInfoContributor` | `com.chua.starter.common.support.serviceinfo.ServiceInfoContributor` | 同类级条件 | 同上（无 `@ConditionalOnMissingBean`） | 一般不注入；向 `ServiceInfoRegistry` 登记 bundle 能力信息 |

说明：三个 Bean 的条件都挂在 `BundleAutoConfiguration` 类上，开关关闭时**一并消失**。本模块不创建 `OsgiLauncher`，只消费它。因为没有 `@ConditionalOnMissingBean`，宿主定义同类型 Bean 时同名需开启 Bean 覆盖、不同名会因二义性装配失败——扩展时建议「包一层自己的服务」而非重名替换。

## 5. 完整配置

前缀 `plugin.bundle`，绑定类 `com.chua.starter.bundle.properties.BundleProperties`（`@ConfigurationProperties(prefix = "plugin.bundle")` + `@Data`），无嵌套配置类；元数据由 `spring-boot-configuration-processor` 生成（`META-INF/spring-configuration-metadata.json`）。

| 配置路径 | 类型 | 默认值 | 说明 |
|---|---|---|---|
| `plugin.bundle.enabled` | `boolean` | `false` | 总开关；被 `@ConditionalOnProperty` 消费，默认禁用，需显式置 `true` |
| `plugin.bundle.install-at-startup` | `List<String>` | `[]`（空列表） | 启动时自动安装的 Maven 坐标列表，格式 `groupId:artifactId:version`，如 `org.apache.felix:org.apache.felix.gogo.runtime:1.1.6` |
| `plugin.bundle.uninstall-at-startup` | `List<String>` | `[]`（空列表） | 启动时自动卸载的 Bundle 符号名列表 |
| `plugin.bundle.auto-upgrade` | `boolean` | `true` | 已装同符号名 Bundle 时，是否允许升级到更高版本 |
| `plugin.bundle.repository-url` | `String` | `https://repo1.maven.org/maven2` | 远程仓库基址；`toMavenUrl` 按「基址 + Maven 标准路径」拼 jar URL，基址末尾 `/` 会被去掉一次 |

除 `enabled` 由自动装配条件直接消费外，其余四项需 `enabled=true` 才有意义。

### 5.1 逐项配置示例

#### ① 开关与装配

**`plugin.bundle.enabled`**

| 项 | 说明 |
|---|---|
| 含义 | Bundle 管理总开关，被 `BundleAutoConfiguration` 类上的 `@ConditionalOnProperty(prefix="plugin.bundle", name="enabled", havingValue="true", matchIfMissing=true)` 直接消费 |
| 默认值 | `true`（缺省开启）。显式置 `false` 时，`bundleManagerService` / `bundleStartupProcessor` / `bundleServiceInfoContributor` 三个 Bean 一并消失；容器里没有 `OsgiLauncher` 时降级跳过并 WARN |

```yaml
plugin:
  bundle:
    enabled: true
```

#### ② 启动期批量装卸

**`plugin.bundle.uninstall-at-startup`**

| 项 | 说明 |
|---|---|
| 含义 | 启动时自动卸载的 Bundle 符号名列表；先于安装列表执行，空白条目跳过，单项失败仅 warn、不阻断应用启动 |
| 默认值 | `[]`（空列表，不自动卸载） |

```yaml
plugin:
  bundle:
    uninstall-at-startup:
      - org.apache.felix.gogo.runtime
```

**`plugin.bundle.install-at-startup`**

| 项 | 说明 |
|---|---|
| 含义 | 启动时自动安装的 Maven 坐标列表（`groupId:artifactId:version`）；在容器单例就绪后按列表顺序逐项走 `install(coords)`（含升级判定），单项失败仅 warn、不阻断应用启动 |
| 默认值 | `[]`（空列表，不自动安装） |

```yaml
plugin:
  bundle:
    install-at-startup:
      - org.apache.felix:org.apache.felix.gogo.runtime:1.1.6
```

#### ③ 升级策略

**`plugin.bundle.auto-upgrade`**

| 项 | 说明 |
|---|---|
| 含义 | 已装同 artifactId 的 Bundle 时是否允许升级：`true` 且请求版本更高 → 优先框架原生 `updateBundle` 原地升级，失败回退「卸载旧版 + 安装新版」；`false` 或请求版本不高于已装版本 → 跳过安装，返回已装版本的成功结果。版本比较只取前三段数字 |
| 默认值 | `true` |

```yaml
plugin:
  bundle:
    auto-upgrade: true
```

#### ④ 远程仓库

**`plugin.bundle.repository-url`**

| 项 | 说明 |
|---|---|
| 含义 | 远程 Maven 仓库基址，`toMavenUrl` 按「基址 + `/groupId(点换斜杠)/artifactId/version/artifactId-version.jar`」拼 jar 下载 URL，基址末尾的 `/` 会被去掉一次。仅做字符串拼接：无私服认证、不解析 POM、不装传递依赖 |
| 默认值 | `https://repo1.maven.org/maven2`（Maven Central） |

```yaml
plugin:
  bundle:
    repository-url: https://repo1.maven.org/maven2
```

### 5.2 完整 YAML 示例

生产可用的完整配置（含相邻 `spring-support-osgi-starter` 的框架开关）：

```yaml
spring:
  application:
    name: bundle-host-demo

plugin:
  # 本模块传递带入 spring-support-osgi-starter，其 osgiLauncher Bean 是运行前提
  osgi:
    enabled: true
    server:
      enabled: true
  bundle:
    # 总开关：缺省开启（显式 enabled: false 才停用），无 OsgiLauncher 时自动降级跳过
    enabled: true
    # 启动时先卸载（按符号名），再安装（按 Maven 坐标）；单项失败仅 warn、不阻断启动
    uninstall-at-startup:
      - org.apache.felix.gogo.runtime
    install-at-startup:
      - org.apache.felix:org.apache.felix.gogo.runtime:1.1.6
    # 已装同名 Bundle 时允许升级到更高版本（原地升级优先，失败回退「卸载+重装」）
    auto-upgrade: true
    # 远程仓库基址（末尾多余的 / 会被去掉；不支持私服认证）
    repository-url: https://repo1.maven.org/maven2
```

配套的启动校验代码（启动期装卸失败只 warn，关键 Bundle 应主动校验）：

```java
@Service
@RequiredArgsConstructor
public class BundleStartupGuard implements ApplicationRunner {

    private final BundleManagerService bundleManager;

    @Override
    public void run(ApplicationArguments args) {
        if (!bundleManager.isInstalled("org.apache.felix.gogo.runtime")) {
            throw new IllegalStateException("关键 Bundle 未安装: org.apache.felix.gogo.runtime");
        }
    }
}
```

### 5.3 生产注意事项

1. **必须提供 `OsgiLauncher` Bean**：所需的 `spring-support-osgi-starter` 已由本模块带入；需同时开启 `plugin.osgi.enabled` 与 `plugin.osgi.server.enabled`，或由宿主提供自己的启动器。框架开关关闭且没有替代 Bean 时，启用 bundle 管理仍会装配失败。
2. **缺省开启**：`plugin.bundle.enabled` 默认 `true`；容器里没有 `OsgiLauncher` 时（`plugin.osgi.server.enabled=false` 且宿主未提供替代 Bean）自动降级跳过并 WARN，不会阻断启动。确实不需要 OSGi 插件化能力时显式设 `enabled: false`。
3. **启动期装卸不阻断启动**：`install-at-startup` / `uninstall-at-startup` 单项失败仅记录 warn；关键插件建议启动后用 `isInstalled` / `getStatus` 主动校验并接告警。
4. **仓库无认证、无传递依赖**：`repository-url` 只参与 URL 拼接，不读 POM、不装依赖、不支持账号/令牌。私服需匿名可读或经网关代理；Bundle 建议打成自带依赖的 fat bundle，或提前安装其依赖 Bundle。
5. **坐标务必钉死版本**：坐标中的 version 会原样进入下载 URL，不要使用 `LATEST`/`SNAPSHOT` 等无法定位具体构件的写法。
6. **版本比较只看前三段数字**：`1.2.3.RELEASE` 与 `1.2.3` 视为相等；需要强制重装时先 `uninstall` 再 `install`。
7. **回退重装等待上限固定**：原地升级失败回退时，等待旧 Bundle 卸载最长 5000ms（每 50ms 轮询），为代码内常量、不可配置；超时仍会尝试安装新版。
8. **无 REST 端点**：本模块不监听任何端口；运维入口请使用 `spring-support-osgi-starter` 的 `/osgi/*` 端点与 SSH(8122)/Telnet(6666) 通道。

## 6. 使用方式

```xml
<dependency>
    <groupId>com.chua</groupId>
    <artifactId>spring-support-osgi-bundle-starter</artifactId>
    <version>4.0.0.51</version>
</dependency>
```

最小启用示例（`application.yml`）：

```yaml
plugin:
  bundle:
    enabled: true                     # 缺省开启，显式 false 才停用
    auto-upgrade: true
    repository-url: https://repo1.maven.org/maven2
    uninstall-at-startup:
      - org.apache.felix.gogo.runtime
    install-at-startup:
      - org.apache.felix:org.apache.felix.gogo.runtime:1.1.6
```

```java
@Service
@RequiredArgsConstructor
public class BundleBootstrap {

    private final BundleManagerService bundleManager;

    public void install() {
        BundleManagerService.InstallResult result =
                bundleManager.install("org.apache.felix:org.apache.felix.gogo.runtime:1.1.6");
        if (!result.success()) {
            throw new IllegalStateException("安装失败: " + result.message());
        }
    }
}
```

调用口径：**无链式 API**，`install`/`uninstall` 返回结果对象或布尔值，不返回 `this`，也没有 Builder。`InstallResult` 是 `record`，取值用 `artifactId()` / `version()` / `success()` / `message()`；成功路径的 `artifactId` 字段装的是符号名，失败路径装的是入参坐标，判定以 `success()` + `message()` 为准。`getStatus()` 每项是 `LinkedHashMap`（键：`bundleId` / `symbolicName` / `state` / `version` / `location` / `managed`），框架未激活时返回空列表而非抛异常。`getManagedBundles()` 返回去重后的 artifactId 列表。

依赖说明（缺失后果）：

| 依赖 | 作用 | 可选性 | 缺失后果 |
|---|---|---|---|
| `spring-support-osgi-starter` | Spring 启动器装配；传递提供 logger 服务信息契约、`utils-support-osgi-starter` 的 Felix 实现与 OSGi 契约 | 必需 | 启动器装配与相关类型不可用；不再重复声明其底层依赖 |
| `spring-boot-autoconfigure` | `@AutoConfiguration` 等自动装配设施 | 必需 | 无法自动装配 |
| `spring-boot-configuration-processor` | 生成配置元数据 | `optional` | 仅失去 IDE 配置提示，不影响运行 |
| `lombok` | `@Slf4j` / `@Data` | `optional` | 仅影响本模块源码编译，依赖方无感 |

**运行期由直接依赖的 `spring-support-osgi-starter` 提供启动器装配**：它在两个 OSGi 总开关满足时注册 `OsgiLauncher` Bean，并按各自开关负责 Felix 框架启动、目录热部署、SSH/Telnet 管理通道与 `/osgi/*` 观测端点。

## 7. 使用场景

适用：

- 宿主已启用 OSGi（通常已引入 `spring-support-osgi-starter`），希望**用 Maven 坐标直接安装/升级/卸载** Bundle，不关心仓库路径拼接与升级判定。
- 需要**启动时按配置批量装配**一组 Bundle（`install-at-startup` / `uninstall-at-startup`），把「装哪些插件」做成纯配置。
- 需要在业务代码里做**受控的插件治理**：自动升级判定（`auto-upgrade`）、原地升级优先、失败回退重装、托管清单查询。

不适用/慎用：

- 需要 **HTTP/控制台入口**管理 Bundle：本模块无 REST，请使用 `spring-support-osgi-starter` 的 `/osgi/bundles/install`、`/osgi/bundles/{symbolicName}/update`、`/osgi/bundles/{symbolicName}/uninstall` 等端点。
- 需要**解析 POM / 传递依赖 / 私服认证**：`install` 只把坐标拼成 jar URL 交给 `launcher.installBundle`，不读 `pom.xml`、不预装传递依赖；`repository-url` 只参与字符串拼接，没有账号/令牌配置。非 OSGi 的插件体系（纯 SPI / 类加载器方案）也不适用。

与相邻模块的取舍：

| 维度 | spring-support-osgi-bundle-starter（本模块） | spring-support-osgi-starter |
|---|---|---|
| 职责 | Maven 坐标 → 远程 jar → 安装/升级/卸载；启动期批量装卸配置 | Felix 框架启动、`OsgiLauncher` Bean、目录热部署、Gogo/SSHD 管理、`/osgi/*` 观测端点 |
| 入口 | Java API（`BundleManagerService`） | REST + SSH(8122)/Telnet(6666) |
| 引入关系 | 直接依赖 `spring-support-osgi-starter`，不再依赖 common | 为本模块提供 `OsgiLauncher` Bean，并传递 logger 与底层 OSGi 实现 |
| 选择建议 | 只要「按坐标装/卸/查」的程序化能力 | 要框架托管、热部署、控制台与运维通道 |

## 8. 扩展点

**本模块不提供自有 SPI/接口/抽象类扩展点。** `src/main/resources/META-INF` 下只有自动装配登记 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（内容为 `com.chua.starter.bundle.configuration.BundleAutoConfiguration`）与配置元数据 `META-INF/spring-configuration-metadata.json`，没有 `META-INF/services/*`，也没有自定义扩展接口。

需要替换/扩展时，走 Spring 自身与底层 OSGi 契约：

1. **替换 OSGi 启动器**：自行声明一个 `OsgiLauncher` Bean（或复用 `spring-support-osgi-starter` 的 `osgiLauncher`），`BundleAutoConfiguration#bundleManagerService` 通过构造参数注入它。
2. **自定义安装策略**：不改本模块，在宿主里包一层自己的服务，直接调用 `OsgiLauncher` 的框架能力——`installBundle(url)` / `updateBundle(symbolicName, url)` / `uninstallBundle(symbolicName)` / `getBundle(...)` / `getBundles()`（即 `BundleManagerService` 内部使用的同一组方法）。
3. **全局启动器引用**：底层 `FelixOsgiLauncher` 启动后会把自身注册到 `com.chua.common.support.osgi.OsgiLauncherHolder`，无注入场景可经 Holder 取用。
4. **Bundle 应用扩展**：`FelixOsgiLauncher` 会发现所有 `com.chua.common.support.osgi.BundleApplication` SPI 实现，在 Bundle 上下文就绪后回调——这是 utils 层的生态级 SPI，本模块不重复定义。
5. **服务信息登记**：本模块的 `bundleServiceInfoContributor` 即 `ServiceInfoContributor` 函数式接口的用法示例，宿主可按同样方式向 `ServiceInfoRegistry` 贡献自己的端点/开关信息。

## 9. 常见问题

**1. 引入后没有任何 Bean / `BundleManagerService` 注入失败？** 按序排查：① `plugin.bundle.enabled` 是否被显式设为 `false`（缺省为 `true`，设了才整体不生效）；② 类路径是否有本模块直接依赖的 `spring-support-osgi-starter` 及其传递提供的 `FelixOsgiLauncher` / `OsgiLauncher`；③ 容器里是否已有 `OsgiLauncher` Bean——本模块只消费不创建，Spring OSGi 的 `plugin.osgi.enabled` 缺省 true，但 `plugin.osgi.server.enabled` 缺省 false，使用默认启动器需显式开启后者（未开启时本模块 WARN 降级跳过，`BundleManagerService` 为 null）；④ 三个 Bean 均无 `@ConditionalOnMissingBean`，宿主定义同类型 Bean 时同名替换需 `spring.main.allow-bean-definition-overriding=true`，不同名会二义性冲突，建议改为包装扩展。

**2. 为什么 install 提示「已是最新」跳过安装？安装还有哪些行为细节？** 已装同 artifactId 的 Bundle 时，`auto-upgrade=false` 或请求版本不高于已装版本都会跳过安装，返回 `success` 的既有版本；版本比较只取前三段数字（`(\d+)\.(\d+)\.(\d+)`，取不到三段数字时视为相等）。其它细节：安装按 artifactId 查找已装 Bundle（`findExisting` 三级匹配：符号名精确相等 → 来源文件名含 `-{artifactId}-`/`-{artifactId}.` 或以 `{artifactId}-数字` 开头 → 符号名子串退化）；卸载与 `isInstalled` 按符号名；`getManagedBundles()` 对外返回 artifactId，内部 `managedBundles` 以符号名为键；回退重装等待旧 bundle 卸载最长 5000ms（每 50ms 轮询），超时仍会尝试安装新版；启动期装卸（`bundleStartupProcessor`）只在容器刷新后执行一次，单项失败仅 warn。

**3. 与 Spring Boot 4 兼容性如何？** 注册机制是 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（Boot 2.7+ 标准；本模块**没有** `spring.factories`，不依赖已移除的旧注册方式），Boot 4 下正常生效。父工程已随 Spring Boot `4.1.2` 升级（Java 25 基线）；本模块仅依赖 `spring-boot-autoconfigure` 与配置处理器，未引入 servlet/jakarta 相关 API；代码使用 `record` 等 API，需 Java 17+。

**4. 与兄弟模块会冲突吗？** 本模块不监听任何端口、无网络服务；OSGi 管理端口属于本模块直接依赖的 `spring-support-osgi-starter`（SSH 默认 `8122`，Telnet 回退 `6666`，由 `plugin.osgi.shell.protocol` 决定）。注意开关组合：`plugin.bundle.enabled=true` 而 OSGi 任一总开关不满足、且宿主没有替代启动器时，本模块会因缺少 `OsgiLauncher` Bean 而无法装配。

## 能力矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关（共 1 处 ConditionalOnProperty） | 支持 | `plugin.bundle.enabled`（`BundleAutoConfiguration` 类级，`havingValue="true"` + `matchIfMissing=true`，缺省开启；无 `OsgiLauncher` 时降级跳过，详见模块 README 开关表） |
| SPI 提供与消费 | 未实测 | 代码扫描未发现 SPI 索引与 Spi 注解（见 §3） |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 配置开关

| 开关 | 不配置时 |
| --- | --- |
| `plugin.bundle.enabled` | `@ConditionalOnProperty(prefix="plugin.bundle", name="enabled", havingValue="true", matchIfMissing=true)`（`BundleAutoConfiguration` 类级） | 开启（缺省 `true`，不配置即装配；显式 `false` 才关闭；无 `OsgiLauncher` 时 WARN 降级跳过） |


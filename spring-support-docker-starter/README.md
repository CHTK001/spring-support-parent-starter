# spring-support-docker-starter

Docker 管理：容器、镜像、网络、卷、模板与 SSE 执行回显；主机上下文经短时加密令牌携带。本模块位于 parent 层，不依赖任何 API 模块：主机地址、SSH 端口与凭据由 API 层主机台账签发为短时加密令牌（`X-Docker-Host-Token`），本模块只解密并执行 Docker CLI，不持有主机台账。

```xml
<dependency>
    <groupId>com.chua</groupId>
    <artifactId>spring-support-docker-starter</artifactId>
    <version>4.0.0.51</version>
</dependency>
```

## 1. 架构与边界

- **装配入口**：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 登记两行——`DockerAutoConfiguration`（组件扫描 `com.chua.starter.docker`）与 `DockerHostContextConfiguration`（主机令牌编解码器）。无类级总开关、不写配置即随宿主装配生效；是否真能操作某台主机取决于请求是否带合法主机令牌（见 §3）。
- **执行面**：经 SSH 执行目标主机上的 `docker` CLI（容器/镜像/网络/卷、日志与 exec 回显走 SSE），不直连 Docker Engine API。主机凭据不落本模块，只消费令牌解密出的短时上下文。
- **不归属本模块**：主机台账、凭据与权限（归 API 层 `spring-api-support-common-server-starter`，以 `provided` 引用本模块并签发令牌）；本模块不反向依赖 API（AGENTS.md docker 归属定版）。

```mermaid
flowchart LR
    api["API 层主机台账<br/>签发短时加密令牌"] -->|"X-Docker-Host-Token"| icept["DockerHostTokenInterceptor<br/>/ms/server/docker/**"]
    icept --> codec["DockerHostContextCodec<br/>解密主机上下文"]
    codec --> ctrl["DockerController / RegistryController / TemplateController"]
    ctrl --> ssh["SSH 执行 docker CLI"]
```

## 2. 主机上下文配置（`plugin.docker.host-context.*`）

配置类 `DockerHostContextProperties`（`plugin.docker.host-context`）：

| 配置项 | 类型 | 默认值 | 说明 |
|---|---|---|---|
| `plugin.docker.host-context.key` | `String` | 无 | 令牌加解密密钥；未配置时编解码器行为以 `DockerHostContextConfiguration` 为准（签发端未配密钥则整体不可用，勿在生产留空） |
| `plugin.docker.host-context.token-ttl-seconds` | `long` | `300` | 令牌有效期（秒）；过期令牌被拦截器拒绝 |

```yaml
plugin:
  docker:
    host-context:
      key: ${DOCKER_HOST_CONTEXT_KEY:}   # 建议从环境变量注入，与签发端同值
      token-ttl-seconds: 300              # 可省
```

## 3. 鉴权拦截

`DockerWebMvcConfiguration` 把 `DockerHostTokenInterceptor` 注册到 `/ms/server/docker/**`：每个请求须带 `X-Docker-Host-Token`，拦截器用 §2 的密钥解密出主机上下文后放行进控制器；令牌缺失/过期/密钥不一致直接拒绝（不进入业务）。因此“引入依赖即有端点”与“能操作主机”是两件事：前者无条件，后者取决于签发端密钥与令牌时效。

## 4. HTTP 端点

三组控制器均返回 `ReturnResult`，路径前缀与控制器类级映射一致：

| 控制器 | 路径 | 端点 |
|---|---|---|
| `DockerController` | `/ms/server/docker/{hostId}` | `GET /capability` 能力探测；`GET /containers?all=`、`GET /containers/{id}`、`POST /containers/{id}/{action}`、`DELETE /containers/{id}?force=` 容器操作；`GET /containers/{id}/logs` 日志（SSE 回显）；容器创建两条 `POST`（SSE/普通，见控制器映射）；`POST /containers/{id}/exec/input`、`POST /containers/{id}/exec/close` 交互输入与关闭；`GET /images`、`DELETE /images/{imageId}?force=`、镜像拉取 `POST`；`GET/POST/DELETE /networks`、`GET/POST/DELETE /volumes`、`POST /prune` |
| `RegistryController` | `/ms/server/docker` | `GET/POST /registries`、`DELETE /registries/{id}`、`POST /registries/{id}/test` 连通性测试、`GET /registries/types` 类型目录、`GET /registries/{id}/tags?image=` 标签、`GET /images/search` 镜像搜索 |
| `TemplateController` | `/ms/server/docker/templates` | `GET` 列表、`POST` 保存、`DELETE /{id}` 删除（模板实体 `DockerTemplate`） |

> exec 与日志的 SSE 通道依赖宿主未做响应缓冲改写；网关开启缓冲时回显会攒批，排障先关缓冲再判业务。

## 5. 依赖说明

本模块 pom 只声明自动配置内核与 Web 契约面；SSH 执行、JSON 与 HTTP 能力全部复用 utils/common 既有门户，不自带 SSH 客户端实现、不新增三方依赖。API 层以 `provided` 引用本模块：宿主没装 Docker 时工作台 Docker 页签整体跳过而不是启动失败（`@ConditionalOnClass` 注册口径见 AGENTS.md docker 条）。

## 6. 能力矩阵

| 功能 | 状态 | 依据 |
|---|---|---|
| 配置开关 | 支持 | 无独立总开关、随宿主装配生效；仅 `plugin.docker.host-context.key/token-ttl-seconds` 影响令牌加解密（`DockerHostContextProperties`/`DockerHostContextConfiguration`） |
| HTTP 端点 | 支持 | `/ms/server/docker/{hostId}`、`/ms/server/docker`、`/ms/server/docker/templates` 三组控制器全集（见 §4） |
| 主机令牌鉴权 | 支持 | `DockerHostTokenInterceptor` 拦截 `/ms/server/docker/**`，`X-Docker-Host-Token` 短时令牌（`DockerWebMvcConfiguration`） |
| SPI 提供与消费 | 未实测 | 代码扫描未发现 SPI 索引与 `@Spi` 注解（见 §3） |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 配置开关

| 开关 | 装配条件 | 不配置时 |
|---|---|---|
| （无总开关） | `DockerAutoConfiguration` + `DockerHostContextConfiguration` 经 imports 无条件登记（组件扫描 + 编解码器 Bean） | 随宿主装配生效；端点可用性另取决于 §3 的主机令牌 |

## HTTP 端点

| 控制器 | 路径 |
|---|---|
| DockerController,RegistryController,TemplateController | /ms/server/docker/{hostId},/ms/server/docker,/ms/server/docker/templates |

## SPI

| SPI 接口 | 别名 | 实现类 | 状态 |
| --- | --- | --- | --- |
| 本模块无 SPI 提供与消费 | - | - | 未实测 |

模块级上下文见 [docs/MODULE.md](docs/MODULE.md)。

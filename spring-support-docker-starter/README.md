# spring-support-docker-starter

Docker 管理：容器、镜像、网络、卷、模板与 SSE 执行回显；主机上下文经短时加密令牌携带。

```xml
<dependency>
    <groupId>com.chua</groupId>
    <artifactId>spring-support-docker-starter</artifactId>
    <version>4.0.0.51</version>
</dependency>
```
## 能力矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关 | — | 无独立总开关，随宿主装配生效（细节见模块 README） |
| HTTP 端点 | 支持 | /ms/server/docker/{hostId},/ms/server/docker,/ms/server/docker/templates |
| SPI 提供与消费 | 未实测 | 代码扫描未发现 SPI 索引与 Spi 注解（见 §3） |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 配置开关

| 开关 | 不配置时 |
| --- | --- |
| （无） | 无独立开关 |

## HTTP 端点

| 控制器 | 路径 |
| --- | --- |
| DockerController,RegistryController,TemplateController | /ms/server/docker/{hostId},/ms/server/docker,/ms/server/docker/templates |

## SPI

| SPI 接口 | 别名 | 实现类 | 状态 |
| --- | --- | --- | --- |
| 本模块无 SPI 提供与消费 | - | - | 未实测 |

模块级上下文见 [docs/MODULE.md](docs/MODULE.md)。


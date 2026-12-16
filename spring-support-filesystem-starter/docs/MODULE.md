模块：spring-support-filesystem-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-filesystem-starter｜构建：pom.xml｜最后更新：2026-12-14

## 1. 模块说明

- 一句话定位：
- 依赖方向：上游（本模块依赖）／下游（依赖本模块）
- 边界：归属本模块的业务／不归属（见规则.md R1/R2）
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（类名以模块资源为准）
- 协作契约（与相邻模块）：

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 路径穿透防护 | 支持 | `FileStorageServerFilter` 统一筛查 `..` 段、反斜杠、NUL 字节与双重编码，命中 400 |
| 统一对象存储抽象（多 Provider） | 支持 | `FileStorageTemplate`，Provider 经 SPI 选择 |
| 内置 HTTP 文件服务器 + 分片上传 | 支持 | `FileStorageServerProperties`（`allowed-origins` 默认 `*`） |
| 配置开关（共 2 处 ConditionalOnProperty） | 支持 | `plugin.filesystem.enable`（客户端层，`matchIfMissing=true`，缺省开启）、`plugin.filesystem.storage-server.enable`+`mode`（服务端层，enable matchIfMissing + mode 分流，详见模块 README 开关表） |
| HTTP 端点 | 支持 | /ms/monitor/file-assets,/v2/file/collab,/{id}/hub,/{id}/events,/v2/file/dir,/v2/file,/v2/file/upload-task,/simple,/task/{taskId}/chunk,/even… |
| SPI 提供（索引文件 storage×1、spi×6、spi×2、spi×2) | 支持 | META-INF/extensions 索引登记，按名/默认取用 |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| storage | - | LocalFileStorage | spring-support-filesystem-starter | 支持 | 索引文件 META-INF/extensions/com.chua.common.support.storage |
| spi | - | NoneImageFilterProvider | spring-support-filesystem-starter | 支持 | 索引文件 META-INF/extensions/com.chua.starter.filesystem.support.spi |
| spi | - | GrayscaleImageFilterProvider | spring-support-filesystem-starter | 支持 | 索引文件 META-INF/extensions/com.chua.starter.filesystem.support.spi |
| spi | - | SepiaImageFilterProvider | spring-support-filesystem-starter | 支持 | 索引文件 META-INF/extensions/com.chua.starter.filesystem.support.spi |
| spi | - | InvertImageFilterProvider | spring-support-filesystem-starter | 支持 | 索引文件 META-INF/extensions/com.chua.starter.filesystem.support.spi |
| spi | - | BlurImageFilterProvider | spring-support-filesystem-starter | 支持 | 索引文件 META-INF/extensions/com.chua.starter.filesystem.support.spi |
| spi | - | SaturateImageFilterProvider | spring-support-filesystem-starter | 支持 | 索引文件 META-INF/extensions/com.chua.starter.filesystem.support.spi |
| spi | - | SshRemoteFileReader | spring-support-filesystem-starter | 支持 | 索引文件 META-INF/extensions/com.chua.starter.filesystem.support.spi |
| spi | - | FtpRemoteFileReader | spring-support-filesystem-starter | 支持 | 索引文件 META-INF/extensions/com.chua.starter.filesystem.support.spi |
| spi | - | NoneUrlPreviewProvider | spring-support-filesystem-starter | 支持 | 索引文件 META-INF/extensions/com.chua.starter.filesystem.support.spi |
| spi | - | ServerUrlPreviewProvider | spring-support-filesystem-starter | 支持 | 索引文件 META-INF/extensions/com.chua.starter.filesystem.support.spi |

## 4. 任务：已完成

- ~~模块级总开关缺省开启：`plugin.filesystem.enable` 改 `matchIfMissing=true` + 属性默认 `true`~~（2026-12-16，证据：compile EXIT=0、8787 `/v2/file/dir` 回 405 证明路由已装配、18170 启动日志「文件服务器已挂载 /fs/*」）

- ~~补齐能力矩阵与开关清单~~（2026-12-14，证据：代码扫描 ConditionalOnProperty/@RequestMapping/SPI 索引）
- ~~门户测试 `FileStorageServerFilterPortalTest`~~（2026-12-14，证据：`mvn -o test` Tests run: 6, Failures: 0, Errors: 0, Skipped: 0；覆盖 206 原生下推/skip 双路、416、If-Range 回退、200 直吐、zip 流式可解）

## 5. 任务：进行中

- 206/200 直吐与 zip 打包流式化（2026-12-14 开始，阻塞/下一步：`FileStorageServerFilter` 的 `copyAtMost` 分块拷贝 + `canPassthroughStream` 门禁已落盘且 `mvn -o -q compile` EXIT=0，门户测试 6/6 已过；真实对象存储后端运行时与浏览器验收未跑，补齐证据后移 §4）

## 6. 任务：未完成

- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：`support/server/FileStorageServerFilter.java`（6400+ 行类资源管理器过滤器：GET/HEAD/PUT/DELETE + Range + 预览转换 + 动作）、`support/template/FileStorageTemplate`、`support/task/UploadTaskManager`
- 当前有效口径：206/200 直吐与 zip 打包统一走 `copyAtMost(in, out, limit)` 分块拷贝（8KB 缓冲），禁止整读进堆（`readAllBytes`/`ByteArrayOutputStream` 整包）；需要整字节的转换链路（format=pdf/docx/xlsx、inner、图片处理）保持整读且不得走 passthrough（`canPassthroughStream` 门禁与 `canServeRange` 同源）
- 易踩坑：框架 `ServerResponse.resolveBody()` 中 `body` 优先、`rawOutput` 次之——流式写出后不得再 `setBody(byte[])`（会覆盖且堆峰值回弹）；`getOutputStream()` 写出后须 `response.end()` 收口；passthrough 失败的目录回退只认「能列出非空子项」（空结果不足以区分空目录与读取失败）
- 最近一次大任务结论：2026-12-14 完成 206/passthrough/zip 三条路径流式化（编译 EXIT=0），真实对象存储后端运行时未实测（§5 进行中）

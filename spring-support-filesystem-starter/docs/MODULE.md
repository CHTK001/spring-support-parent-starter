模块：spring-support-filesystem-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-filesystem-starter｜构建：pom.xml｜最后更新：2026-12-22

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
| 协同文档快照（创建 / 列表 / 保存 / 版本 / 归档 / 回收桶 / SSE 变更推送） | 支持 | `FileCollabController` + `FileCollabStore`/`FileCollabPersistence`；`/v2/file/collab/**`（`/events` 为 SSE） |
| 协同实时同步（OT 操作日志 / hub 房间） | 不支持 | 2026-12-18 按用户决定移除：`FileCollabHub` 与 `/{id}/hub*` 端点已删除，实时层改由前端 y-websocket + Yjs 承担（房间不落服务端数据库，内容仍以快照落库） |
| 配置开关（共 2 处 ConditionalOnProperty） | 支持 | `plugin.filesystem.enable`（客户端层，`matchIfMissing=true`，缺省开启）、`plugin.filesystem.storage-server.enable`+`mode`（服务端层，enable matchIfMissing + mode 分流，详见模块 README 开关表） |
| HTTP 端点 | 支持 | /ms/monitor/file-assets,/v2/file/collab（list/create/snapshot/snapshot/raw/versions/access/archive/restore/delete、`/{id}/events` SSE）,/v2/file/dir,/v2/file,/v2/file/upload-task,/simple,/task/{taskId}/chunk,/even… |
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

- ~~194 运行态 filesystem jar 与源码对齐，收敛 `/v2/file/upload` 重复 Handler~~（2026-12-22，证据：`mvn -o -q clean package -DskipTests` EXIT=0；新 jar 的 `javap` 显示 `FileObjectController` 仅含 `view`、无 `upload`；与相册 jar 同批部署后真实上传 200、匿名回显 200）
- ~~移除自研实时协同 hub，改由 Yjs + y-websocket 承担实时层~~（2026-12-18，证据：删除 `collab/FileCollabHub.java`、`/{id}/hub*` 四个端点与 `hubSeq/hubCtx` 参数、`FileSystemAutoConfiguration` 的 hub Bean、`FileStorageProperties.CollabPersistConfig.hubPath`；`mvn -o -q -pl spring-support-filesystem-starter -DskipTests compile` EXIT=0）
- ~~模块级总开关缺省开启：`plugin.filesystem.enable` 改 `matchIfMissing=true` + 属性默认 `true`~~（2026-12-16，证据：compile EXIT=0、8787 `/v2/file/dir` 回 405 证明路由已装配、18170 启动日志「文件服务器已挂载 /fs/*」）

- ~~补齐能力矩阵与开关清单~~（2026-12-14，证据：代码扫描 ConditionalOnProperty/@RequestMapping/SPI 索引）
- ~~门户测试 `FileStorageServerFilterPortalTest`~~（2026-12-14，证据：`mvn -o test` Tests run: 6, Failures: 0, Errors: 0, Skipped: 0；覆盖 206 原生下推/skip 双路、416、If-Range 回退、200 直吐、zip 流式可解）

## 5. 任务：进行中

- 服务器本地文件预览端点（2026-12-22 开始）：在 `/v2/file/dir` 目录浏览契约下增加受权限保护的本地文件预览，复用 `dir-list` 开关与路径边界；datasource 的 BulkImportDialog 通过真实鉴权请求转 Blob URL 交给 ReFilePicker。验证预览类型、大小上限、路径穿透与浏览器真实预览。
- 206/200 直吐与 zip 打包流式化（2026-12-14 开始，阻塞/下一步：`FileStorageServerFilter` 的 `copyAtMost` 分块拷贝 + `canPassthroughStream` 门禁已落盘且 `mvn -o -q compile` EXIT=0，门户测试 6/6 已过；真实对象存储后端运行时与浏览器验收未跑，补齐证据后移 §4）

## 6. 任务：未完成

- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）
- 206/200 直吐真实对象存储运行时与浏览器验收仍未单独完成（相册验收已真实验证单次上传/回显路径）

## 7. 上下文说明（大任务后必更新）

- **实时协同分层（2026-12-18 定版）**：本模块只保留「协同文档快照 + 版本 + SSE 变更通知」；实时同步由前端 `@pages/filesystem` 用 `yjs` + `y-websocket` 承担，y-websocket 服务端是独立 Node 进程（`ops/yjs-server.ps1`，默认 `127.0.0.1:19098`），**不在本模块内**。房间数据在 y-websocket 进程内存里，不落业务库；文档内容仍由前端自动保存成快照写入 `FileCollabStore`。
- **不要再把 hub 加回来**：`FileCollabController` 的写权限校验、版本乐观锁、SSE `changed/restore` 事件仍有效，前端编辑器（Excel/Word）靠它做「别人保存后重载/冲突提示」；实时 PDF 式 OT 已被移除，恢复它等于重建第二套协同（R4 重复实现）。
- **y-websocket 服务无鉴权**：只绑定回环、由前端同机连接；生产部署必须放在有鉴权的网关后，或与前端同机。房间名（`koi-shared-files`、`koi-shared-doc-<id>`）可被猜到，不要把私有文档放进共享房间清单（前端只发布 PUBLIC 文档，私有文档清单仍走本模块接口的权限过滤）。
- 关键类/入口：`support/server/FileStorageServerFilter.java`（6400+ 行类资源管理器过滤器：GET/HEAD/PUT/DELETE + Range + 预览转换 + 动作）、`support/template/FileStorageTemplate`、`support/task/UploadTaskManager`
- 当前有效口径：206/200 直吐与 zip 打包统一走 `copyAtMost(in, out, limit)` 分块拷贝（8KB 缓冲），禁止整读进堆（`readAllBytes`/`ByteArrayOutputStream` 整包）；需要整字节的转换链路（format=pdf/docx/xlsx、inner、图片处理）保持整读且不得走 passthrough（`canPassthroughStream` 门禁与 `canServeRange` 同源）
- 易踩坑：框架 `ServerResponse.resolveBody()` 中 `body` 优先、`rawOutput` 次之——流式写出后不得再 `setBody(byte[])`（会覆盖且堆峰值回弹）；`getOutputStream()` 写出后须 `response.end()` 收口；passthrough 失败的目录回退只认「能列出非空子项」（空结果不足以区分空目录与读取失败）
- 最近一次大任务结论：2026-12-14 完成 206/passthrough/zip 三条路径流式化（编译 EXIT=0），真实对象存储后端运行时未实测（§5 进行中）
- 2026-12-22 相册部署期间同步替换 filesystem jar：`FileObjectController` 的旧 `upload` 字节码已从运行态移除，common-service 的 `SysFileUploadController` 成为 `/v2/file/upload` 唯一映射；实测上传 200、匿名回显 200。
- 扩展文档（本模块，自动生成）：[`docs/architecture.md`](architecture.md)（架构图 + 使用流程）、[`docs/dependencies.md`](dependencies.md)（上游/下游/外部 starter）、[`docs/annotations.md`](annotations.md)（注解清单与用法）、[`docs/configuration.md`](configuration.md)（`@ConfigurationProperties` 全量字段）、[`docs/beans.md`](beans.md)（`@Bean` 清单与条件）

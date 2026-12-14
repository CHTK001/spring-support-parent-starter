模块：spring-support-filesystem-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-filesystem-starter｜构建：pom.xml｜最后更新：2026-12-14

## 1. 模块说明

- 一句话定位：
- 依赖方向：上游（本模块依赖）／下游（依赖本模块）
- 边界：归属本模块的业务／不归属（见规则.md R1/R2）
- 装配入口：
- 协作契约（与相邻模块）：

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 待扫描填充 | 未实测 | 待扫端点/入口后填真实功能行 |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| 待扫描填充 | - | - | spring-support-filesystem-starter | 未实测 | 待扫 `META-INF/extensions` 索引与 `@Spi` 后填 |

## 4. 任务：已完成

- 暂无

## 5. 任务：进行中

- 206/200 直吐与 zip 打包流式化（2026-12-14 开始，阻塞/下一步：`FileStorageServerFilter` 的 `copyAtMost` 分块拷贝 + `canPassthroughStream` 门禁已落盘且 `mvn -o -q compile` EXIT=0，真实对象存储后端运行时与浏览器验收未跑；补齐证据后移 §4）

## 6. 任务：未完成

- 功能矩阵与 SPI 矩阵待扫描填充（原因：模块文档新建；前置：扫端点/入口与 SPI 索引后逐行填依据）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：`support/server/FileStorageServerFilter.java`（6400+ 行类资源管理器过滤器：GET/HEAD/PUT/DELETE + Range + 预览转换 + 动作）、`support/template/FileStorageTemplate`、`support/task/UploadTaskManager`
- 当前有效口径：206/200 直吐与 zip 打包统一走 `copyAtMost(in, out, limit)` 分块拷贝（8KB 缓冲），禁止整读进堆（`readAllBytes`/`ByteArrayOutputStream` 整包）；需要整字节的转换链路（format=pdf/docx/xlsx、inner、图片处理）保持整读且不得走 passthrough（`canPassthroughStream` 门禁与 `canServeRange` 同源）
- 易踩坑：框架 `ServerResponse.resolveBody()` 中 `body` 优先、`rawOutput` 次之——流式写出后不得再 `setBody(byte[])`（会覆盖且堆峰值回弹）；`getOutputStream()` 写出后须 `response.end()` 收口；passthrough 失败的目录回退只认「能列出非空子项」（空结果不足以区分空目录与读取失败）
- 最近一次大任务结论：2026-12-14 完成 206/passthrough/zip 三条路径流式化（编译 EXIT=0），真实对象存储后端运行时未实测（§5 进行中）

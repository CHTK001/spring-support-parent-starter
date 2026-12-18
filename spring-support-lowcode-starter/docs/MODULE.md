模块：spring-support-lowcode-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-lowcode-starter｜构建：pom.xml｜最后更新：2026-12-16

# spring-support-lowcode-starter

## 1. 模块说明

低代码页面搭建的**后端存储与版本能力**：页面 schema（JSON 树）的增删改查、草稿修订、发布快照与渲染取数。

- 定位：给可视化搭建前端（`@pages/lowcode`）提供唯一的 schema 权威存储；页面渲染只读取已发布快照，编辑中的草稿不影响线上。
- 依赖方向：`spring-support-api-*`（部署壳，如 `spring-api-support-monitor-starter`）→ 本模块 → `utils-support-common-starter`（JSON/ReturnResult）。
- 边界：本模块**不做**可视化编辑器、不做物料组件实现、不做表单数据收集、不做鉴权（沿用宿主统一鉴权）。编辑器 UI 归 `vue-support-parent-starter/pages/lowcode`；页面访问入口与权限归宿主。
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` → `com.chua.starter.lowcode.configuration.LowcodeAutoConfiguration`。
- 协作契约：REST `/v2/lowcode/**`。schema 采用 `{ "type": "page", "items": [ { "id", "type", "props", "items" } ] }`，与 tmagic-editor 的 DSL 形状一致，便于后续把画布换成 `@tmagic/editor` 而不改存储。

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 页面 schema 落库（`sys_lowcode_page`，构造时幂等建表） | 支持 | `store/LowcodePageStore.java` 的 `ensureTable` |
| 分页查询（关键字/类型/状态，服务端分页） | 支持 | `GET /v2/lowcode/pages`，`LowcodePageService#list` |
| 新建/详情/保存草稿/删除 | 支持 | `POST /pages`、`GET /pages/{id}`、`PUT /pages/{id}`、`DELETE /pages/{id}` |
| 草稿修订号与状态回落 | 支持 | 每次保存 `version + 1`、`status = DRAFT`（`LowcodePageService#update`） |
| 发布快照 | 支持 | `POST /pages/{id}/publish`，冻结 `publishedSchema` / `publishedVersion` |
| 下线（清快照、保留草稿） | 支持 | `POST /pages/{id}/unpublish` |
| 渲染取数（只读已发布快照） | 支持 | `GET /pages/{id}/render`、`GET /render/{code}` |
| 发布历史（每次发布留快照，按版本倒序） | 支持 | `sys_lowcode_page_version`；`GET /pages/{id}/versions` |
| 回滚到历史版本（写回草稿，需再发布生效） | 支持 | `POST /pages/{id}/versions/{versionNo}/rollback` |
| 快照保留策略（每页条数 / 天数可配，当前发布版本永不删除） | 支持 | `LowcodeRetention` + `Store#pruneVersions`；`plugin.lowcode.retention.max-versions-per-page`（默认 20）、`max-age-days`（默认 180），`0` 不限制；发布后自动裁剪 |
| 查询当前保留策略 | 支持 | `GET /v2/lowcode/retention` |
| 编码唯一且不可修改 | 支持 | `LowcodePageService#create` 校验 `CODE_PATTERN` + `getByCode`；`update` 忽略请求里的 code |
| schema 合法性校验（JSON 对象根节点） | 支持 | `LowcodePageService#normalSchema`（`Json.validate` + `Json.fromJson`，数组/标量根节点转业务错误，不抛运行时异常） |
| 无 DataSource 时降级 | 支持（不装配） | 自动配置 `@ConditionalOnSingleCandidate(DataSource.class)`，跳过并告警，不伪造内存存储 |
| 真实链路（HTTP → 库 → 渲染） | 未实测 | 尚未部署到宿主实跑；编译证据见 §4 |
| 鉴权 | 支持（管理员） | 12 个端点均 `@Permission(role = {"ADMIN", "SUPER_ADMIN"})`（`LowcodePageController`），依赖 `spring-support-common-starter` 契约；宿主未接鉴权时由注解实现按宿主口径决定 |
| schema 版本历史（可回滚到任意历史版本） | 支持（发布快照） | 只记录发布过的版本，草稿的每次保存不建历史 |

## 3. SPI 支持矩阵

本模块无 SPI 提供与消费。依据：`grep -R "ServiceProvider\\|@Spi" spring-support-lowcode-starter/src` 命中 0。

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| 无 | - | - | - | - | 模块内无 `@Spi`、无 `META-INF/extensions` 索引 |

## 4. 任务：已完成

- ~~建立低代码后端 starter（schema 存储 / 草稿发布 / 渲染取数 / 自动配置 / 宿主依赖装配）~~（2026-12-16，证据：`mvn -o -q compile -pl spring-support-lowcode-starter` EXIT=0；`mvn -o -q install -pl spring-support-lowcode-starter -Dmaven.test.skip=true` EXIT=0）
- ~~父 POM 登记模块与 `dependencyManagement`；monitor 部署壳与 api 根 POM 声明依赖~~（2026-12-16，证据：`spring-support-parent-starter/pom.xml`、`spring-support-api-starter/pom.xml`、`spring-api-support-monitor-starter/pom.xml` 三处改动）
- ~~管理端点鉴权收敛为管理员（ADMIN / SUPER_ADMIN）~~（2026-12-16，证据：`LowcodePageController` 9 个方法 `@Permission`；加 `spring-support-common-starter` 依赖后 `mvn -o -q compile -pl spring-support-lowcode-starter` EXIT=0）
- ~~门户测试 `LowcodePageServiceTest`（10 项：默认值/编码校验/重复编码/schema 校验/修订与草稿回落/发布快照/未发布渲染拒绝/下线清快照/过滤分页/删除不存在）~~（2026-12-16，证据：`mvn -o test -pl spring-support-lowcode-starter` → `Tests run: 10, Failures: 0, Errors: 0, Skipped: 0`，BUILD SUCCESS）
- ~~发布历史与回滚（`sys_lowcode_page_version`、`GET /pages/{id}/versions`、`POST /pages/{id}/versions/{n}/rollback`，回滚只改草稿）~~（2026-12-17，证据：`Tests run: 11` 全绿，新增用例 `publishRecordsVersionAndRollbackRestoresDraft`；`mvn -o -q install` 后 jar 内含 `LowcodePageVersion.class`）
- ~~快照保留策略（每页保留条数 + 保留天数可配，发布后自动裁剪，当前发布版本永不删除）~~（2026-12-17，证据：`LowcodeRetention` + `pruneVersions`；`Tests run: 14, Failures: 0, Errors: 0, Skipped: 0`，新增 `retentionKeepsOnlyNewestVersions` / `retentionPrunesSnapshotsOlderThanAge` / `retentionNeverDeletesCurrentPublishedVersion`；`GET /v2/lowcode/retention`）

- ~~部署到 194 monitor 宿主（jar 进 `D:\monitor\upgrade-20261202\lib`，不重建 fat jar）~~（2026-12-17，证据：jar SHA256 `94AE81A5…7EB47` 双端一致；boot.log 中 PID 40856 / 30804 / 49444 均出现 `[lowcode] 装配页面存储`、`快照保留策略`、`已装配管理端点 /v2/lowcode/**`；`/actuator/mappings` 含 `LowcodePageController#rollback` 等全部映射；真实登录 `POST /v2/user/login` 返回 `00000`（admin/ADMIN））

## 5. 任务：进行中

- 页面级真实链路验收（开始 2026-12-17）：两项前置未满足，均在 194 侧而非本模块——① 共享 8848 仍是旧生产构建（根 HTML 引 `/assets/*.js`），没有 `/grp-lowcode` 路由；② 194 登录 `POST /v2/user/login` 虽回 `00000`，但 `data` 只有 `tokenType/userInfo/expires`、**没有 `accessToken`**，而前端 `ReLoginForm` 要求 `result.accessToken`，因此浏览器登录无法进入后台。待属主重建 8848 且登录恢复出 token 后，用 `temp/lowcode-accept/` 下的探针补页面级验收。

## 6. 任务：未完成

- 表单数据收集（FORM 类型的提交/回收）：需要单独的提交接口、数据表与权限口径，尚未设计。
- 物料清单服务端化：物料清单目前在前端 `pages/lowcode/src/materials.ts` 静态声明；如需按租户/权限裁剪物料，需要服务端下发。
- 公开渲染壳：`/v2/lowcode/render/{code}` 目前同样要求管理员；对外发布页若要匿名访问，必须另定鉴权口径（`@TokenForIgnore` + 访问令牌/回环限制），不得直接放开。

## 7. 上下文说明（大任务后必更新）

- 关键类：`LowcodePageStore`（JDBC，裸 `DataSource`，不依赖 MyBatis，构造即建表）、`LowcodePageRepository`（仓储契约，业务只依赖它，测试可用内存实现替换）、`LowcodePageService`（全部业务规则）、`LowcodePageController`（`/v2/lowcode`）、`LowcodeAutoConfiguration`。
- 当前有效口径：渲染只读 `publishedSchema`；`publishedVersion = 0` 表示从未发布，渲染返回业务错误而不是空页面；保存后 `status` 一律回落 `DRAFT`（有未发布改动）。快照保留策略 `plugin.lowcode.retention.max-versions-per-page`（默认 20）/ `max-age-days`（默认 180），`0` 不限制；裁剪在发布后执行，且永远跳过当前 `publishedVersion`（哪怕它超龄）。
- 易踩坑：`ensureTable` 的失败只 WARN（数据源未就绪不拖垮启动），此时页面「能进不能存」；`save` 用「先查后插/更」而非 `ON DUPLICATE KEY`，并发创建同 code 依赖 `uk_lowcode_page_code` 唯一键兜底（会抛保存失败，属业务可读错误）；`pruneVersions` 失败只 WARN、不阻断发布（快照多留几条优于发布失败），代价是磁盘需要人工关注。
- 最近一次大任务结论：模块已部署到 194（jar 在 `D:\monitor\upgrade-20261202\lib`，030804/49444 等新进程都加载了它），`/actuator/mappings` 与真实登录均验证通过；页面级逐控件验收仍待共享 8848 重建（当前是旧生产构建）。门户测试 14/14（`LowcodePageServiceTest`）。测试顺带修出一个真实缺陷：schema 根节点是数组/标量时 `Json.fromJson` 抛 `RuntimeException`，此前会让接口变 500，现统一转 `LowcodeException`（可读业务错误）。发布历史、回滚、保留策略均已实现；前端 `@pages/lowcode` 已接入 monitor 宿主路由与 `/v2` 代理，设计器历史弹窗展示当前保留策略。
- 扩展文档（本模块，自动生成）：[`docs/architecture.md`](architecture.md)（架构图 + 使用流程）、[`docs/dependencies.md`](dependencies.md)（上游/下游/外部 starter）、[`docs/annotations.md`](annotations.md)（注解清单与用法）、[`docs/configuration.md`](configuration.md)（`@ConfigurationProperties` 全量字段）、[`docs/beans.md`](beans.md)（`@Bean` 清单与条件）

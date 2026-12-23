模块：spring-support-datasearch-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-datasearch-starter｜构建：pom.xml｜最后更新：2026-12-23

## 1. 模块说明

- 一句话定位：公共数据查询与供应商价格/指标 SPI：六组 `/v2/*` 公共端点（含 2026-12-23 新增的无 Key 影音检索 `/v2/media/search`）+ 四十余 SPI 注解实现（见 §2/§3）。
- 依赖方向：上游以本模块配置与 SPI 实现为准；下游：宿主引入依赖即获得端点，不要求 `@ComponentScan` 覆盖本包（配置类 javadoc 明示）。
- 边界：归属本模块的是公共查询端点（天气/定位/台风/汇率/节假日）与 pricing/metrics/credit SPI 实现；不归属业务台账与渠道规则（见 R1/R2，消费方只调契约）。**IP 归属地（`/v2/ip/lookup`）已迁到 `spring-support-ip-starter`**——它与登录审计、用户资料、AI 用量共用同一个解析服务与结果缓存，本模块不再持有任何 IP 解析实现。
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 登记 `DataSearchServiceConfiguration`（单行，实测）；`@ConditionalOnProperty(PROPERTY_PREFIX, "enabled", ...)` 门控（配置类 L44）。
- 协作契约（与相邻模块）：SPI 按名取用走 utils `ServiceProvider` 索引（§3 注解扫描行仅为发现清单，实现类以索引为准）；端点前缀与 §2 五组一致。

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关（共 1 处 ConditionalOnProperty） | 支持 | enabled（详见模块 README 开关表） |
| HTTP 端点 | 支持 | /v2/exchange-rate,/v2/holiday,/v2/location,/v2/typhoon,/v2/weather,/v2/media |
| `/v2/media/search` 影音检索 | 支持 | `MediaV2Controller` + `MediaSearchServiceImpl`（`@TokenForIgnore` 匿名可访问；`category=music` 先走 utils `MusicSourceProvider` SPI（QQ音乐实测命中，共 45633 条）回落 iTunes Search，`movie` 走豆瓣 `subject_suggest`（中英文均命中，iTunes `media=movie` 全店面 0 条仅作备选），`tv` 走 TVmaze；上游无数据返回空列表 + `unavailableReason`，不返回演示数据）。验收：`temp/software-lib-check/media-probe.txt` 7/7、194 HTTP `verify-media-http-194.txt` 5/5、8848 浏览器 19/19 |
| `/v2/ip/lookup` 归属地查询 | 不支持 | 已迁至 `spring-support-ip-starter`（`IpResolveService` + `IpLookupV2Controller`），本模块源码零命中 |
| SPI 提供（Spi 注解） | 支持 | 注解名：100milionseek、agnes、aihubmix、anthropic、billing、chatgpt、coarena、commandcode、copilot、custom、deepseek、expression、grok-cli、host、minimax、minimax-platform、mistral、modelscope、moonshot、moss、new-api、ollama、openai、opencode、opencode-console、openrouter、ppio、qianfan、registry、runcrate、sensenova、shusheng、stepfun、sub2api、tokenrhythm、trae-cn、volc-plan、xai、xiaomi-mimo、zai |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| （注解） | 100milionseek | 见源码 Spi 注解 100milionseek | spring-support-datasearch-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | agnes | 见源码 Spi 注解 agnes | spring-support-datasearch-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | aihubmix | 见源码 Spi 注解 aihubmix | spring-support-datasearch-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | anthropic | 见源码 Spi 注解 anthropic | spring-support-datasearch-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | billing | 见源码 Spi 注解 billing | spring-support-datasearch-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | chatgpt | 见源码 Spi 注解 chatgpt | spring-support-datasearch-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | coarena | 见源码 Spi 注解 coarena | spring-support-datasearch-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | commandcode | 见源码 Spi 注解 commandcode | spring-support-datasearch-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | copilot | 见源码 Spi 注解 copilot | spring-support-datasearch-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | custom | 见源码 Spi 注解 custom | spring-support-datasearch-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | deepseek | 见源码 Spi 注解 deepseek | spring-support-datasearch-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | expression | 见源码 Spi 注解 expression | spring-support-datasearch-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | grok-cli | 见源码 Spi 注解 grok-cli | spring-support-datasearch-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | host | 见源码 Spi 注解 host | spring-support-datasearch-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | minimax | 见源码 Spi 注解 minimax | spring-support-datasearch-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | minimax-platform | 见源码 Spi 注解 minimax-platform | spring-support-datasearch-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | mistral | 见源码 Spi 注解 mistral | spring-support-datasearch-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | modelscope | 见源码 Spi 注解 modelscope | spring-support-datasearch-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | moonshot | 见源码 Spi 注解 moonshot | spring-support-datasearch-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | moss | 见源码 Spi 注解 moss | spring-support-datasearch-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | new-api | 见源码 Spi 注解 new-api | spring-support-datasearch-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | ollama | 见源码 Spi 注解 ollama | spring-support-datasearch-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | openai | 见源码 Spi 注解 openai | spring-support-datasearch-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | opencode | 见源码 Spi 注解 opencode | spring-support-datasearch-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | opencode-console | 见源码 Spi 注解 opencode-console | spring-support-datasearch-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | openrouter | 见源码 Spi 注解 openrouter | spring-support-datasearch-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | ppio | 见源码 Spi 注解 ppio | spring-support-datasearch-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | qianfan | 见源码 Spi 注解 qianfan | spring-support-datasearch-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | registry | 见源码 Spi 注解 registry | spring-support-datasearch-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | runcrate | 见源码 Spi 注解 runcrate | spring-support-datasearch-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | sensenova | 见源码 Spi 注解 sensenova | spring-support-datasearch-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | shusheng | 见源码 Spi 注解 shusheng | spring-support-datasearch-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | stepfun | 见源码 Spi 注解 stepfun | spring-support-datasearch-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | sub2api | 见源码 Spi 注解 sub2api | spring-support-datasearch-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | tokenrhythm | 见源码 Spi 注解 tokenrhythm | spring-support-datasearch-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | trae-cn | 见源码 Spi 注解 trae-cn | spring-support-datasearch-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | volc-plan | 见源码 Spi 注解 volc-plan | spring-support-datasearch-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | xai | 见源码 Spi 注解 xai | spring-support-datasearch-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | xiaomi-mimo | 见源码 Spi 注解 xiaomi-mimo | spring-support-datasearch-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | zai | 见源码 Spi 注解 zai | spring-support-datasearch-starter | 支持 | 代码扫描 Spi 注解 |

## 4. 任务：已完成

- ~~补齐能力矩阵与开关清单~~（2026-12-14，证据：代码扫描 ConditionalOnProperty/@RequestMapping/SPI 索引）
- ~~§7 空槽随质量审计补齐~~（2026-12-15，证据：`DataSearchServiceConfiguration` 源码与 imports 单行实测；`temp/module-quality-report.txt`）
- ~~新增无 Key 影音检索 `/v2/media/search`（音乐/电影/剧集）~~（2026-12-23，证据：`MediaSearchServiceImpl` 真链路探针 7/7（`temp/software-lib-check/media-probe.txt`）；194 部署 `spring-support-datasearch-starter-4.0.0.51.jar`（967539 B，备份 `.bak-media-20261223-102656`）后 HTTP 真链路 5/5（QQ音乐/豆瓣电影/豆瓣电影英文/TVmaze/非法分类）；8848 浏览器 19/19 覆盖三类真点；`mvn -o -q package -DskipTests` EXIT=0；主报告 `D:\ch\验收报告\04-系统\软件资源维护模块部署与验收\软件资源维护模块部署与验收.md` §20.18）

## 5. 任务：进行中

- 暂无

## 6. 任务：未完成

- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：`DataSearchServiceConfiguration`（imports 单行，`PROPERTY_PREFIX` + `enabled` 门控）、五组控制器（`/v2/exchange-rate|holiday|location|typhoon|weather`）、§3 四十余 `@Spi` 实现（注解名即别名，规范化大写）。
- 当前有效口径：引入依赖即生效（不依赖宿主扫本包，配置类注释明示）；SPI 可达性须过索引/同包/Spring 三路径核验，注解扫描行不等于运行可达（见 §6）。
- 与 IP 归属地的边界：`/v2/ip/lookup` 已迁到 `spring-support-ip-starter`，本模块不再持有 IP 解析实现；旧 `IpLookupDataService` / `IpLookupV2Controller` 已删除，宿主里若再有旧同路径控制器（`/v2/ip`）需自行保留一处或删除，避免 `Ambiguous handler methods`。
- 易踩坑：§3 为注解扫描清单，实现类列写「见源码」——迁包/改名时先核 `META-INF/extensions` 索引行与类 FQN 一致，漏登记则按名取用静默回落默认/空。
- 最近一次大任务结论（2026-12-23）：新增 `GET /v2/media/search?category=&keyword=&limit=&country=`（`MediaV2Controller` / `MediaSearchService` / `impl/MediaSearchServiceImpl` / `pojo/media/MediaSearchVO`、`MediaItemVO`，`DataSearchServiceConfiguration` 注册两个 Bean；`@TokenForIgnore` 匿名可访问）。数据源全部免 Key：音乐优先复用 utils `MusicSourceProvider` SPI（QQ音乐，失败回落 iTunes Search API）；电影用豆瓣公开建议接口 `movie.douban.com/j/subject_suggest?q=`（仅 title/img/year/url/id，无评分/简介，界面按 `—` 展示；iTunes `media=movie` 在 CN/US/GB/TW/HK 实测恒 0 条）；剧集用 TVmaze `api.tvmaze.com/search/shows?q=`。`limit` 归一 1..50（默认 20）；`country` 仅 iTunes 生效。非法分类/空关键字返回 `total=0` + `unavailableReason`，不抛异常、不造假数据。坑：`ClientResponse` 方法名是 `getStatusCode()` 不是 `getCode()`；194 部署后判活须 PID 创建时间晚于 jar 替换时间。
- 最近一次大任务结论（2026-12-15）：质量审计补齐 §1 与 §7 四槽（证据：`DataSearchServiceConfiguration.java` L44 门控与 imports 单行实测）。
- 扩展文档（本模块，自动生成）：[`docs/architecture.md`](architecture.md)（架构图 + 使用流程）、[`docs/dependencies.md`](dependencies.md)（上游/下游/外部 starter）、[`docs/annotations.md`](annotations.md)（注解清单与用法）、[`docs/configuration.md`](configuration.md)（`@ConfigurationProperties` 全量字段）、[`docs/beans.md`](beans.md)（`@Bean` 清单与条件）

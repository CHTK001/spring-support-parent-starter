模块：spring-support-datasearch-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-datasearch-starter｜构建：pom.xml｜最后更新：2026-12-14

## 1. 模块说明

- 一句话定位：
- 依赖方向：上游（本模块依赖）／下游（依赖本模块）
- 边界：归属本模块的业务／不归属（见规则.md R1/R2）
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（类名以模块资源为准）
- 协作契约（与相邻模块）：

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关（共 1 处 ConditionalOnProperty） | 支持 | enabled（详见模块 README 开关表） |
| HTTP 端点 | 支持 | /v2/exchange-rate,/v2/holiday,/v2/ip,/v2/location,/v2/typhoon,/v2/weather |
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

## 5. 任务：进行中

- 暂无

## 6. 任务：未完成

- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：
- 当前有效口径：
- 易踩坑：
- 最近一次大任务结论：

# spring-support-ai-training-starter · 配置项

> 从 `@ConfigurationProperties` 自动抽取（2026-12-18）。无该注解时本模块没有可绑定配置，行为由代码常量或上游 starter 决定。

## `plugin.ai.training`（TrainProperties，spring-support-ai-training-starter/src/main/java/com/chua/starter/ai/training/support/config/TrainProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `enabled` | `boolean` | `true` |
| `maxSize` | `int` | `3000` |
| `modelPath` | `String` | `DEFAULT_BASE_DIR + File.separator + "resnet50_dl4j_inference.v3.zip"` |
| `dataRootPath` | `String` | `DEFAULT_BASE_DIR + File.separator + "image_root" + File.separator` |
| `savePath` | `String` | `DEFAULT_BASE_DIR + File.separator + "modelv2" + File.separator` |
| `uploadPath` | `String` | `DEFAULT_BASE_DIR + File.separator` |

```yaml
plugin.ai.training:
  enabled: true
  maxSize: 3000
  modelPath: DEFAULT_BASE_DIR + File.separator + "resnet50_dl4j_inference.v3.zip"
  dataRootPath: DEFAULT_BASE_DIR + File.separator + "image_root" + File.separator
  savePath: DEFAULT_BASE_DIR + File.separator + "modelv2" + File.separator
  uploadPath: DEFAULT_BASE_DIR + File.separator
```

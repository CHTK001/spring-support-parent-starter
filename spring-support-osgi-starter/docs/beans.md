# spring-support-osgi-starter · Spring Bean 清单

> 从 `@Configuration` / `@AutoConfiguration` 类中的 `@Bean` 方法自动抽取（2026-12-18）。条件装配的生效判断以宿主环境为准。

| Bean 名称 | 返回类型 | 声明类 | 条件 | 位置 |
| --- | --- | --- | --- | --- |
| `osgiLauncher` | `FelixOsgiLauncher` | OsgiAutoConfiguration | — | spring-support-osgi-starter/src/main/java/com/chua/starter/osgi/configuration/OsgiAutoConfiguration.java:112 |
| `bundleDeployWatcher` | `BundleDeployWatcher` | OsgiAutoConfiguration | `@ConditionalOnProperty(prefix = "plugin.osgi.deploy", name = "enabled", havingValue = "true")` | spring-support-osgi-starter/src/main/java/com/chua/starter/osgi/configuration/OsgiAutoConfiguration.java:132 |
| `sourceExtensionScheduler` | `SourceExtensionScheduler` | OsgiAutoConfiguration | `@ConditionalOnProperty(prefix = "plugin.osgi.source", name = "enabled",` | spring-support-osgi-starter/src/main/java/com/chua/starter/osgi/configuration/OsgiAutoConfiguration.java:162 |
| `gogoSshShellServer` | `GogoSshShellServer` | OsgiAutoConfiguration | `@ConditionalOnProperty(prefix = "plugin.osgi.shell", name = "enabled", havingValue = "true")` | spring-support-osgi-starter/src/main/java/com/chua/starter/osgi/configuration/OsgiAutoConfiguration.java:235 |
| `osgiBeanDefinitionRegister` | `OsgiBeanDefinitionRegister` | OsgiAutoConfiguration | — | spring-support-osgi-starter/src/main/java/com/chua/starter/osgi/configuration/OsgiAutoConfiguration.java:273 |
| `osgiServiceInfoContributor` | `ServiceInfoContributor` | OsgiAutoConfiguration | — | spring-support-osgi-starter/src/main/java/com/chua/starter/osgi/configuration/OsgiAutoConfiguration.java:307 |
| `osgiStatsCollector` | `OsgiStatsCollector` | OsgiAutoConfiguration | `@ConditionalOnClass(name = "org.springframework.web.bind.annotation.RestController")`<br>`@ConditionalOnProperty(prefix = "plugin.osgi.endpoint", name = "enabled", havingValue = "true")` | spring-support-osgi-starter/src/main/java/com/chua/starter/osgi/configuration/OsgiAutoConfiguration.java:323 |
| `osgiStateEventBridge` | `OsgiStateEventBridge` | OsgiAutoConfiguration | — | spring-support-osgi-starter/src/main/java/com/chua/starter/osgi/configuration/OsgiAutoConfiguration.java:344 |
| `osgiMonitorController` | `OsgiMonitorController` | OsgiAutoConfiguration | `@ConditionalOnClass(name = "org.springframework.web.bind.annotation.RestController")`<br>`@ConditionalOnProperty(prefix = "plugin.osgi.endpoint", name = "enabled", havingValue = "true")` | spring-support-osgi-starter/src/main/java/com/chua/starter/osgi/configuration/OsgiAutoConfiguration.java:365 |
| `osgiServicePublisher` | `OsgiServicePublisher` | OsgiServicePublisherAutoConfiguration | `@ConditionalOnMissingBean(OsgiServicePublisher.class)` | spring-support-osgi-starter/src/main/java/com/chua/starter/osgi/configuration/OsgiServicePublisherAutoConfiguration.java:47 |
| `osgiSpiBeanPublisher` | `OsgiSpiBeanPublisher` | OsgiServicePublisherAutoConfiguration | `@ConditionalOnProperty(prefix = "plugin.osgi", name = "server.enabled", havingValue = "true")` | spring-support-osgi-starter/src/main/java/com/chua/starter/osgi/configuration/OsgiServicePublisherAutoConfiguration.java:60 |
| `bundleSpiAutoPublisher` | `BundleSpiAutoPublisher` | OsgiServicePublisherAutoConfiguration | `@ConditionalOnExpression("${plugin.osgi.enabled:true} and ${plugin.osgi.server.enabled:false}")` | spring-support-osgi-starter/src/main/java/com/chua/starter/osgi/configuration/OsgiServicePublisherAutoConfiguration.java:78 |
| `osgiHandlerAdapter` | `OsgiHandlerAdapter` | OsgiWebAutoConfiguration | — | spring-support-osgi-starter/src/main/java/com/chua/starter/osgi/configuration/OsgiWebAutoConfiguration.java:36 |
| `osgiRequestMappingHandlerMapping` | `OsgiRequestMappingHandlerMapping` | OsgiWebAutoConfiguration | — | spring-support-osgi-starter/src/main/java/com/chua/starter/osgi/configuration/OsgiWebAutoConfiguration.java:50 |
| `osgiLogEventBridge` | `OsgiLogPublisher` | OsgiRealtimeConfiguration | `@ConditionalOnMissingBean(OsgiLogPublisher.class)` | spring-support-osgi-starter/src/main/java/com/chua/starter/osgi/support/realtime/OsgiRealtimeConfiguration.java:43 |

共 **15** 个 `@Bean`。宿主可用 `ApplicationContext#getBeanNamesForType` 复核实际装配结果。

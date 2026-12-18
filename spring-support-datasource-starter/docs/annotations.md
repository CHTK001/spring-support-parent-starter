# 自定义注解说明

> 本文件由 `ops/gen-annotation-docs.ps1` 生成，列出本模块 `src/main/java` 下声明的自定义注解。
> 语义、默认值与约束以源码 javadoc 为准；修改注解后请重新生成。

| 注解 | 包 | Target | Retention | 说明 | 源码 |
| --- | --- | --- | --- | --- | --- |
| @DS | com.chua.starter.datasource.annotation | @Target({ElementType.TYPE, ElementType.METHOD}) | @Retention(RetentionPolicy.RUNTIME) | 数据源切换注解 | src/main/java/com/chua/starter/datasource/annotation/DS.java |
| @DSTransactional | com.chua.starter.datasource.annotation | @Target({ElementType.TYPE, ElementType.METHOD}) | @Retention(RetentionPolicy.RUNTIME) | - | src/main/java/com/chua/starter/datasource/annotation/DSTransactional.java |
| @MaterializedRefresh | com.chua.starter.datasource.annotation | @Target({ElementType.TYPE, ElementType.METHOD}) | @Retention(RetentionPolicy.RUNTIME) | 手动触发物理化副本刷新。 | src/main/java/com/chua/starter/datasource/annotation/MaterializedRefresh.java |
| @MaterializedRoute | com.chua.starter.datasource.annotation | @Target({ElementType.TYPE, ElementType.METHOD}) | @Retention(RetentionPolicy.RUNTIME) | 开启 SQL 物理化路由。 | src/main/java/com/chua/starter/datasource/annotation/MaterializedRoute.java |

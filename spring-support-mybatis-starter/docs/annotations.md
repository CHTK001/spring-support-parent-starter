# 自定义注解说明

> 本文件由 `ops/gen-annotation-docs.ps1` 生成，列出本模块 `src/main/java` 下声明的自定义注解。
> 语义、默认值与约束以源码 javadoc 为准；修改注解后请重新生成。

| 注解 | 包 | Target | Retention | 说明 | 源码 |
| --- | --- | --- | --- | --- | --- |
| @AutoFill | com.chua.starter.mybatis.annotations | @Target({ElementType.TYPE}) | @Retention(RUNTIME) | 自动填充注解，用于标记需要自动填充的实体类 | src/main/java/com/chua/starter/mybatis/annotations/AutoFill.java |
| @DataScope | com.chua.starter.mybatis.annotations | @Target({ElementType.METHOD, ElementType.TYPE}) | @Retention(RetentionPolicy.RUNTIME) | 数据权限注解 | src/main/java/com/chua/starter/mybatis/annotations/DataScope.java |
| @DeleteOnlySelfOnMapper | com.chua.starter.mybatis.annotations | @Target(ElementType.TYPE) | @Retention(RetentionPolicy.RUNTIME) | 删除操作仅限本表自身注解 | src/main/java/com/chua/starter/mybatis/annotations/DeleteOnlySelfOnMapper.java |

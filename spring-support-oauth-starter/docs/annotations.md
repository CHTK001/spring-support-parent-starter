# 自定义注解说明

> 本文件由 `ops/gen-annotation-docs.ps1` 生成，列出本模块 `src/main/java` 下声明的自定义注解。
> 语义、默认值与约束以源码 javadoc 为准；修改注解后请重新生成。

| 注解 | 包 | Target | Retention | 说明 | 源码 |
| --- | --- | --- | --- | --- | --- |
| @Extension | com.chua.starter.oauth.client.support.annotation | @Target(ElementType.TYPE) | @Retention(RetentionPolicy.RUNTIME) | 扩展注解，用于标识扩展点类型 | src/main/java/com/chua/starter/oauth/client/support/annotation/Extension.java |
| @FingerprintCheck | com.chua.starter.oauth.client.support.annotation | @Target({ElementType.METHOD, ElementType.TYPE}) | @Retention(RetentionPolicy.RUNTIME) | 浏览器指纹验证注解 | src/main/java/com/chua/starter/oauth/client/support/annotation/FingerprintCheck.java |
| @LoginType | com.chua.starter.oauth.client.support.annotation | @Target(ElementType.TYPE) | @Retention(RetentionPolicy.RUNTIME) | 登录类型注解，用于标识不同的登录方式 | src/main/java/com/chua/starter/oauth/client/support/annotation/LoginType.java |
| @TokenForType | com.chua.starter.oauth.client.support.annotation | @Target({ElementType.METHOD, ElementType.TYPE}) | @Retention(RetentionPolicy.RUNTIME) | 解析参数 (头部: application/json) | src/main/java/com/chua/starter/oauth/client/support/annotation/TokenForType.java |
| @TokenValue | com.chua.starter.oauth.client.support.annotation | @Target(ElementType.PARAMETER) | @Retention(RetentionPolicy.RUNTIME) | 解析参数 (头部: application/json) | src/main/java/com/chua/starter/oauth/client/support/annotation/TokenValue.java |
| @UserValue | com.chua.starter.oauth.client.support.annotation | @Target(ElementType.PARAMETER) | @Retention(RetentionPolicy.RUNTIME) | 解析参数 (头部: application/json) | src/main/java/com/chua/starter/oauth/client/support/annotation/UserValue.java |
| @VerifyFingerprint | com.chua.starter.oauth.client.support.annotation | @Target({ElementType.METHOD, ElementType.TYPE}) | @Retention(RetentionPolicy.RUNTIME) | 浏览器指纹验证注解 | src/main/java/com/chua/starter/oauth/client/support/annotation/VerifyFingerprint.java |

# 自定义注解说明

> 本文件由 `ops/gen-annotation-docs.ps1` 生成，列出本模块 `src/main/java` 下声明的自定义注解。
> 语义、默认值与约束以源码 javadoc 为准；修改注解后请重新生成。

| 注解 | 包 | Target | Retention | 说明 | 源码 |
| --- | --- | --- | --- | --- | --- |
| @ApiAggregate | com.chua.starter.common.support.api.annotations | @Target({ElementType.METHOD}) | @Retention(RetentionPolicy.RUNTIME) | 接口聚合注解：标在「只接受集合入参」的 Service / Controller 方法上， | src/main/java/com/chua/starter/common/support/api/annotations/ApiAggregate.java |
| @ApiDeprecated | com.chua.starter.common.support.api.annotations | @Target({ElementType.METHOD, ElementType.TYPE}) | @Retention(RetentionPolicy.RUNTIME) | - | src/main/java/com/chua/starter/common/support/api/annotations/ApiDeprecated.java |
| @ApiFeature | com.chua.starter.common.support.api.annotations | @Target({ElementType.METHOD, ElementType.TYPE}) | @Retention(RetentionPolicy.RUNTIME) | - | src/main/java/com/chua/starter/common/support/api/annotations/ApiFeature.java |
| @ApiFieldCrypto | com.chua.starter.common.support.api.annotations | @Target(ElementType.FIELD) | @Retention(RetentionPolicy.RUNTIME) | - | src/main/java/com/chua/starter/common/support/api/annotations/ApiFieldCrypto.java |
| @ApiFieldCryptoKey | com.chua.starter.common.support.api.annotations | @Target(ElementType.FIELD) | @Retention(RetentionPolicy.RUNTIME) | 字段加密密钥标记注解 | src/main/java/com/chua/starter/common/support/api/annotations/ApiFieldCryptoKey.java |
| @ApiFieldIgnore | com.chua.starter.common.support.api.annotations | @Target({ElementType.FIELD}) | @Retention(RetentionPolicy.RUNTIME) | - | src/main/java/com/chua/starter/common/support/api/annotations/ApiFieldIgnore.java |
| @ApiFieldPrivacyEncrypt | com.chua.starter.common.support.api.annotations | @Target(ElementType.FIELD) | @Retention(RetentionPolicy.RUNTIME) | - | src/main/java/com/chua/starter/common/support/api/annotations/ApiFieldPrivacyEncrypt.java |
| @ApiGray | com.chua.starter.common.support.api.annotations | @Target({ElementType.METHOD}) | @Retention(RetentionPolicy.RUNTIME) | - | src/main/java/com/chua/starter/common/support/api/annotations/ApiGray.java |
| @ApiGroup | com.chua.starter.common.support.api.annotations | @Target({ElementType.METHOD}) | @Retention(RetentionPolicy.RUNTIME) | - | src/main/java/com/chua/starter/common/support/api/annotations/ApiGroup.java |
| @ApiInternal | com.chua.starter.common.support.api.annotations | @Target({ElementType.METHOD, ElementType.TYPE}) | @Retention(RetentionPolicy.RUNTIME) | - | src/main/java/com/chua/starter/common/support/api/annotations/ApiInternal.java |
| @ApiMock | com.chua.starter.common.support.api.annotations | @Target({ElementType.METHOD}) | @Retention(RetentionPolicy.RUNTIME) | API Mock 数据注解 | src/main/java/com/chua/starter/common/support/api/annotations/ApiMock.java |
| @ApiPlatform | com.chua.starter.common.support.api.annotations | @Target({ElementType.METHOD, ElementType.TYPE}) | @Retention(RetentionPolicy.RUNTIME) | - | src/main/java/com/chua/starter/common/support/api/annotations/ApiPlatform.java |
| @ApiProfile | com.chua.starter.common.support.api.annotations | @Target({ElementType.METHOD, ElementType.TYPE}) | @Retention(RetentionPolicy.RUNTIME) | - | src/main/java/com/chua/starter/common/support/api/annotations/ApiProfile.java |
| @ApiReturnFormatIgnore | com.chua.starter.common.support.api.annotations | @Target({ElementType.METHOD, ElementType.TYPE}) | @Retention(RetentionPolicy.RUNTIME) | - | src/main/java/com/chua/starter/common/support/api/annotations/ApiReturnFormatIgnore.java |
| @ApiVersion | com.chua.starter.common.support.api.annotations | @Target({ElementType.METHOD, ElementType.TYPE}) | @Retention(RetentionPolicy.RUNTIME) | - | src/main/java/com/chua/starter/common/support/api/annotations/ApiVersion.java |
| @Crypto | com.chua.starter.common.support.annotations | @Target(ElementType.FIELD) | @Retention(RetentionPolicy.RUNTIME) | 加密 | src/main/java/com/chua/starter/common/support/annotations/Crypto.java |
| @Permission | com.chua.starter.common.support.annotations | @Target({ElementType.METHOD, ElementType.TYPE}) | @Retention(RetentionPolicy.RUNTIME) | 权限注解 | src/main/java/com/chua/starter/common/support/annotations/Permission.java |
| @RequestParamMapping | com.chua.starter.common.support.annotations | @Target({ElementType.PARAMETER, ElementType.FIELD}) | @Retention(RetentionPolicy.RUNTIME) | 请求参数映射注解 | src/main/java/com/chua/starter/common/support/annotations/RequestParamMapping.java |
| @SysLog | com.chua.starter.common.support.annotations | @Target({ElementType.METHOD}) | @Retention(RetentionPolicy.RUNTIME) | 操作日志注解 | src/main/java/com/chua/starter/common/support/annotations/SysLog.java |
| @TokenForIgnore | com.chua.starter.common.support.api.annotation | @Target({ElementType.METHOD, ElementType.TYPE}) | @Retention(RetentionPolicy.RUNTIME) | 令牌忽略注解。 | src/main/java/com/chua/starter/common/support/api/annotation/TokenForIgnore.java |
| @UserLog | com.chua.starter.common.support.annotations | @Target({ElementType.METHOD}) | @Retention(RetentionPolicy.RUNTIME) | 用户操作日志注解 | src/main/java/com/chua/starter/common/support/annotations/UserLog.java |
| @Watch | com.chua.starter.common.support.watch | @Target({ElementType.METHOD, ElementType.TYPE}) | @Retention(RetentionPolicy.RUNTIME) | 方法追踪注解 | src/main/java/com/chua/starter/common/support/watch/Watch.java |

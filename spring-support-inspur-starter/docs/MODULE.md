模块：spring-support-inspur-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-inspur-starter｜构建：pom.xml｜最后更新：2026-12-17

## 1. 模块说明

- **定位**：浪潮云 OpenAPI 的**出站客户端**——用浪潮云颁发的 AK/SK 对每个请求签名（`x-sign/x-secret-id/x-time/x-random/x-sign-algorithm`）后调用其 OpenAPI；纯 Java，无 Spring 依赖。
- **给谁用**：需要把数据推给浪潮云或从浪潮云拉取的业务；不是入站鉴权（那是 `AccountApiCredentialFilter` + `@Permission(scope=TEAM)`）。
- **依赖方向**：无下游业务依赖；仅依赖 JDK（`HttpClient`、`MessageDigest`、`Base64`）。测试依赖 `junit-jupiter`（BOM 托管，test scope）。
- **边界**：不持有凭据、不做登录/会话/令牌刷新、不落业务数据。AK/SK 由调用方从配置中心或凭据台账取用，SK 只在服务端。
- **装配入口**：无常驻 Bean；调用方 `new InspurCloudClient(baseUrl, ak, sk)` 或直接用 `InspurCloudSigner` 静态方法。
- **协作契约**：`InspurCloudSigner` 是签名口径的唯一实现（uriToSign/headerToSign/bodyToSign/fullToSign/Base64），其它模块不得再写第二套浪潮签名。

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
|---|---|---|
| AK/SK 签名（MD5/SHA1/SHA256，Base64） | 支持 | `InspurCloudSigner.sign/signature`；官方 POST 向量断言通过 |
| Query 规范化（参数名升序、无参不加问号） | 支持 | `InspurCloudSigner.canonicalUri` + 官方 GET 向量断言 |
| 空 body 按空串 MD5 | 支持 | `InspurCloudSigner.md5Hex("")` 断言 `d41d8cd9…427e` |
| GET/POST 出站调用与响应封装 | 支持 | `InspurCloudClient.get/post/request`、`InspurCloudResponse` |
| HTTP 走项目统一门面 | 支持 | 使用 `HttpClientFactory.of(...).method/header/body/execute`；不再用 `java.net.http` |
| AK/SK 认证 Provider | 支持 | `AkSkAuthProvider`（5 个签名头） |
| OAuth2 client_credentials（OIDC 同源） | 支持 | `OAuth2ClientCredentialsProvider`（令牌缓存 + 到期前 60s 刷新） |
| 固定/动态 Bearer 令牌（JWT/CAS service token） | 支持 | `BearerAuthProvider`（固定值或 `Supplier`，空令牌显式报错） |
| 查询参数 URL 编码（签名与发送同一份） | 支持 | `InspurCloudClient.encodeQuery` |
| 超时/连接参数 | 支持 | 构造参数 `Duration timeout`（默认 30s），下推到 `connectTimeout/readTimeout` |
| OIDC discovery（`.well-known`）自动发现端点 | 不支持 | 需按 IdP 元数据实现；当前手工填 token 端点 |
| JWT assertion（RS256 自签换 token） | 不支持 | 需私钥与 claim 约定；按 `InspurAuthProvider` 扩展 |
| CAS（ticket 换 service token） | 不支持 | 需 CAS 服务地址与 service 参数；按同一契约扩展 |
| SAML（Assertion 换 token） | 不支持 | 依赖 IdP 元数据与证书；按同一契约扩展 |
| 重试、熔断、限流、代理 | 不支持 | 无实现；需要时由调用方或网关层处理 |
| 凭据存储与轮换 | 不支持 | 属 account/配置中心职责，本模块只接收凭据 |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| 本模块无 SPI 提供与消费 | — | — | spring-support-inspur-starter | 支持（无 SPI） | `rg -n "@Spi|META-INF/extensions" spring-support-inspur-starter` 零命中；能力以静态方法/普通类暴露 |

## 4. 任务：已完成

- ~~浪潮云 OpenAPI 客户端与 AK/SK 签名~~（2026-12-17，证据：`InspurCloudSigner` + `InspurCloudClient`；官方文档 POST 测试向量签名逐字符相等 `YzdhMWI4NjBmNzRlNjI1NjAzOGE3Yzg4NTM0MzYxMTM=`、GET 向量 Query 升序 `?description=策略1&name=policy1`；`InspurCloudSignerTest` 6/6，`mvn -o test -pl spring-support-inspur-starter` BUILD SUCCESS）

- ~~HTTP 改用项目统一门面 + 认证可插拔~~（2026-12-17，证据：`InspurCloudClient` 去掉 `java.net.http`，改用 `HttpClientFactory.of(...).method/header/body/connectTimeout/readTimeout/execute` 与 `ClientResponse`；新增 `InspurAuthProvider` 契约与 `AkSkAuthProvider`/`OAuth2ClientCredentialsProvider`/`BearerAuthProvider` 三实现；`InspurCloudSignerTest` 9/9（新增 Provider 断言），`mvn -o test -pl spring-support-inspur-starter` BUILD SUCCESS）

## 5. 任务：进行中

- 真实联调（拿到浪潮云 AK/SK 后）：先调一个只读接口，断言 200 与返回结构；再故意改一个字段验签 401，确认签名链无误。

## 6. 任务：未完成

- Token 认证（`POST /auth/v1/token` + 刷新）未实现——浪潮云同时支持 AK/SK 与账号密码换 token，若后续对接的接口只接受 token，再补。
- 具体业务接口的封装（按服务域名与接口清单）未做，等接口清单确定。

## 7. 上下文说明（大任务后必更新）

- **关键类**：`InspurCloudSigner`（签名唯一实现，含 `signature(...)` 便于用固定时间戳复算）、`InspurCloudClient`（签名 + 发送 + `InspurCloudResponse(status, body, headers)`）。
- **签名顺序不可改**：`method \n (x-time+x-random+SK) \n uriToSign \n md5Hex(body)`；最终 `Base64(Hex(算法(fullToSign)))`。GET 无 body 时 `md5Hex("")`，漏了会稳定 401。
- **uriToSign 与请求 URL 必须同一份**：客户端先编码 Query 再交给签名器拼串，避免「签一个串、发另一个串」。
- **算法头是大写**（`MD5`/`SHA1`/`SHA256`），算法名归一接受 `sha-1`/`sha256` 等写法。
- **凭据口径**：AK 走 `x-secret-id`，SK 只参与本地 HMAC/摘要，绝不出现在请求里；`InspurCloudClient` 不打日志输出凭据。
- **域名**：IAM 是 `https://iam.inspurcloudapi.com`；其它云产品各有域名，`baseUrl` 由调用方按目标服务配置。
- **HTTP 走统一门面**：`HttpClientFactory.of(url)` → `.method(HttpMethod)` / `.header` / `.json().body` / `.execute()`，响应 `ClientResponse`（`getStatusCode/getBodyString/getHeader`）。不要再引入 `java.net.http`，否则超时/代理/拦截器与全站不一致。
- **认证按 `InspurAuthProvider` 扩展**：AK/SK 每请求签名；OAuth2 client_credentials 取 token 后带 Bearer（缓存到期前 60s 刷新，无 `expires_in` 按 300s）；固定/动态 Bearer 用于已换好的 JWT/CAS token。新增 OIDC discovery、JWT assertion、CAS、SAML 只需加实现，客户端与业务零改动。
- 已知限制：未做重试/限流/代理；大批量调用请由调用方控制并发并做退避。
- 扩展文档（本模块，自动生成）：[`docs/architecture.md`](architecture.md)（架构图 + 使用流程）、[`docs/dependencies.md`](dependencies.md)（上游/下游/外部 starter）、[`docs/annotations.md`](annotations.md)（注解清单与用法）、[`docs/configuration.md`](configuration.md)（`@ConfigurationProperties` 全量字段）、[`docs/beans.md`](beans.md)（`@Bean` 清单与条件）

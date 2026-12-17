模块：spring-support-inspur-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-inspur-starter｜构建：pom.xml｜最后更新：2026-12-17

## 1. 模块说明

- **定位**：浪潮云 OpenAPI 的**出站客户端**——用浪潮云颁发的 AK/SK 对每个请求签名（`x-sign/x-secret-id/x-time/x-random/x-sign-algorithm`）后调用其 OpenAPI；纯 Java，无 Spring 依赖。
- **给谁用**：需要把数据推给浪潮云或从浪潮云拉取的业务；不是入站鉴权（那是 `AccountApiCredentialFilter` + `@Permission(scope=TEAM)`）。
- **依赖方向**：依赖 `spring-support-auth-starter`（签名与出站认证的唯一实现）与 `utils-support-common-starter`（统一 HTTP 门面）；不依赖 Spring 或 API 模块。测试依赖 `junit-jupiter`（BOM 托管，test scope）。
- **边界**：不持有凭据、不做登录/会话/令牌刷新、不落业务数据。AK/SK 由调用方从配置中心或凭据台账取用，SK 只在服务端。
- **装配入口**：无常驻 Bean；调用方 `new InspurCloudClient(baseUrl, ak, sk)` 或直接用 `InspurCloudSigner` 静态方法。
- **协作契约**：签名口径的唯一实现在 `spring-support-auth-starter` 的 `AkSkSigner`；本模块的 `InspurCloudSigner` 只做委托（保留浪潮入口），认证按 `RequestAuthProvider` 注入。

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
|---|---|---|
| AK/SK 签名（MD5/SHA1/SHA256，Base64） | 支持 | `InspurCloudSigner` 委托 `AkSkSigner`（官方向量在 auth 模块 `AkSkSignerTest`） |
| Query 规范化（参数名升序、无参不加问号） | 支持 | `InspurCloudSigner.canonicalUri` → `AkSkSigner.canonicalUri` |
| 空 body 按空串 MD5 | 支持 | `InspurCloudSigner.md5Hex("")` → `AkSkSigner.md5Hex` |
| GET/POST 出站调用与响应封装 | 支持 | `InspurCloudClient.get/post/request`、`InspurCloudResponse` |
| HTTP 走项目统一门面 | 支持 | 使用 `HttpClientFactory.of(...).method/header/body/execute`；不再用 `java.net.http` |
| AK/SK 认证 Provider | 支持 | `com.chua.starter.auth.support.AkSkAuthProvider`（5 个签名头） |
| OAuth2 client_credentials（OIDC 同源） | 支持 | `OAuth2ClientCredentialsProvider`（auth 模块，令牌缓存 + 到期前刷新） |
| JWT assertion / Bearer 令牌 | 支持 | `JwtAssertionClientCredentialsProvider` / `BearerAuthProvider`（auth 模块） |
| 查询参数 URL 编码（签名与发送同一份） | 支持 | `InspurCloudClient.encodeQuery` |
| 超时/连接参数 | 支持 | 构造参数 `Duration timeout`（默认 30s），下推到 `connectTimeout/readTimeout` |
| OIDC discovery / CAS / SAML 协议本身 | 不归本模块 | 由 `spring-support-auth-starter` 提供（`OidcDiscovery` / `CasClient` / `SamlClient`） |
| 重试、熔断、限流、代理 | 不支持 | 无实现；需要时由调用方或网关层处理 |
| 凭据存储与轮换 | 不支持 | 属 account/配置中心职责，本模块只接收凭据 |

## 3. SPI 支持矩阵

本模块无 SPI 提供与消费：`rg -n "@Spi|META-INF/extensions" spring-support-inspur-starter` 无命中；能力以静态方法/普通类暴露。

## 4. 任务：已完成

- ~~浪潮云 OpenAPI 客户端与 AK/SK 签名~~（2026-12-17，证据：`InspurCloudSigner` + `InspurCloudClient`；官方文档 POST 测试向量签名逐字符相等 `YzdhMWI4NjBmNzRlNjI1NjAzOGE3Yzg4NTM0MzYxMTM=`、GET 向量 Query 升序 `?description=策略1&name=policy1`；向量测试已归 auth 模块 `AkSkSignerTest`，本模块 `InspurCloudSignerTest` 3/3 断言委托一致，BUILD SUCCESS）

- ~~认证实现下沉到 auth 模块，本模块改为消费方~~（2026-12-17，证据：删除本模块 `InspurAuthProvider`/`AkSkAuthProvider`/`BearerAuthProvider`/`OAuth2ClientCredentialsProvider` 四个副本；`InspurCloudSigner` 改为委托 `com.chua.starter.auth.support.AkSkSigner`；`InspurCloudClient` 改用 `RequestAuthProvider`；pom 增 `spring-support-auth-starter` 依赖；`mvn -o test -pl spring-support-inspur-starter` 3/3 BUILD SUCCESS）

## 5. 任务：进行中

- 真实联调（拿到浪潮云 AK/SK 后）：先调一个只读接口，断言 200 与返回结构；再故意改一个字段验签 401，确认签名链无误。

## 6. 任务：未完成

- Token 认证（`POST /auth/v1/token` + 刷新）未实现——浪潮云同时支持 AK/SK 与账号密码换 token，若后续对接的接口只接受 token，再补。
- 具体业务接口的封装（按服务域名与接口清单）未做，等接口清单确定。

## 7. 上下文说明（大任务后必更新）

- **关键类**：`InspurCloudSigner`（浪潮入口，委托 auth 模块的 `AkSkSigner`）、`InspurCloudClient`（认证 + 发送 + `InspurCloudResponse(status, body, raw)`）。
- **签名顺序不可改**：`method \n (x-time+x-random+SK) \n uriToSign \n md5Hex(body)`；最终 `Base64(Hex(算法(fullToSign)))`。GET 无 body 时 `md5Hex("")`，漏了会稳定 401。
- **uriToSign 与请求 URL 必须同一份**：客户端先编码 Query 再交给签名器拼串，避免「签一个串、发另一个串」。
- **算法头是大写**（`MD5`/`SHA1`/`SHA256`），算法名归一接受 `sha-1`/`sha256` 等写法。
- **凭据口径**：AK 走 `x-secret-id`，SK 只参与本地 HMAC/摘要，绝不出现在请求里；`InspurCloudClient` 不打日志输出凭据。
- **域名**：IAM 是 `https://iam.inspurcloudapi.com`；其它云产品各有域名，`baseUrl` 由调用方按目标服务配置。
- **HTTP 走统一门面**：`HttpClientFactory.of(url)` → `.method(HttpMethod)` / `.header` / `.json().body` / `.execute()`，响应 `ClientResponse`（`getStatusCode/getBodyString/getHeader`）。不要再引入 `java.net.http`，否则超时/代理/拦截器与全站不一致。
- **认证按 `RequestAuthProvider` 注入**：provider 全部来自 `spring-support-auth-starter`（AK/SK、OAuth2 client_credentials、JWT assertion、Bearer）；本模块不得再新增第二套 provider 实现。
- 已知限制：未做重试/限流/代理；大批量调用请由调用方控制并发并做退避。

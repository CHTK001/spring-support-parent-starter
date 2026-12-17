模块：spring-support-auth-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-auth-starter｜构建：pom.xml｜最后更新：2026-12-17

## 1. 模块说明

- **定位**：认证协议工具集（纯 Java，无 Spring 依赖）——OAuth2/OIDC 登录与退出、JWT 签发与校验、CAS 票据校验、SAML 2.0 SP 链路，以及出站认证提供者（AK/SK、OAuth2 client_credentials、JWT assertion、Bearer）。
- **给谁用**：需要对接第三方 IdP / 企业 SSO / 云厂商 OpenAPI 的业务模块；把「协议与 HTTP」收在一处，业务只做会话与授权决策。
- **依赖方向**：仅依赖 `utils-support-common-starter`（统一 HTTP 门面 `HttpClientFactory`、`ClientResponse`、`Json`）；不依赖任何 Spring 或 API 模块。`spring-support-inspur-starter` 依赖本模块（浪潮客户端只保留业务外壳）。
- **边界**：不持有凭据、不管理本地会话/令牌落库、不做用户与权限判定（那是 `spring-support-common-starter` 的鉴权契约与 oauth/account 模块）。AK/SK、client_secret、私钥由调用方从配置中心或凭据台账取用。
- **装配入口**：无常驻 Bean，调用方 `new OAuth2Client(...)` / `JwtVerifier.builder()...` / `new CasClient(...)` / `SamlClient.builder(...)`，或按 `RequestAuthProvider` 注入。
- **协作契约**：`RequestAuthProvider` 是出站认证的唯一契约；`AkSkSigner` 是 AK/SK 签名唯一实现（浪潮模块只做委托）；`AuthException(code, message)` 是统一失败类型。

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
|---|---|---|
| AK/SK 签名（MD5/SHA1/SHA256 → Base64，五件套请求头） | 支持 | `AkSkSigner.sign/signature`；浪潮云官方 POST 向量逐字符一致 |
| Query 规范化（参数名升序、无参不加问号） | 支持 | `AkSkSigner.canonicalUri` + 官方 GET 向量 |
| OAuth2 授权码登录（state + PKCE S256） | 支持 | `OAuth2Client.authorizationUrl/newCodeVerifier/codeChallengeS256`；RFC 7636 向量断言 |
| OAuth2 换令牌 / 刷新 / 撤销 | 支持 | `OAuth2Client.exchangeCode/refresh/revoke` |
| OAuth2/OIDC RP-initiated 登出 | 支持 | `OAuth2Client.endSessionUrl`（缺端点返回 null） |
| OAuth2 userinfo | 支持 | `OAuth2Client.userInfo`（未配置端点返回空 Map，不发请求） |
| OIDC discovery 映射（端点/scope/jwks/issuer） | 支持 | `OidcDiscovery.discover/toConfig/jwksUri/issuer` |
| OAuth2 client_credentials（出站） | 支持 | `OAuth2ClientCredentialsProvider`（缓存 + 到期前 60s 刷新；支持 Basic/表单） |
| JWT assertion（private_key_jwt / client_secret_jwt） | 支持 | `JwtAssertionClientCredentialsProvider`（RFC 7523，`buildAssertion`） |
| Bearer 令牌（固定/动态 Supplier） | 支持 | `BearerAuthProvider`（空令牌显式报错） |
| JWT 校验（HS256/384/512、RS256/384/512） | 支持 | `JwtVerifier.verify`；真实 HS/RS 往返测试 |
| JWT 校验 exp/nbf/iss/aud + 时钟偏移 | 支持 | `JwtVerifier`（默认 60s skew） |
| JWKS（JSON / jwks_uri，按 kid 选择） | 支持 | `JwtVerifier.parseJwks/fetchJwks`、`Builder.jwks/jwksUri` |
| JWT 签发（HS/RS） | 支持 | `JwtSigner.signHs/signRs/newNonce` |
| CAS 登录/登出地址 | 支持 | `CasClient.loginUrl/logoutUrl` |
| CAS ticket 校验（3.0 XML / JSON / 2.0 回退） | 支持 | `CasClient.validate`；解析测试覆盖 XML 与 JSON |
| SAML AuthnRequest（POST XML + Redirect DEFLATE） | 支持 | `SamlClient.createAuthnRequest/redirectUrl` |
| SAML Response 解析（NameID/SessionIndex/属性/受众/时间） | 支持 | `SamlClient.parseResponse` + `SamlAssertion` |
| SAML XML 签名校验（信封式，多证书轮换） | 支持 | `SamlClient.verifyXmlSignature`；真实 RSA 自签通过、篡改失败 |
| SAML LogoutRequest | 支持 | `SamlClient.createLogoutRequest` |
| SAML EncryptedAssertion / Artifact 绑定 / SLO 完整往返 | 不支持 | 显式抛 `SAML_ENCRYPTED_UNSUPPORTED` 等，不静默放行 |
| OIDC id_token 的 ECDSA/ES256 | 不支持 | `JwtVerifier` 拒绝 ES*（需 JOSE r∥s 转换，未实现） |
| 本地会话、令牌落库、刷新调度、权限判定 | 不支持 | 属调用方与 oauth/account 模块职责 |
| 重试、熔断、限流、代理 | 不支持 | 由调用方或统一 HTTP 门面所在模块处理 |

## 3. SPI 支持矩阵

本模块无 SPI 提供与消费：`rg -n "@Spi|META-INF/extensions" spring-support-auth-starter` 无命中；能力以普通类/静态方法暴露，认证选择由调用方构造时决定（`RequestAuthProvider`）。

## 4. 任务：已完成

- ~~新建认证协议模块并收拢既有认证实现~~（2026-12-17，证据：`spring-support-auth-starter` 建立并在根 POM 登记 module/DM；`AkSkSigner`/`AkSkAuthProvider`/`OAuth2ClientCredentialsProvider`/`BearerAuthProvider`/`RequestAuthProvider` 从 `spring-support-inspur-starter` 迁入并删除副本；`spring-support-inspur-starter` 改为依赖本模块，`InspurCloudSigner` 只做委托，`InspurCloudClient` 使用 `RequestAuthProvider`）
- ~~OAuth2 登录与退出~~（2026-12-17，证据：`OAuth2Client` 授权码+PKCE、换令牌、刷新、撤销、RP-initiated 登出、userinfo；`OAuth2ClientTest` 6/6，含 RFC 7636 PKCE 向量）
- ~~OIDC discovery 与 id_token/JWT 校验~~（2026-12-17，证据：`OidcDiscovery` + `JwtVerifier`（HS/RS、exp/nbf/iss/aud、JWKS、alg=none 拒绝）；`JwtVerifierTest` 7/7，含 JWKS 还原与签名往返）
- ~~JWT 签发与 JWT assertion 认证~~（2026-12-17，证据：`JwtSigner`、`JwtAssertionClientCredentialsProvider`（RFC 7523，audience 可覆盖））
- ~~CAS 客户端~~（2026-12-17，证据：`CasClient`（login/logout、p3/serviceValidate、XML/JSON 解析、XXE 防护）；`CasClientTest` 5/5）
- ~~SAML 2.0 SP 客户端~~（2026-12-17，证据：`SamlClient`（AuthnRequest/Redirect/Response 解析/时间与受众校验/XML 签名/LogoutRequest）；`SamlClientTest` 6/6，含真实 RSA 信封签名通过、篡改失败）
- ~~模块整体测试~~（2026-12-17，证据：`mvn -o test -pl spring-support-auth-starter` → Tests run: 29, Failures: 0, Errors: 0, Skipped: 0，BUILD SUCCESS）

## 5. 任务：进行中

- 真实第三方联调（等待具体 IdP/CAS/SAML 元数据与测试账号）：目前所有协议只做本地协议级验证，未连接真实 IdP。

## 6. 任务：未完成

- OIDC `id_token` 的 ES256/ES384/ES512（需 JOSE r∥s 与 DER 互转）。
- SAML 加密断言（EncryptedAssertion）解密、Artifact 绑定、SLO 的完整往返。
- CAS 代理模式（PGT/PT 回调）与单点登出广播。
- OAuth2 的 device_code / token exchange（RFC 8693）等扩展授权类型。

## 7. 上下文说明（大任务后必更新）

- **HTTP 只用统一门面**：`HttpClientFactory.of(url).method(HttpMethod).form()/json().header().connectTimeout().readTimeout().execute()`，响应 `ClientResponse`（`getStatusCode/getBodyString/getHeader`）。不要再引入 `java.net.http`。
- **认证扩展点**：实现 `RequestAuthProvider.headers(method, uriToSign, body)` 即为一种出站认证；`uriToSign` 必须与真实发送的 URI 完全一致（AK/SK 签名依赖它）。
- **AK/SK 签名顺序不可改**：`method \n (x-time+x-random+SK) \n uriToSign \n md5(body)` → `Base64(hex(算法(fullToSign)))`；GET 无 body 也要算 `md5("")`。
- **SAML 验签必须先声明 XML ID**：JDK 只认 DTD 或 `setIdAttribute` 声明的 ID，否则 `Reference URI="#id"` 报 `Cannot resolve element with ID`；`SamlClient.registerIds` 已在解析与验签前调用。
- **CAS 解析兼容两形态**：CAS 3.0 XML（`cas:user` + `cas:attributes`）与 JSON（`serviceResponse.authenticationSuccess`），失败节点带 `code` 转 `AuthException`。
- **JWT 失败码**：`TOKEN_MISSING/MALFORMED/EXPIRED/NOT_YET_VALID/ISSUER_MISMATCH/AUDIENCE_MISMATCH/SIGNATURE_INVALID/ALG_FORBIDDEN/ALG_UNSUPPORTED`，调用方据此映射 401/403，不要只看异常消息。
- 测试 29/29（`AkSkSignerTest` 5、`OAuth2ClientTest` 6、`JwtVerifierTest` 7、`CasClientTest` 5、`SamlClientTest` 6）。

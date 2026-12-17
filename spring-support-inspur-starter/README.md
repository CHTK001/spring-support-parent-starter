# spring-support-inspur-starter

浪潮云 OpenAPI **出站客户端**：用浪潮云颁发的 AK/SK 对请求签名（`x-time` / `x-random` / `x-sign`），
再调用对方的 OpenAPI。纯 Java，**不依赖 Spring**，不做登录/会话。

> 适用：我们作为调用方访问浪潮云（如 IAM、各云产品 OpenAPI）。
> 「谁调我们」的入站鉴权是另一件事（见 `AccountApiCredentialFilter` + `@Permission(scope = TEAM)`）。
> 签名与出站认证的唯一实现在 `spring-support-auth-starter`（`AkSkSigner` / `RequestAuthProvider`），本模块只做委托与浪潮业务外壳。

## 签名规范（浪潮云官方）

文档：`https://console1.cloud.inspur.com/document/iam/9-signate.html`

1. **uriToSign**：Query 与 Form 参数按参数名升序，拼成 `uri?k1=v1&k2=v2`（无参数只有 uri）。
2. **headerToSign**：`x-time` + `x-random` + **SK** 直接拼接（`x-time` 为 13 位毫秒时间戳）。
3. **bodyToSign**：请求体字符串的 MD5 十六进制（无 body 按空串）。
4. **fullToSign**：`httpMethod \n headerToSign \n uriToSign \n bodyToSign`。
5. **signature**：对 fullToSign 用所选算法（`MD5` / `SHA1` / `SHA256`）取十六进制，再 **Base64**。

请求头需携带：`x-sign-algorithm`、`x-secret-id`（AK）、`x-time`、`x-random`、`x-sign`。

## 用法

```java
// AK/SK（浪潮云默认）
InspurCloudClient c = new InspurCloudClient("https://iam.inspurcloudapi.com", ak, sk);

// 或显式指定认证方式（提供者来自 spring-support-auth-starter）
InspurCloudClient c2 = new InspurCloudClient("https://iam.inspurcloudapi.com",
        new com.chua.starter.auth.support.AkSkAuthProvider(ak, sk, InspurCloudSigner.ALGORITHM_SHA256));

var r = c.get("/auth/v1/policies/testPolicyId",
              Map.of("name", "policy1", "description", "策略1"));
if (!r.success()) { /* r.status() / r.body() */ }

// POST JSON
c.post("/auth/v1/has-permissions", "[{\"action\":\"CreateEip\", ... }]");
```

也可以只用签名器（自己发请求）：

```java
Map<String, String> headers = InspurCloudSigner.sign(ak, sk, "GET", "/auth/v1/policies",
        Map.of("name", "policy1"), null, InspurCloudSigner.ALGORITHM_SHA256);
```

## 认证方式（来自 `spring-support-auth-starter`）

实现 `RequestAuthProvider` 即为一种认证，客户端不感知具体协议：

| Provider | 适用 | 说明 |
|---|---|---|
| `AkSkAuthProvider` | 浪潮云 AK/SK | 每请求签名（`x-sign` 等 5 个头） |
| `OAuth2ClientCredentialsProvider` | OAuth2 / OIDC 机器对机器 | 先取 `access_token` 再带 `Authorization: Bearer`，带缓存与到期前刷新 |
| `JwtAssertionClientCredentialsProvider` | 不发 client_secret 的 IdP | 私钥/密钥自签 `client_assertion`（RFC 7523） |
| `BearerAuthProvider` | 已换好的 JWT / CAS service token / OIDC access token | 固定值或 `Supplier` 动态提供 |

CAS / SAML / OIDC 的登录退出与令牌校验也在 `spring-support-auth-starter`（`CasClient` / `SamlClient` / `OAuth2Client` / `JwtVerifier`）。

> HTTP 走项目统一门面 `HttpClientFactory`（连接池/拦截器/代理/超时与全站一致），不使用 `java.net.http`。


## 凭据与安全

- AK/SK 由**浪潮云控制台「密钥管理」**创建（子用户也可有独立密钥）；SK 只在创建时可见。
- **SK 只能保存在服务端**（配置中心或凭据表），禁止下发前端/打进页面/写日志。
- 建议按最小权限：给浪潮云子用户授权只读策略，密钥按需轮换、可禁用/删除。
- 各云产品的 OpenAPI 域名不同（IAM 为 `iam.inspurcloudapi.com`），`baseUrl` 按目标服务配置。

## 测试

`InspurCloudSignerTest` 直接复算官方文档的 POST 测试向量（期望签名
`YzdhMWI4NjBmNzRlNjI1NjAzOGE3Yzg4NTM0MzYxMTM=`），并钉住 Query 升序、空参数不加问号、空 body 的 MD5、
算法名归一。运行：

```bash
mvn -o test -pl spring-support-inspur-starter "-Dtest=InspurCloudSignerTest" \
    "-DskipTests=false" "-Dmaven.test.skip=false"
```

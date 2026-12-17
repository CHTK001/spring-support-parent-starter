# spring-support-auth-starter

认证协议工具集（纯 Java，无 Spring 依赖）：把「出站认证」与「入站令牌/票据校验」收在一处，
业务模块只按协议选一个实现，不再各写一套。

- **出站（我们调对方）**：`RequestAuthProvider` 契约 + AK/SK 签名、OAuth2 client_credentials、JWT assertion、Bearer。
- **登录/退出（OAuth2 / OIDC）**：`OAuth2Client`（授权码 + PKCE、换令牌、刷新、撤销、RP-initiated 登出、userinfo）。
- **OIDC**：`OidcDiscovery`（`.well-known/openid-configuration` → `OAuth2Config`、`jwks_uri`、`issuer`）。
- **JWT**：`JwtVerifier`（HS/RS 校验、exp/nbf/iss/aud、JWKS）与 `JwtSigner`（HS/RS 签发）。
- **CAS**：`CasClient`（登录/登出地址、`/p3/serviceValidate` 校验、属性解析）。
- **SAML 2.0**：`SamlClient`（AuthnRequest、Redirect 绑定、Response 解析、时间/受众校验、XML 签名校验、LogoutRequest）。

## 用法

### OAuth2 登录与退出

```java
OAuth2Config config = new OAuth2Config(
        "https://idp/authorize", "https://idp/token", "https://idp/userinfo",
        "https://idp/revoke", "https://idp/logout",
        clientId, clientSecret, "https://app/callback", "openid profile", false);
OAuth2Client client = new OAuth2Client(config);

String verifier = OAuth2Client.newCodeVerifier();
String redirect = client.authorizationUrl(state, OAuth2Client.codeChallengeS256(verifier));
// 回调：code 换令牌
OAuth2Token token = client.exchangeCode(code, verifier);
// 登出：先撤销，再跳 end_session
client.revoke(token.accessToken(), "access_token");
String logout = client.endSessionUrl(token.idToken(), "https://app/bye", state);
```

### OIDC（discovery + id_token 校验）

```java
Map<String, Object> metadata = OidcDiscovery.discover("https://idp");
OAuth2Config config = OidcDiscovery.toConfig(metadata, clientId, secret, "https://app/callback", null, true);
JwtVerifier verifier = JwtVerifier.builder()
        .jwksUri(OidcDiscovery.jwksUri(metadata))
        .issuer(OidcDiscovery.issuer(metadata))
        .audience(clientId)
        .build();
VerifiedPrincipal principal = verifier.verify(token.idToken());
```

### 出站认证

```java
RequestAuthProvider auth = new AkSkAuthProvider(ak, sk);                    // 浪潮云 AK/SK
// new OAuth2ClientCredentialsProvider(tokenUrl, id, secret)                 // OAuth2 / OIDC 服务账号
// JwtAssertionClientCredentialsProvider.privateKey(tokenUrl, id, key, null) // private_key_jwt
// new BearerAuthProvider(alreadyIssuedJwt)                                 // JWT / CAS service token
Map<String, String> headers = auth.headers("GET", "/v1/x?a=1", null);
```

### CAS / SAML

```java
CasClient cas = new CasClient("https://cas.example.com/cas");
String redirect = cas.loginUrl("https://app/callback");
CasClient.CasTicket ticket = cas.validate(request.getParameter("ticket"), "https://app/callback");

SamlClient saml = SamlClient.builder("https://sp/metadata", "https://sp/acs")
        .idpPublicKey(idpCert.getPublicKey()).build();
String sso = saml.createAuthnRequest("https://idp/sso").redirectUrl();
SamlClient.SamlAssertion assertion = saml.parseResponse(request.getParameter("SAMLResponse"));
```

## 安全口径

- SK / client_secret / 私钥只在服务端，禁止下发前端、写日志或拼进 URL。
- 校验失败一律抛 `AuthException`（带 `code`），不返回空身份、不静默放行。
- 不支持的能力显式拒绝：`alg=none`、ECDSA（JOSE r||s 未实现）、SAML EncryptedAssertion、SAML Artifact 绑定。
- XML 解析禁用 DTD 与外部实体（防 XXE）；SAML 验签前把 `ID` 属性声明为 XML ID。

## 测试

```bash
mvn -o test -pl spring-support-auth-starter \
    "-Dtest=AkSkSignerTest,OAuth2ClientTest,JwtVerifierTest,CasClientTest,SamlClientTest" \
    "-DskipTests=false" "-Dmaven.test.skip=false"
```

29/29：浪潮云官方签名向量、RFC 7636 PKCE 向量、JWT HS/RS 往返与过期/受众/alg=none、CAS XML/JSON、
SAML 解析与真实 RSA 信封签名（篡改后必须失败）。

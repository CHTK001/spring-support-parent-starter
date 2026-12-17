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
| 查询参数 URL 编码（签名与发送同一份） | 支持 | `InspurCloudClient.encodeQuery` |
| 超时/连接参数 | 支持 | 构造参数 `Duration timeout`（默认 30s） |
| 重试、熔断、限流、代理 | 不支持 | 无实现；需要时由调用方或网关层处理 |
| Token（用户名密码换 access_token）流程 | 不支持 | 官方另有 `POST /auth/v1/token`；本期未实现（AK/SK 已够用） |
| 凭据存储与轮换 | 不支持 | 属 account/配置中心职责，本模块只接收 AK/SK |

## 3. SPI 支持矩阵

本模块无 SPI 提供与消费：`rg -n "@Spi|META-INF/extensions" spring-support-inspur-starter` 无命中；能力以静态方法/普通类暴露。

## 4. 任务：已完成

- ~~浪潮云 OpenAPI 客户端与 AK/SK 签名~~（2026-12-17，证据：`InspurCloudSigner` + `InspurCloudClient`；官方文档 POST 测试向量签名逐字符相等 `YzdhMWI4NjBmNzRlNjI1NjAzOGE3Yzg4NTM0MzYxMTM=`、GET 向量 Query 升序 `?description=策略1&name=policy1`；`InspurCloudSignerTest` 6/6，`mvn -o test -pl spring-support-inspur-starter` BUILD SUCCESS）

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
- 已知限制：未做重试/限流/代理；大批量调用请由调用方控制并发并做退避。

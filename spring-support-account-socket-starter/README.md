# spring-support-account-socket-starter

账号模块新邮件通知的 **Socket 推送实现**（可选扩展）。

## 定位

`spring-support-account-starter` 只负责「发现新邮件」，通知方式拆成可安装扩展：

| 通道 | 归属 | 是否必需 |
|---|---|---|
| 统一 SSE（`AccountEventSseService`） | 账号模块自带 | 必需，零额外依赖 |
| Socket 广播（`new-mail` 事件） | 本模块 | 可选，按需引入或 OSGi 后装 |

契约 `com.chua.starter.account.mail.notify.NewMailNotifier` 留在账号模块（业务归属方），
实现方反向依赖账号模块。**删掉本模块后账号模块仍可编译，轮询与 SSE 推送照常工作**，
不会出现「缺类启动失败」。

## 装配

- 自动配置：`com.chua.starter.account.socket.AccountSocketAutoConfiguration`
  （登记在 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`）
- 生效条件：classpath 存在 `SocketSessionTemplate`（即已引入 socket 契约）。
- 软降级：宿主未开 `plugin.socket.enable` 时容器里没有 `SocketSessionTemplate`
  Bean，发布器经 `ObjectProvider` 取不到即静默跳过，不报错。

## 运行时契约

必须用 `"message"` 事件广播，载荷为 `{module, event, data, timestamp}`：

```json
{"module":"account","event":"new-mail","data":{"accountId":"...","accountName":"...","count":3,"latest":{}},"timestamp":1700000000000}
```

前端 `subscribe("account", "new-mail")` 按 `module + event` 分发，字段平铺或换事件名都会收不到。

## 安装

- Maven：依赖 `com.chua:spring-support-account-socket-starter`
- OSGi：经 `POST /osgi/bundles/install` 按 Maven 坐标装入，无需重启宿主

## 边界（R5）

本模块只注册一个 `@Bean`，不带 Controller、定时任务、表迁移。
新邮件轮询开关仍在账号模块：`plugin.account.mail-notify.enable`（默认 `false`）。

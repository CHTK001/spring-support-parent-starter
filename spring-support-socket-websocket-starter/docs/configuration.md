# spring-support-socket-websocket-starter · 配置项

> 从 `@ConfigurationProperties` 自动抽取（2026-12-18）。无该注解时本模块没有可绑定配置，行为由代码常量或上游 starter 决定。

## `room`（RoomProperties，spring-support-socket-websocket-starter/src/main/java/com/chua/starter/socket/websocket/room/RoomProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `enable` | `boolean` | `false` |
| `endpoint` | `String` | `"/api/rooms/{roomId}/ws"` |
| `maxPeers` | `int` | `2` |
| `timeouts` | `RoomTimeouts` | `new RoomTimeouts()` |
| `stunServer` | `String` | `""` |
| `turnServer` | `String` | `""` |
| `turnUser` | `String` | `""` |
| `turnPassword` | `String` | `""` |
| `leaseExpiresMs` | `long` | `30_000` |
| `removeEmptyRoomMs` | `long` | `240_000` |

```yaml
room:
  enable: false
  endpoint: "/api/rooms/{roomId}/ws"
  maxPeers: 2
  timeouts: new RoomTimeouts()
  stunServer: ""
  turnServer: ""
  turnUser: ""
  turnPassword: ""
  leaseExpiresMs: 30_000
  removeEmptyRoomMs: 240_000
```

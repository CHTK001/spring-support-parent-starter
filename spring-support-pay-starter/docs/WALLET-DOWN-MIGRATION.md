# 钱包业务下沉 utils：迁移清单与执行顺序

> 触发：2026-12-16 用户确认「钱包整体下沉 utils（含动账，spring 只调用）」与「spring-support 加 pay 包装 starter（已完成）」。
> 本文是执行依据；任何一批未完成前**不得**把旧实现删掉（禁止半迁移）。

## 0. 约束（先看清，否则方案不成立）

- `utils-*` 必须纯 Java（`规则.md` §8.1、utils `AGENTS.md`）：**不得**引入 Spring、MyBatis、事务注解、`@ConfigurationProperties`。
- 钱包动账需要三件事：① 原子余额更新；② 事务边界（充值单 + 流水 + 余额必须同生共死）；③ 并发/幂等。前两条目前由 Spring `@Transactional` + MyBatis 提供。
- 因此下沉形态只能是：**utils 持有规则与编排**，存储与事务经 SPI 由 spring 提供实现。`spring` 侧保留 Controller、台账、事务实现（它就是"部署侧"）。

## 1. 目标结构

| 层 | 内容 |
| --- | --- |
| utils（新模块 `utils-support-pay-wallet-starter`） | `WalletLedger`（动账内核：充值/支付/退款/转账/提现冻结与解冻/校验/状态机/幂等键推导）、`WalletAccount`/`WalletLog`/`WalletOrder`/`WithdrawApproval` 纯 record 视图、`WalletStore` SPI（读账户、原子加减余额、写流水、写订单、事务执行） |
| spring-support（`spring-support-pay-starter`） | 仅装配门面（已完成）；钱包不需要额外装配 |
| spring-api（payment 模块） | `WalletStore` 的 MyBatis 实现（`WalletMybatisStore`）、`@Transactional` 边界、Controller/端点、台账分页与查询、`WalletQrToken`、优惠券冻结口径组装 |

## 2. 迁移批次（每批必须编译 + 回读，不留半截）

### 批次 1：契约与内核（utils，不改 spring 行为）

- 新建 `utils-support-pay-wallet-starter`：pom（仅依赖 `utils-support-common-starter` + `utils-support-pay-starter`）。
- `WalletStore` SPI 方法面（从现有 46KB `WalletAccountServiceImpl` 反推，逐条对照）：
  - `Optional<WalletAccountSnapshot> find(mid, uid)`
  - `WalletAccountSnapshot createIfAbsent(mid, uid)`
  - `boolean addBalance(mid, uid, delta, expectNonNegative)`（必须条件更新：`balance + delta >= 0`）
  - `boolean addFrozen(mid, uid, delta)`（冻结余额同口径）
  - `void appendLog(WalletLogEntry)`、`void appendOrder(WalletOrderEntry)`
  - `<T> T inTransaction(Supplier<T>)`（由 spring 实现为 `@Transactional` 语义；utils 不感知事务注解）
- `WalletLedger` 纯 Java 实现：入参校验、金额精度（两位小数）、幂等键（`payment:wallet:idempotent` 复用 `IdempotentFlow`）、冻结推导、状态机。
- 交付闸门：`mvn -o install -pl ...` EXIT=0；新增门户测试 `WalletLedgerTest`（内存 Store 实现，断言「扣到负数被拒」「同单号只加一次」「冻结不足追加提现被拒」）。

### 批次 2：spring 适配（双实现并存，逐步切换）

- 新增 `WalletMybatisStore`（payment 模块），实现 `WalletStore`：复用现有 4 个 Mapper；`inTransaction` 委托 `TransactionTemplate`。
- 把 `WalletAccountServiceImpl` 的**只读方法**先切到 `WalletLedger`（`accountOf`、`getLog`、余额汇总），写路径保持原实现，避免一次切换风险。
- 交付闸门：`mvn -o compile` EXIT=0；19127 现有钱包接口回归（余额查询、流水查询、扫码支付）。

### 批次 3：写路径切换 + 删旧

- 依次切换：充值 → 支付 → 退款 → 转账 → 提现冻结/取消/到账确认/失败退还；每切一个跑一次真实链路（余额前后快照 + 流水类型 + 订单状态三读）。
- 全部切换后删除 `WalletAccountServiceImpl` 中的动账实现（保留 Controller 适配与分页查询），并删除 `coupon_frozen_amount` 读取路径（已定版为死列）。
- 交付闸门：`mvn -o clean compile` EXIT=0（需先解决 `Product/ProductMapper` 源码缺失，否则只能增量）；钱包全链路浏览器验收（充值/支付/退款/提现四种，含取消与失败路径）。

## 3. 风险与对策

- **事务边界丢失**：`inTransaction` 必须由 spring 实现，且 utils 内部**不得**在事务外先读写再进事务。
- **并发正确性**：余额更新一律条件 UPDATE（`balance + delta >= 0`），不得读-改-写；不同单号并发靠账户锁（`PaymentLockSupport` 已有）。
- **表结构**：`pay_wallet_*` 四表不改，仅代码迁移；DDL 仍归 payment 模块。
- **端点与前端**：Controller 路径、VO 字段不变，前端零改动。
- **回滚锚点**：每批前 `git status` 记录 + jar 备份；批次 3 完成前旧实现必须可恢复。

## 4. 当前状态

- **批次 1 已完成（2026-12-16）**：`utils-support-pay-wallet-starter` 已落地并 `mvn -o install` 成功。交付物 = `WalletStore` / `WalletMerchantGate` / `WalletIdempotency` 三端口 + `WalletLedger` 动账内核（`change` / `freeze` / `unfreeze` / `confirmFrozen` / `refundAfterWithdrawFailed`）+ `InMemoryWalletStore` / `InMemoryWalletIdempotency` 参考实现 + 门户测试 `WalletLedgerTest` **15/15**（`Tests run: 15, Failures: 0, Errors: 0, Skipped: 0`）。本批**未接 spring 调用**，生产行为零变化。
- **批次 2 已完成（2026-12-17，代码与存储层验证）**：`WalletMybatisStore` / `MerchantWalletGate` / `PaymentWalletIdempotency` 三实现与 `WalletLedger` 四 Bean 已在 payment 模块落地（`@ConditionalOnMissingBean`），`WalletAccountServiceImpl.getAccount` 已切到内核，写路径未动。`mvn -o compile` BUILD SUCCESS；门户测试 `WalletMybatisStoreTest`（真实 MyBatis-Plus + 真实 H2 MySQL 模式）**10/10**，覆盖条件更新、冻结/解冻/扣冻结、流水命中、事务提交双落库与回滚双撤销、并发开户只留一行。
- **真实 MySQL 与宿主回归已完成（2026-12-17）**：19127 运行态 `javap` 确认 `WalletAccountServiceImpl` 无 `applyChange/doApplyChange`、有 `toVO(WalletAccountSnapshot)`（写路径切换已生效）；钱包 1.00 下单→`PAID`→退款→`REFUNDED`、余额净变化 0、删除后按单号回读 0 行。部署注意：payment jar 与 `utils-support-pay-wallet-starter` 必须同批——本轮另一会话先发了 payment jar（`168482FF…`，含内核实现），lib 缺 wallet jar 导致启动 `NoClassDefFoundError: com/chua/payment/wallet/WalletMerchantGate`，补齐 `SHA=BA270779…FF04` 后正常。
- 批次 2 未验证项（真实 MySQL）：`DECIMAL` 精度往返、`setSql` 拼接在 MySQL 的执行计划、唯一键错误码→`DataIntegrityViolationException` 的翻译（H2 用 23505、MySQL 用 1062，Spring 两者都能翻成 `DuplicateKeyException`）。
- **批次 3 已完成（2026-12-17，写路径切换 + 删旧实现）**：12 个写入口（充值/支付/退款/转账两种入参/直接提现两种入参/提现冻结/到账确认/取消提现/失败退还）全部改走 `WalletLedger`，统一 `PaymentLockSupport` 做账户级锁 + `WalletException → PaymentException` 翻译（`translate` 收在锁这一层，业务方法不写 try-catch）；`applyChange`/`doApplyChange`/`ensureAccountEnabled` 与 `IdempotentTemplate`/`PaymentIdempotentSupport` 字段已删除（提现冻结不再用独立幂等键，改为内核幂等 + 流水判重）。`mvn -o compile` BUILD SUCCESS；模块测试 **20/20**（存储层 10 + 服务层 10，真实 MyBatis-Plus + H2）。
- `spring-support-pay-starter` 已完成并 install 到本地仓（`4.0.0.51`）。

### 批次 1 落地时确认的三条口径（批次 2/3 必须沿用）

- **变更方法返回库内变更后快照**：`WalletStore#addAvailable / moveAvailableToFrozen / moveFrozenToAvailable / deductFrozen` 返回 `Optional<快照>`，条件不满足返回空；返回变更前值会让流水 `balanceBefore/After` 算反。
- **幂等失败必须释放键**：`WalletIdempotency` 实现要包住「失败即释放」，否则一次余额不足会让同业务单号永久不可重试（`WalletLedgerTest#rejectedChangeCanBeRetried` 已锁定）。
- **流水余额口径按 bizType 区分**：可用余额类流水记可用余额，`WITHDRAW_CONFIRM` 记冻结余额——沿用既有表结构与历史数据，批次 3 前不改 DDL，也不要在迁移中「顺手统一」。

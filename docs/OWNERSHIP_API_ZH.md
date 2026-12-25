# 主人变更与聊天事件 API

服务端接口位于 `dev.sablelife.api.core`。主人是生命体跟随及保护的对象。变更主人不会转移建造、编辑、战利品、领地、命令或阵营管理权限。

## 查询与申请

在服务端主线程上使用已加载生命体的 UUID 调用接口。查询不会加载区块。操作人必须是实际发起请求的在线玩家。服务端会检查编辑资格、操作距离或已授权的远程会话、核心状态，以及候选人的在线状态与维度。临时篡夺不能授予改主权限。禁止将客户端提交的身份直接用作操作人。

```java
// level、creatureId、editor、candidate 都来自服务端上下文。
OwnerIdentity expected = OwnershipApi.getOwner(level, creatureId);
if (expected == null) return;             // 核心不可用或调用线程错误
if (expected.present()) return;           // 旧存档中只有名字也算有主
var reason = ResourceLocation.fromNamespaceAndPath("example", "rescue");
OwnershipResult result = OwnershipApi.trySetOwner(
    level, creatureId, expected, editor, candidate, false, reason);
if (!result.success()) {
    // 按返回值处理拒绝，本次不发放奖励。
    return;
}
```

清除主人使用 `tryClearOwner(level, creatureId, expected, editor, reason)`。替换已有主人需要提供最新快照，并显式开启允许覆盖。允许覆盖并不授予编辑权限。原因字段使用最多 128 个字符的资源 ID，无授权作用。状态过期时应先核实操作意图，避免用新快照盲目重试。

- 核心不可用时，`getOwner` 返回 null。空身份表示无主。仅有名字而没有 UUID 的旧主人或离线主人仍占用主人位置。
- 加载核心或玩家进入服务器时，旧名字可与当前在线玩家匹配，随后优先按 UUID 识别。更新玩家资料不会触发认主奖励。
- 只有 `SUCCESS` 代表实际提交。状态未变化、已有主人、旧快照过期分别返回 `UNCHANGED`、`ALREADY_OWNED`、`STALE`。其他结果包括 `NO_PLAYER`、`DENIED`、`CANCELLED`、`UNAVAILABLE`、`INVALID`、`OVERRIDDEN`、`FACTION_DENIED`、`BUSY` 和 `LISTENER_FAILED`。

## 监听 NeoForge 游戏事件

```java
@SubscribeEvent
public static void before(OwnerChangingEvent event) {
    var change = event.change();
    if (change.previous().present() && change.source() == OwnerChange.Source.ADDON)
        event.setCanceled(true); // 示例策略，拒绝附属覆盖或清除原主人。
}

@SubscribeEvent
public static void after(OwnerChangedEvent event) {
    var change = event.change();
    // 成功后可读取 change.previous()、change.next() 及变更前后的持久阵营。
}
```

两种事件均可查询服务端维度、生命体 UUID、主人快照、变更前后阵营、来源与原因。模块 ID 和发起人 UUID 可能为空。模块自动选中最近玩家时，该玩家并未主动提出申请。

首次校验通过后触发可取消事件，提交前再核对一次。同一核心正在提交时，递归申请返回 `BUSY`。提交前监听器抛出异常会阻止这次改主。成功通知异常不会撤销已提交的结果。附属应处理自身异常，并只在成功通知中发放奖励。

`ChatSensorTriggeredEvent` 是独立的匹配通知，可读取 `dimension()`、`creatureId()`、`moduleId()`、`ruleId()`、`playerId()`、`tick()`、`eventId()`、`channel()` 和 `strength()`。频道为 0 表示仅发布事件。事件不含原始聊天正文。聊天匹配不代表认主成功。重新发布事件或向同一无线频道供电都不能授予改主权限。

## 阵营与自动动作

手动改主和公开 API 请求均保留核心原有阵营。主人变更模块可保留原阵营（默认）、清除阵营，或在认主成功时继承新主人唯一的公开成员阵营。继承只在提交时执行一次，主人日后退队或更换阵营不会自动改变核心归属。阵营解散后，该阵营不再提供口令权限。操作不会修改玩家成员关系。

无所属阵营、多个所属阵营、私有阵营及未完成的蓝图阵营分配都不能自动继承。禁止自动清除已有私有阵营。清除主人时无法继承新阵营。若阵营校验失败，主人和阵营均保持原状。聊天和交互必须关联实际触发者，只有获准执行的模块动作能提交变更。

## 运行示例

在项目根目录运行 `gradlew.bat ownershipAddonJar`，将生成的示例附属与支持该接口的本体一同加载。站在有权编辑的无主核心旁，输入 `/ownership_demo <生命体 UUID>`。成功后发言人会成为主人，重复执行不会再次改主。示例见 [OwnershipDemo.java](../examples/ownership-addon/src/main/java/dev/sablelife/example/OwnershipDemo.java)。

使用 `gradlew.bat runGameTestServer -PgameTestNamespaces=sablelife_owner_tests -PownershipAddonTests=true -PgameTestDirectory=runs/ownership-demo` 可在隔离目录中运行包含示例附属的测试。

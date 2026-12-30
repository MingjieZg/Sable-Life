# Message Display

Edit the existing entries in `sablelife-server.toml`. Each core has its own [module switch](MODULE_AVAILABILITY.md). The audience and cooldown limits below apply separately to Survival Heart Cores and Redstone Cores. Editing this module on an ordinary Heart Core requires Creative mode and operator permissions.

在 `sablelife-server.toml` 中修改已有配置项。三种核心各有独立的[模块开关](MODULE_AVAILABILITY_ZH.md)。以下接收范围与冷却限制分别适用于生存生命核心和红石核心。编辑普通生命核心的消息显示需要创造模式和管理员权限。

```toml
[modules.survivalHeartCore]
message_display = false

[modules.survivalHeartCore.messageDisplay]
allowGlobalBroadcast = false
maxRange = 64
minIntervalSeconds = 1.0
sharedCooldown = true
allowTitle = true

[modules.redstoneCore]
message_display = false

[modules.redstoneCore.messageDisplay]
allowGlobalBroadcast = false
maxRange = 64
minIntervalSeconds = 1.0
sharedCooldown = true
allowTitle = true
```

Set `message_display = true` to enable the module. Local messages reach players in the same dimension within 1–256 blocks. Global broadcasts reach all online players across dimensions when both the server and the module allow them. Turning off titles skips title rows and subtitles while keeping their saved text.

The minimum interval accepts 0–60 seconds, rounded up to a server tick. A busy module waits its turn. With shared cooldown on, the interval applies across all Message Display modules on that core, including death messages. Otherwise each module has its own cooldown. A value of zero removes the server cooldown. The row editor still requires at least one tick between rows.

For full access, enable the module, allow global broadcasts and titles, set the range to 256 and the interval to 0, and turn off shared cooldown. The server still checks editing permissions.

将对应核心的 `message_display` 改为 `true` 即可启用。接收半径可设为 1 至 256 格，只有同维度的玩家能收到本地消息。服主允许全服广播后，玩家还需在模块里打开广播才能跨维度发送。禁用标题会跳过标题和副标题，原文会保留。

最短间隔可设为 0 至 60 秒，不足一个游戏刻的部分向上取整。冷却期间消息会等待。开启共享冷却时，同一个核心的所有消息显示模块共用间隔，死亡时触发的消息也算在内。关闭共享冷却后，各模块单独计时。间隔设为 0 可以取消服务器额外的冷却限制，编辑器中相邻两行仍至少间隔 1 个游戏刻。

若要完全放开消息限制，请启用模块，允许全服广播和标题，将半径上限设为 256、最短间隔设为 0，并关闭共享冷却。服务器仍会检查编辑权限。

# 服务器配置

[English](CONFIGURATION.md) · [文档目录](README.md)

在运行存档的服务器上编辑 `sablelife-server.toml`。单人游戏请打开该存档的 `serverconfig` 目录。先关闭世界并备份原文件，再修改已有配置项。重新进入后打开模块选择页核对。旧配置中已有的数值优先于新版默认值。

## 上限与权限

这些配置项位于文件顶层，放在所有 TOML 表之前。下例为默认值。每个飞行物都受世界和单个生命体两项上限约束。

```toml
maximumModulesPerCreature = 512
maximumWirelessChannels = 256
maximumRedstoneOutputFaces = 16
maximumEntityHitboxesPerCreature = 8
maximumProjectilesPerWorld = 8192
maximumProjectilesPerCreature = 2048
particlePointsPerPlayerTick = 8192
allowEditHeartCoreUnderSurvivalMode = false
allowSurvivalHeartCoreTerrainBreaking = true
```

- `maximumModulesPerCreature` 可设为 16–1024。调低后，达到上限就无法继续新增，已保存的模块仍保留，最多 1024 个。若「添加」变灰，先核对模块数量和编辑权限。
- 无线频道上限可设为 1–65535，实体受击框上限为 1–32。粒子点数按每名玩家每刻单独计算，与飞行物数量上限分开。
- 第一个权限开关允许生存模式玩家编辑普通生命核心。第二个允许生存生命核心在攻击本身开启破坏时破坏地形。两者都不会授予管理员权限。

## 模块开关

若只想在生存生命核心禁用能量球，修改下表中已有的配置行即可。请勿重复声明同一张表。

```toml
[modules.survivalHeartCore]
energy_orb = false
```

配置键见[三种核心对照表](MODULE_AVAILABILITY_ZH.md)。禁用后模块暂停，设置保留。重新允许后，已启用且满足触发条件的模块可能立即运行。重载可能使计数器和招式组重新开始。已发射的飞行物仍可能继续飞行。

## 生存生命核心能源

`[survivalTokens]` 中的 `depositValues` 列出物品，例如 `minecraft:copper_ingot=10`。流体使用 `fluidDepositValues`。修改列表时保留其他仍需使用的条目。激活与治疗默认每点生命值各收 1 单位能源，配置键分别为 `activationTokensPerHealth` 和 `healingTokensPerHealth`。

能量球的价格倍率使用 `[survivalTokens.moduleMultipliers]` 下的 `energy_orb`。`[modules.survivalHeartCore]` 下的同名项控制是否可用。新能量球按穿透衰减后的所有潜在直击伤害计费，每颗球只加一次已开启的爆炸费用，最后乘以倍率并向上取整。

```text
D = 10 + 5 + 2.5 = 17.5
base = (1 + speed) × D × max(1, diameter / 2)
blast = blastRadius × blastDamage if enabled, otherwise 0
cost = ceil(max(1, base + blast) × rate)
```

上例初始伤害为 10，可额外穿透两次，每次保留 50%。速度为 1、直径为 4、倍率为 1 且关闭爆炸时，每颗消耗 70，即使只打中一次也一样。旧能量球保留原收费，直到修改直径或开启穿透。

消息范围与冷却见[消息显示](MESSAGE_DISPLAY.md)，自然生成限制见[自然生成](WILD_ENCOUNTERS_ZH.md)。

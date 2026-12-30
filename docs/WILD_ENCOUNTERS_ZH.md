# 自然生成工具

[English](WILD_ENCOUNTERS.md) · [文档目录](README.md)

使用具备管理员操作权限的创造模式角色。先检查 [Photomancy 兼容性](PHOTOMANCY_COMPATIBILITY_ZH.md)。在目标维度添加蓝图，设置条件并启用规则。建议先在存档副本试生成，再保存预设。自动生成时玩家无需处于创造模式。

## 哪些存档会套用规则？

打开「预设管理」。「套用客户端全部存档」将自动预设写入游戏实例目录下的 `SableLife-WildLists/global.nbt`。独立服务器使用自己的服务器目录。玩家加入远程服务器时，本机自动预设不会上传。将预设迁移到其他实例时，所需蓝图也要单独复制。

服务器启动时，已启用的自动预设会给新旧存档补上缺少的规则。维度 ID 和蓝图文件名共同确定一条规则。已有本地规则优先，即使已停用也会保留。存档会记录已处理的条目，避免本地删除后每次重启又补回来。旧版中已退出自动套用的维度仍会跳过。无法使用的条目会跳过并记录日志。停用自动预设会保留已导入的规则。

数量和冷却由各存档独立记录。上限设为 1 时，每个存档都可能各有一只首领。若首领只能出现在指定存档，请把规则留在该存档，保存自动预设时不要包含它。

## 手动预设与指令

- 「保存／更新」把当前规则写入新预设或已有预设。名称限 1–48 个英文字母、数字、下划线或连字符。文件位于同一目录，名为 `wild-<name>.nbt`，文件大小上限为 4 MiB。
- 「合并」只新增缺少的条目。「替换」会改写所有维度的规则列表，已生成的生命体及其追踪记录会保留。确认前请核对范围，若列表发生变化，请重新检查。
- `/sablelife wild export boss_set` 导出指定名称的列表。执行 `/sablelife wild import boss_set` 时，若同一维度的同名蓝图配置不同，导入会被拒绝。要保留本地设置并补齐其他条目，请用「合并」。手动导入会先校验列表。

## 没有生成时如何排查

检查规则开关、群系、冷却、附近数量和可用空间。工作台保护按整张蓝图的水平投影检查，即使在原版工作台正上方高空也生效。Sable 结构上的工作台不计入。以下为[服务器配置](CONFIGURATION_ZH.md)顶层默认值。

```toml
enableWildEncounters = true
maximumWildEncounters = 64
maximumNearbyWildEncounters = 4
wildWorkbenchProtectionRadius = 64
maximumWildBlueprintBlocks = 262144
maximumWildBlueprintParts = 128
maximumWildBlueprintBytes = 268435456
maximumWildBlueprintHorizontalSize = 256
wildPlacementScanVoxels = 4194304
maximumWildClearedBlocks = 131072
```

关闭 `enableWildEncounters` 会停止自动生成和试生成，并暂停到期清理。规则和追踪记录保留，已激活的生命体仍可行动。

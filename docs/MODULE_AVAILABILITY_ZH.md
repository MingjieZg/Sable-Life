# 三种核心的模块开关

[English](MODULE_AVAILABILITY.md) · [服务器配置](CONFIGURATION_ZH.md)

普通生命核心支持 67 个内置模块，默认全部允许。生存生命核心支持 63 个，红石核心支持 33 个。这两种核心的「消息显示」默认关闭。下表列出服务器初始开关，实际运行还取决于权限、依赖、能源和触发条件。

- 在 `sablelife-server.toml` 的 `[modules.heartCore]`、`[modules.survivalHeartCore]`、`[modules.redstoneCore]` 中分别设置。配置不能解锁核心本身不支持的模块。红石核心的直线移动强制碰撞检测，不能瞬移或强制位移。招式组检查目标条件，忽略生命值条件，仍使用权重、优先级和时序。
- 普通生命核心的生存编辑权限不包括虚拟命令方块和消息显示，这两项需创造模式和管理员权限。服务器蓝图选择也需要管理员权限。生存生命核心和红石核心的[消息显示](MESSAGE_DISPLAY.md)需单独开启，全服广播还需服主允许并在模块内打开。
- `[modules]` 下的 `allowBlockInteractionPlacement` 默认开启。关闭后，三种核心的方块交互在世界和结构模式下都只允许染料与空手交互，原有方块可取回。
- `disabledAddonModules` 可放在 `[modules]` 全局禁用扩展 ID，也可放在对应核心表中单独禁用。两者都适用于 Java 附属和数据包。
- 禁用后无法新增、复制或编辑该模块，已有实例保留设置，可查看和删除。重载会清除临时状态，持续信号和召唤武装会停止，招式组与计数器会重新开始。恢复开关后，满足触发条件的已启用模块可能立即运行。已发射的飞行物和已施加的原版效果不会撤回。禁用竞技场会暂停倒计时。

## 配置示例

以下示例额外禁用了生存生命核心上的示例附属。请在已有配置表中修改对应行。

```toml
# 生存模式编辑普通生命核心的权限，与生存生命核心独立。
allowEditHeartCoreUnderSurvivalMode = false

# 自然生成总开关。
enableWildEncounters = true

[modules]
allowBlockInteractionPlacement = true

[modules.heartCore]
melee = true
health_phase = true
sound = true
message_display = true

[modules.survivalHeartCore]
melee = true
armor = true
message_display = false
disabledAddonModules = ["example:alarm"]

[modules.redstoneCore]
move_set = true
linear_movement = true
wireless_redstone = true
visual_shockwave = true
block_interaction = true
```

实体穿透还需运行环境通过兼容检查。表中「—」表示核心不支持。

## 信号

| 模块 | 配置键 | 普通 | 生存 | 红石 |
| --- | --- | --- | --- | --- |
| 自定义动作抽选 | `move_set` | 开 | 开 | 开 |
| 生命阶段信号 | `health_phase` | 开 | 开 | — |
| 信号逻辑 | `signal_logic` | 开 | 开 | 开 |
| 目标状态感应器 | `target_state_sensor` | 开 | 开 | 开 |
| 聊天感应 | `chat_sensor` | 开 | 开 | 开 |
| 战斗事件信号 | `combat_event` | 开 | 开 | — |
| 命中计数 | `hit_counter` | 开 | 开 | — |
| 累计伤害触发 | `damage_accumulation` | 开 | 开 | — |
| 可编程脉冲序列 | `sequence` | 开 | 开 | 开 |
| 无线红石 | `wireless_redstone` | 开 | 开 | 开 |
| 虚拟命令方块 | `command` | 开 | — | — |
| 目标感应 | `sensor` | 开 | 开 | 开 |
| 目标对准 | `navigation` | 开 | 开 | 开 |
| 接触传感器 | `contact_sensor` | 开 | 开 | 开 |
| 速度感应器 | `velocity_sensor` | 开 | 开 | 开 |
| 声音感应器 | `sound_sensor` | 开 | 开 | 开 |

## 攻击

| 模块 | 配置键 | 普通 | 生存 | 红石 |
| --- | --- | --- | --- | --- |
| 召唤武装 | `summoned_weapon` | 开 | 开 | — |
| 持续范围伤害 | `surface_field` | 开 | 开 | — |
| 感应地雷 | `sensor_mine` | 开 | 开 | — |
| 球形爆破 | `sphere_blast` | 开 | 开 | — |
| 斩击 | `slash` | 开 | 开 | — |
| 近战攻击 | `melee` | 开 | 开 | — |
| 喷火 | `flame` | 开 | 开 | — |
| 箭矢发射 | `arrow` | 开 | 开 | — |
| 枪武器 | `gun` | 开 | 开 | — |
| 迫击炮 | `mortar` | 开 | 开 | — |
| 能量球 | `energy_orb` | 开 | 开 | — |
| 悬浮追踪弹 | `homing` | 开 | 开 | — |
| 激光束 | `laser` | 开 | 开 | — |
| 落地雷 | `ground_strike` | 开 | 开 | — |
| 地震波 | `quake` | 开 | 开 | — |
| 牵引 | `pull` | 开 | 开 | — |
| 范围冻结 | `freeze` | 开 | 开 | — |
| 抓取／束缚 | `grab` | 开 | 开 | — |
| 冲击波 | `pulse` | 开 | 开 | — |

## 功能

| 模块 | 配置键 | 普通 | 生存 | 红石 |
| --- | --- | --- | --- | --- |
| 场地边界 | `arena` | 开 | — | — |
| 部位伤害修正 | `armor` | 开 | 开 | — |
| 生命值调整 | `health_adjustment` | 开 | 开 | — |
| 直线移动 | `linear_movement` | 开 | 开 | 开 |
| 自动朝向 | `auto_facing` | 开 | 开 | 开 |
| 信号转向 | `signal_turn` | 开 | 开 | 开 |
| 陀螺仪 | `gyroscope` | 开 | 开 | 开 |
| 悬停锚点 | `hover_anchor` | 开 | 开 | 开 |
| 视觉特效 | `visual_shockwave` | 开 | 开 | 开 |
| 扭曲拖尾 | `distortion_trail` | 开 | 开 | 开 |
| 粒子特效 | `particles` | 开 | 开 | 开 |
| 血条显示 | `health_bar` | 开 | 开 | — |
| 物品显示 | `item_display` | 开 | 开 | 开 |
| 触发音效 | `trigger_sound` | 开 | 开 | 开 |
| 声音 | `sound` | 开 | 开 | 开 |
| 战斗背景音乐 | `bgm` | 开 | 开 | 开 |
| 肢体战利品 | `loot` | 开 | — | — |
| 蓝图生成 | `blueprint_spawn` | 开 | — | — |
| 实体受击框 | `entity_hitbox` | 开 | 开 | — |
| 方块交互 | `block_interaction` | 开 | 开 | 开 |
| 断肢破坏 | `part_break` | 开 | 开 | — |
| 消息显示 | `message_display` | 开 | 关 | 关 |
| 推进 | `propulsion` | 开 | 开 | 开 |
| 运动阻尼 | `motion_damping` | 开 | 开 | 开 |
| 实体穿透 | `entity_pass_through` | 开 | 开 | 开 |
| 光源 | `light_source` | 开 | 开 | 开 |
| 高度控制 | `altitude_control` | 开 | 开 | 开 |
| 跨阶辅助 | `step_assist` | 开 | 开 | 开 |
| 生物模型 | `mob_model` | 开 | 开 | 开 |
| 主人变更 | `change_owner` | 开 | 开 | — |
| 瞬移闪避 | `ender_dodge` | 开 | 开 | — |
| 相对跟随 | `relative_follow` | 开 | 开 | 开 |

# 开发 Java 模块附属

[English 与完整代码示例](MODULE_ADDON_API.md) · [文档目录](README.md) · 0.1.614

## 从示例开始

使用 Java 21 在项目根目录运行 `./gradlew exampleAddonJar`，Windows 使用 `.\gradlew.bat exampleAddonJar`。参照 [Marker Chime](../examples/module-addon/src/main/java/dev/sablelife/exampleaddon/ExampleModuleAddon.java) 和[依赖声明](../examples/module-addon/src/main/resources/META-INF/neoforge.mods.toml)。独立项目可用 `compileOnly files('libs/sablelife-1.21.1-v0.1.614.jar')` 编译。请在客户端与服务端安装同一版本的本体和附属，在双方的模组构造函数中注册定义。示例声明的最低版本仅覆盖该示例所用的接口。

## 生命周期

在 `dev.sablelife.api.module` 中使用 `ModuleDefinition` 指定分类、核心类型、标记方式和数值选项。使用自己的命名空间并保持模块 ID、选项键和翻译键稳定。`NONE` 无需标记，`POINT` 标记一个面，`AREA` 标记两个角。通过 `ModuleContext` 获取转换后的世界坐标和法向量。

核心可运行、标记有效且触发条件满足时，服务端调用 `onStart`，同一刻开始调用 `onTick`。触发结束或运行状态清理时调用 `onStop`。下次激活会新建行为实例。临时状态放在实例内，持久设置放入选项，回调结束后不要缓存上下文。遵守[各核心权限与禁用列表](MODULE_AVAILABILITY_ZH.md)，为生存生命核心提供功能时需自行处理适用的能源规则。

## 设置与招式组

双方通过 `CoreSettingsRegistry` 注册设置页。`CoreSetting.choice` 使用稳定选项 ID 保存选择，翻译键负责显示名称。每个招式最多启用 16 个附属条件，带命名空间的条件 ID 最长 64 个字符。升级时检查旧选项、标记和触发条件能否继续使用。

## 查询、信号与事件

- 在服务端线程使用 `CoreStatusApi.read(level, creatureId)`，模块回调中也可调用 `context.coreStatus()`。
- `CoreTargetApi.search(level, coreId, query)` 使用核心的索敌规则。可选 `PLAYERS`、`MOBS`、`LIFE_CORES`、`ALL`。半径大于 0 且不超过 64 格，返回数量上限可设为 1–32。视线检查最多处理 64 个已排序候选。每个核心每刻最多四种不同查询，相同查询复用结果。遇到 `LIMIT_REACHED` 可在后续刻重试。感应器的独立设置见[索敌指南](TARGETING_ZH.md)。
- 启用内部频道并使用面板中从 1 开始的编号。`CoreSignalApi.pulse` 可输出强度 1–15、持续 1–12,000 刻的信号。多个来源取最强值，同一来源在同一频道重复发送相同强度的重叠脉冲会延长信号。锁存设置仍生效。
- 在 NeoForge 游戏事件总线上监听 `CoreDeathEvent`。死亡、解除和其他生命周期通知的用途不同，具体回调与示例见[英文参考](MODULE_ADDON_API.md#core-death-notification)。涉及主人变更时请查阅[主人与聊天事件](OWNERSHIP_API_ZH.md)。
- 自定义核心覆写物品可复用内置交互与 HUD。自绘 HUD 时沿用已加载结构和视线检查，自定义服务端操作前通过 `CoreOverrideApi.status(core, player)` 检查状态。

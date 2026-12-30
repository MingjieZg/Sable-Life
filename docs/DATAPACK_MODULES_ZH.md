# 数据包模块

[English](DATAPACK_MODULES.md) · [文档目录](README.md) · 0.1.614

把 [Alarm 示例](../examples/datapack-alarm/) 放进存档的 `datapacks` 目录，确保 `pack.mcmeta` 位于这个包的根目录。启用并执行 `/reload`。在核心里添加 Alarm，选择内部无线频道触发，标记一个方块面。信号接通时响一次，断开后再次接通即可重放。

## 定义与限制

在自己的命名空间下建立 UTF-8 文件 `data/<namespace>/sablelife/modules/<name>.json`。存档使用 `<namespace>:datapack/<name>`。更新时保留这个 ID 与选项 ID。同路径冲突按数据包优先级处理。

- `format` 为 `1`。`name`、`description` 和选项 `label` 支持字符串或含 `en_us` 和可选 `zh_cn` 的对象。缺少中文时使用英文。
- `cores` 从 `heart`、`survival`、`redstone` 中至少选一种。`mark` 可用 `none`、`point`、`area`，分别表示无需标记、单点和区域。
- `options` 最多八个数值选项，每项包含 `id`、`label`、`min`、`max`、`default`。新增项在玩家编辑前使用默认值。0.1.404 仅支持四项。0.1.614 网络协议为 54，服务器与客户端应使用同一版本。
- `on_start` 支持 `play_sound`。填写已注册的音效 ID，在第一个标记面播放，无标记时从核心播放。音量范围 0–2，音调范围 0.5–2，默认都为 1。可直接填数值或引用 `{"option":"volume"}`，被引用选项的整个取值范围都要合法。

## 重载与恢复

服务器最多读取 64 条有效定义，每个文件不超过 8 KiB。错误定义单独跳过，日志会指出文件、数据包与原因。定义未变时，`/reload` 会延续当前激活。移除定义后模块停用，原有设置、标记和触发方式保留。恢复相同 ID 的定义后可以继续使用。管理员可通过[全局或分核心禁用列表](MODULE_AVAILABILITY_ZH.md)限制模块。

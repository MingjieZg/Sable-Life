# 蓝图功能与 Sable Photomancy

[English](PHOTOMANCY_COMPATIBILITY.md) · [文档目录](README.md) · 0.1.614

未安装 Photomancy 时，Sable Life 仍可运行。蓝图生成器放置、[自然生成](WILD_ENCOUNTERS_ZH.md)、竞技场重生模板录制和死亡重建需要兼容的 Photomancy。录制模板还需要创造模式和管理员权限。

## 如何判断兼容

编译与原生测试基准为 Photomancy 1.0.1。新版若保留所需接口也可用。当前 Minecraft 1.21.1 / NeoForge 环境中，Create 最低为 6.0.10，Sable 最低为 2.0.5。这两个依赖按版本范围加载。允许加载的新版仍需单独验证实际行为。

启动时会检查蓝图映射、重建接口和恢复模块与库存所需的 `BlueprintNbtPolicies.resolve`。新增方法通常不影响兼容。删除方法、修改签名、改变访问权限或静态属性，都可能使检查失败。工具诊断接口单独检查。

## 功能不可用时

1. 在服务器日志中查找缺失的依赖或不匹配的方法。兼容检查失败时，相关功能停用，已有重生任务暂停。
2. 备份存档，在副本中安装接口兼容的版本并重启。检查模板、库存和标记能否恢复，再验证连续重生。
3. 维护依赖时可用 `PhotomancyApiContractTest` 验证接口变化。联机、其他附属和新版本的实际行为需在对应环境复测。

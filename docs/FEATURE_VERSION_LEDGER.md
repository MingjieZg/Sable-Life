# 功能累计编号 / Feature ledger

0.1.614 本地测试包累计收录 338 项独立功能。编号用于追踪功能，同一版本重新打包、修改布局或整理文档不增加计数。各版本的具体变动见[中文更新清单](UPDATE_0.1.320_TO_CURRENT.md)。

The 0.1.614 local test build covers 338 feature entries since 0.1.320. Rebuilds, layout adjustments and documentation edits keep the same count. See the [English changelog](UPDATE_0.1.320_TO_CURRENT_EN.md) for changes by version.

## 统计口径

- 基线为 0.1.320，该版本已有功能不重复计算。
- 按独立功能点归并：包括新增核心、模块、控制方式、管理与保护能力；不等于独立模块数量。
- 同一功能后续的修复、改名、配色、排版及收费数值微调不重复算新增功能。新增独立控制或管理员配置能力可单列。
- 以下清单以本地 0.1.327 累计清单、0.1.328 实现及后续已完成项为依据，每个功能点只记录一次。
- **0.1.404** 预发布时累计 85 项。**0.1.425** 最初按累计 105 项编号（320 + 105），目前交付的同版本本地测试包已包含第 106–113 项。
- 后续每新增一个独立功能点就在此登记。纯修复不计入新增功能，打包时不得覆盖已发布的同名文件。
- LittleTiles 渲染诊断附加包 1.0.0 是临时、独立的客户端排查工具，不纳入本体新增功能计数，也不改变 0.1.425 的版本或渲染逻辑。 / The standalone LittleTiles diagnostic addon is not counted as a new main-mod feature.
- LittleTiles 网格恢复兼容测试包 `1.0.0-test1` 属于独立修复候选，不新增本体功能编号。 / The standalone mesh recovery candidate is a compatibility fix and does not increment the main feature count.
- LittleTiles 网格恢复纳入本体时仍作为可选客户端兼容修复，不新增功能编号；保留配置开关、版本与接口检查及外置包优先处理。 / Integrating the optional client recovery adapter is a compatibility fix, with configuration and dependency guards, not a new feature count.
- 箭矢碰撞查询的世界／结构坐标统一属于修复，不新增功能编号或改变存档格式。 / Normalizing arrow collision query coordinates is a fix and does not change the feature count or save format.

## 已登记的功能点

0.1.470 的本地术语维护统一无线频道输出模式与当前操作说明，手册修订 280；仅调整名称、帮助和配置说明，不新增功能编号。 / Local terminology maintenance for 0.1.470 aligns Wireless Channel output modes and current instructions in manual revision 280. Names, help and configuration descriptions do not add a feature entry.

推进与运动阻尼登记为第 117、118 项，推进世界方向为第 119 项，观察工具的生存合成为第 120 项。0.1.452 包含第 128、129 项。0.1.456 合入第 130–133 项。0.1.457 登记蜂巢护盾为第 134 项。0.1.458 登记无线红石断电渐降为第 135 项。生存生命核心的液体燃料、目标对准的侦测内半径、优先目标和方形场地边界分别登记为第 136–139 项，待发布。 / Version 0.1.452 adds entries 128 and 129. Version 0.1.456 includes entries 130–133. Honeycomb Shield is entry 134 in 0.1.457. Wireless Redstone release ramp is entry 135 in 0.1.458. Survival Heart Core liquid fuel, the Target Alignment detection inner radius, Priority Targets, and the square arena boundary are unreleased as entries 136–139.

1. 核心玩家名字白名单，支持离线名字、忽略大小写及 All 目标。
2. 每核心目标优先级排序。
3. Owner 绑定，连接跟随、朝向、导航、感应、主人保护和击杀署名。
4. 服务器共享阵营、单阵营归属及同阵营友伤控制。
5. 普通生命核心开放生存编辑的管理员总开关。
6. 独立生存生命核心及其生存设置和合成配方。
7. 能源补充界面、材料目录、价值预览与确认入账。
8. 多种材料及材料块的服务器能源兑换目录。
9. 按已付生命保留余额、激活时仅补生命差额计费。
10. 按实际恢复生命量收费。
11. 余额不足时使用剩余生命激活，以及生命清空后自动解除。
12. 核心物品的一次性能源余额凭证，防止复制重复兑现。
13. 蓝图复制时重置能源与已付生命，避免复制资产。
14. 模块实时能源预估与计算公式提示。
15. 管理员按模块配置能源费率。
16. 攻击与强控制模块接入服务端能源结算。
17. 生存核心按减伤程度和开启时间收费的部位免伤。
18. Move Set 忽略目标／生命条件参与抽选。
19. 红石核心支持 Move Set。
20. 红石核心支持安全直线移动。
21. 可配置尺寸、偏移和标记部位的实体受击框。
22. Hybrid 结构与实体混合伤害入口、共享生命及可识别重复命中处理。
23. 管理员配置同时启用的实体受击框数量。
24. 生物受击反击时选择最近的有效受击框。
25. 实体框主动吸引敌对及带反击 AI 生物的可选行为。
26. 解除工具可经适用实体受击框解除生命化。
27. 可合成、仅解除生存核心的生存解除剪刀。
28. 方块右键交互模块，支持一次与重复发动。
29. 方块交互的世界／标记结构模式，以及范围和位置控制。
30. 随部件移动、支持染色的连续激光表现。
31. 激光垂直扫射角，可与水平扫射组合。
32. 自定义弹射物始终面向镜头。
33. 喷火扇形、开角及末端厚度。
34. 定向牵引范围。
35. 稳定吸入运动方式。
36. 屏幕震动频率调节。
37. 标记和实体框的连续轮廓预览。
38. 无线红石标记面的斜纹预览。
39. 自身死亡信号及可脱离本体持续的外部脉冲。
40. 玩家挖掘禁止／全时段／仅死亡后三种模式。
41. 玩家挖掘掉落开关。
42. 普通断肢自动清理及延时设置。
43. 结构被外部永久删除后的所有权、加载与队列清理。
44. 管理员世界残留扫描与清理命令。
45. 蓝图生成模块及核心检查。
46. 蓝图固定世界点／跟随标记生成模式。
47. 蓝图生成基准、起始距离、XYZ 偏移及旋转控制。
48. 蓝图模板选择跨解除生命化保留。
49. 蓝图实际模型投影预览。
50. 服务器可配置的蓝图投影规模上限。
51. 自然生成管理工具及逐模板规则。
    - 0.1.470 测试版补充。野外蓝图生成工具第三人称使用与指挥棒等长的薄立体模型，保留原有第一人称握姿与物品栏图标。 / The 0.1.470 test build gives the Wild Encounter Tool a thin third-person model matching the Command Wand's held length. It keeps its first-person pose and inventory icon.
52. 自然生成可选择是否激活核心，支持无核心普通结构。
53. 群系双面板选择、搜索及主世界群系集合（海洋类除外，海洋可单独添加）。
54. 自然生成的地表定位及离地间距。
55. 露天、边界障碍检查和可选清理重叠树木条件。
56. 自然生成阵营选择及隐藏的 Wilds 阵营。
57. 自然生成规则复制。
58. 一条规则跟踪多个对象、数量上限及逐对象寿命／无人清理记录。
59. 自然生成列表显示每个模板的当前对象数量。
60. 按模板清除当前所有对象，支持持久清理队列。
61. 生成后放生，脱离规则计数与清理。
62. 公开／私人阵营。
63. 基于玩家 UUID 的邀请、接受及成员管理，玩家可加入多个阵营。
64. 多个双向结盟、非传递关系，以及双方同意的盟友误伤。

65. 自动自然生成支持创造玩家，仍排除旁观者。

66. 自然生成按完整蓝图边界清除障碍及凸起地形，并保护不可破坏与容器等方块。
67. 自然生成蓝图方块、部件数、数据、占地尺寸、落点扫描和清障容量独立服务器配置。

68. 每蓝图刷新密集程度面板：成功冷却、失败重试、每轮搜点次数及自动刷新距离，保存到世界规则并在运行时生效。

69. 每条自然生成蓝图自定义出生全服公告：成功生成后广播，留空关闭，支持试生成和放生，世界重启后保留。

70. Visual Effects 径向模糊样式：以实际发射点世界投影为中心向外拉伸画面，支持强度、持续时间与中心清晰半径，保留旧圆环默认行为。

71. 自然生成出生公告可选附加实际生成坐标；每规则保存，空白公告自动禁用并取消选择。

72. 箭矢／枪武器／迫击炮自定义弹射物的局部 X/Y/Z 模型旋转，跟随飞行姿态并同步、持久保存。

73. 标记点血条显示模块：部件跟随、面向观看者、柔边红色血量，宽度／高度／初始距离可调，支持预览及生命状态清理。

74. 血条样式可切换长方形／半圆端头，并使用物品栏灰紫色细边框。

75. 血条可选始终显示／受伤后显示，并按最后一次实际掉血后的可调时间隐藏。

76. 每个血条模块自定义可见距离，默认 64 格、范围 1–256 格，按血条中心距离即时隐藏／恢复。

77. 自然生成工作台保护：默认水平半径 64 格，按整张蓝图占地边缘检查并覆盖所有高度；分批建立持久化区块索引，工作台变更直接维护缓存，未知区域等待，服务器可配置半径或关闭。

78. 激光水平／垂直扫射分别设置度/秒，非零角度时显示对应速度；默认自动兼容旧时序。连续光束逐帧平滑过渡。

79. 激光自选额外粒子开放沿光束间距，保持有界采样与共享显示预算。

80. 服务器按玩家设置可创建阵营数量，默认 1、0 不限制、权限等级 2+ 豁免；独立于加入多个阵营，保留原有阵营，失败原因明确提示。

81. 自然生成出生公告支持 & 颜色、粗体、斜体及其他标准格式与十六进制颜色；保存原始代码、广播解析样式，提示列出格式及 256 字符限制。

82. 标记点血条可在上方显示所属生命体名字，保留颜色和格式；名字独立大小与间距、显示开关，沿用血条触发、显示时机、距离与清理。

累计计算：320 + 82 = 402；下一新增功能：402 + 1 = 403。Loot 单次复制修复、手册标签简化和界面对齐不重复计为新增功能。

2026-11-08 修订包 0.1.402-fix1：移动／对齐预览、说明与默认值调整；累计功能尾号仍为 402，下一新增功能 403。

2026-11-08 当前已交付 0.1.402-fix4／协议 45／手册 194；之后源码恢复生存核心弹射物目标瞄准，手册 195，未打包。均为既有功能修正，仍为 82 项；下一独立功能 403。完整当前清单：[320 至当前](UPDATE_0.1.320_TO_CURRENT.md)。

83. 视觉特效新增聚能、机械刻度环、护盾碎裂、喷口焰流、平面能量裂纹、回声光环及符号；支持颜色、大小、时长、动画速度和跟随部件／固定位置。属于一个新增功能，源码版本进入 0.1.403；协议 46，手册 197。

84. 自定义模块扩展，支持 Java 附属注册，以及 JSON Datapack 定义与 `/reload`。包含标记点铃声与警报示例。

85. 生物类型白名单。可搜索原版和模组生物，并从自动索敌中排除选中的类型，支持全部目标。

第 84、85 项随 0.1.404 交付。药水效果免疫与接触伤害去重作为修复列入本版更新说明。

86. 断肢破坏模块，可跟随触发器或监听部位累计伤害，破坏单点或同一 Sable 子结构上的两点范围。招式沿用攻击标记失效判定。当前源码补充破坏音效，在方块实际破坏时播放一次。

87. 累积伤害模块可切换全生命体或单个 Sable 子结构监听，旧设置沿用全身监听。第 86、87 项登记在当前源码。
88. 枪武器、箭矢发射、迫击炮和悬浮追踪弹可选曳光拖尾，支持颜色、长度与宽度。旧设置继续使用粒子拖尾。
89. 实体受击框可开启反击白名单生物。造成实际伤害的个体在 15 秒内恢复目标资格，沿用原有锁定和索敌规则。
90. 生命核心和生存生命核心可自定义结构受击粒子，调整类型、总数和散布。旧核心默认保留暗红心。
91. 持续伤害区域可在生成后延迟爆破一次，沿用圆形或矩形范围。支持地形破坏、爆破粒子和音效。重复命中刷新区域时保留原倒计时和引爆状态。
92. 核心遥控器可换绑，打开同维度已加载核心的面板。普通生命核心只允许创造模式绑定和远程打开，服务器按当前操作者验权。
93. 生物白名单支持被动生物和中立生物预设，服务器可通过实体类型标签扩充。
94. 核心遥控器支持激活已绑定的普通或生存生命核心，沿用核心的激活规则和能量结算。
95. 模块列表支持多选和批量分组。右键分组标题可在原列表勾选要加入的模块、取消勾选要移出的成员，确认后一次保存。
96. 直线移动新增标记世界位置模式，按核心位置对齐终点，可由信号或招式触发。属性栏只显示当前移动和目标方式适用的设置。
97. 指挥棒可绑定一个核心，临时指定生物或世界坐标，供自动朝向、目标对准及直线移动使用。继续沿用模块自身的触发方式。最远可瞄准 128 格内已追踪的生物或已加载的地形，准星指向的已追踪生物可在原版实体渲染距离外显示光灵描边，地形绿框会被方块遮挡。左键可点中其他已激活生命体的结构方块。手动指令跳过模块索敌距离，目标对准的索敌上限提高到 256 格，与自动朝向和直线移动一致。操作手册说明临时目标和模块执行顺序。工作台配方沿右上至左下依次放入红石粉、紫水晶碎片和木棍。
    - 0.1.470 测试版补充。指挥棒第三人称使用保留原贴图的薄立体模型，与篡夺工具等长。第一人称沿用原来视角。 / Follow-up in the 0.1.470 test build. The Command Wand keeps its original pixel art and first-person pose. Its third-person model has the same held length as the Override Tool.
98. 迫击炮的目标位置模式支持独立的视线遮挡开关，发射和预览使用同一筛选，旧模块默认关闭。
99. 统一内置攻击模块的索敌视线选项。箭矢、枪武器、斩击、激光、落地雷、地震波、球形爆破、范围冻结、冲击波、抓取／束缚和召唤武装新增开关。新建模块默认开启，已有设置和旧存档的索敌行为保留。开启时，激光目标移入遮挡后，已发射的光束沿最后的方向持续到本轮结束。
100. 招式新增「沿用选招目标」，直接安排的瞄准型攻击优先使用选招目标，多目标仍可补足其余名额。新招式默认开启，旧招式缺少设置时沿用关闭。手册修订 211。
101. 指挥棒可单独设置目标对准、自动朝向和直线移动是否接收指令。新旧指挥棒缺少设置时默认全开，时长滚轮步长为 5 秒。手册修订 212。
102. 指挥棒新增独立的「武器跟随左键目标」，默认关闭。支持的瞄准型攻击依序使用指挥棒目标、选招目标或自身索敌结果，仍遵循原有触发和武器目标限制。多目标武器照常补选。手册修订 213。
103. 场地边界新增独立的玩家死亡倒计时。新模块默认 5 秒，已有模块沿用原倒计时时长。手册修订 214。
104. 消息显示模块可通过触发信号顺序发送聊天消息、屏幕标题或操作栏消息。聊天消息带有生命体名称前缀。可设置消息间隔、接收半径和文本格式，标题支持副标题。普通生命核心可开启全服广播，需在创造模式下具备管理员权限才能编辑。归入功能分类，每条消息可设置发完后等待的时间。手册修订 218。
105. 粒子选择器新增五种动态符号（!、?、...、×、⚡）、金属碎屑和故障电火花。每种均支持 RGB 染色、大小和寿命调整。手册修订 221。
106. 生存生命核心的补能槽可由漏斗和兼容的物品管道供料。可开启自动补能，燃料随核心移动，并可在同一世界挖下后重新放置取回。手册修订 222。
107. 蓝图生成可接替首领进入第二阶段，或生成跟随场地约束的召唤物。场地追踪战斗和重置，手册修订 223。
108. 场地边界可单独设置刷新成功和被击败的全服公告。手册修订 223。
109. 场地边界支持跨阶段战斗限时，开启后默认 5 分钟，超时恢复第一阶段。手册修订 224。
110. 场地战斗计时支持可自定义的开战和剩余时间标题，预填中英文示例并支持格式码。手册修订 225。
111. 可选兼容 Let it Walk! 0.1.5，将仍连接的机械腿所受伤害传给车身的生命核心。同一发投射物或同一次爆炸按核心去重，涵盖多条腿和重叠的 Hybrid 受击框。
112. 部位伤害修正的每条阶段规则可按信号分别设置通用、近战和弹射物直击修正，适用于结构本体、实体受击框和 Hybrid。手册修订 227。
113. 无线红石可添加最多八个共用设置的输出面。第 1 面用底部的标记和预览按钮，其余各面在属性页独立标记、预览和移除，预览显示编号。手册修订 232。
114. 信号转向可在每次触发或招式动作开始时随机选取一个水平转向角度，范围可调，可搭配直线移动实现无目标巡游。手册修订 233。
115. 信号转向可选择与陀螺仪同时运行，支持方向信号和随机水平转向，默认关闭。手册修订 234。
116. 世界／服务端可允许未适配的领地接口使用核心遥控器与远程检查工具，默认关闭。已适配的实际权限及其他核心访问规则继续有效，拒绝时显示模组 ID 和配置项。手册修订 237。
117. 独立推进模块：单点爆发冲量或持续推力，方向角、持续时间、间隔和可选推进方向限速；原生施力并保留惯性。 / Propulsion: marked-point impulse or thrust with optional directional speed control.
118. 独立运动阻尼模块：世界或标记面六方向独立强度和速度阈值，重心制动，信号或定时生效。 / Motion Damping: six directional braking settings with world/local frames and timed or signal activation.
119. 推进可选择标记面或固定世界方向，世界模式提供北、南、东、西、上、下及角度偏移。旧设置默认沿用标记面，普通预览和观察工具保持一致。 / Propulsion supports marked-face or fixed world directions, with six world axes and angle offsets; existing settings retain marked-face behavior.
120. 观察工具可用1个望远镜和1个红石粉无序合成，获得望远镜后解锁配方书，并补充中英文手册获取与绑定步骤。 / The Inspection Tool is craftable with one spyglass and one redstone dust, shapeless, with recipe-book unlocking and bilingual crafting/binding instructions.
     - 0.1.470 测试版补充。观察工具的「模块预览」支持按名称即时搜索，保留已勾选的模块。手册修订 298。 / The 0.1.470 test build adds live name search to the Inspection Tool's Module previews. Active selections remain checked when the list is filtered. Manual revision 298.

每个核心的默认模块上限提高至 256，服务器配置范围为 16–1024。大型核心按需同步模块详情，数据复制器压缩较大的配置。手册修订 230。

场地战斗计时提醒增加屏幕标题与聊天栏显示选项，旧设置默认沿用屏幕标题。归入第 110 项，手册修订 228。

0.1.404 中的视觉特效选择器补充页码显示和左右翻页，归入第 83 项。

0.1.404 中的服务器蓝图选择页改为三列，并可切换生成后是否激活核心。新模块默认开启，已有模块保留原值。归入第 45 项。手册修订 215。

0.1.404 中的新指挥棒默认开启「武器跟随左键目标」，旧指挥棒沿用原有设置。归入第 102 项。手册修订 216。

指挥棒在没有已保存开关时默认开启「武器跟随左键目标」。已保存的开关按原值读取。归入第 102 项。

消息显示可由自身死亡事件触发，剩余消息可在本体清理后继续发送。归入第 104 项，手册修订 219。

服务器现在可开启生存生命核心的消息显示，默认关闭。开启后接收者须在同维度且在设定范围内。归入第 104 项，手册修订 220。

Java 附属和 Datapack 模块支持按核心类型停用，已有全局禁用配置继续生效。归入第 84 项。

- 0.1.425 — Signal Logic gate picker and analog comparisons. Wireless Channel gains up to 64 individually marked output faces.
- 0.1.425 local prototype — The Inspection Tool binds to a core and displays selected module ranges, directions and marks with world labels. It uses the spyglass texture.
- 0.1.425 — Named wireless channel output faces and numbered in-world previews.
- 0.1.425 — Wireless Redstone module output faces expand from 8 to 64 per module. Existing marks retain their numbering. Manual revision 235.
- 0.1.425 — Auto facing can bind to a named Target sensor on the same core and follow its detected target. Bindings use module IDs across renaming, reordering, saves, full configuration copies and blueprints. Manual revision 236.

无线频道和无线红石输出面的新增上限默认16，可通过 maximumRedstoneOutputFaces 设为1–64。旧64面保留并继续运行，归入第113项。手册修订239。

运动阻尼六方向改为紧凑单页，归入第118项，不增加功能编号。 / Compact single-page damping editor remains part of feature 118.

观察工具换用用户自绘的16×16贴图及普通手持工具模型，不增加功能编号。 / The Inspection Tool uses the authored 16×16 texture and handheld item model, without adding a feature count.

121. 管理员蓝图生成指令：名字补全、默认地表定位、可选固定坐标与 true/false 激活；独立队列和失败清理。 / Administrator blueprint spawning with name completion, surface or exact placement, activation toggle and isolated jobs.
122. `/sablelife help` 与直接输入 `/sablelife` 显示中英文指令语法与简短用途。 / Bilingual command help lists syntax and concise purposes.

123. 新增独立「信号接触传感器」：可勾选地形、其他 Sable 结构、玩家、生物和弹射物，设置起始距离、局部 XYZ 尺寸和水平／垂直角度。支持 Move Set 激活窗口、持续输出和指定时长的首次接触脉冲，排除自身连接部件和弹体；中英文手册修订243。 / Added the independent Signal Contact Sensor: check terrain, other Sable structures, players, mobs and projectiles; configure Start distance, local XYZ size and angles. Supports Move Set windows, Hold and timed contact pulses, excluding own connected parts and projectiles. Bilingual manual revision 243.

0.1.444 修正第111项的 Let it Walk! 0.1.5 死亡清理：主体清理附属脚段及其中的独立核心；独立脚核心死亡不会反向清理主体。未扩大标记或普通伤害归属范围，不新增功能编号。 / Fixed Walker attachment death cleanup without changing marking scopes or independent damage ownership; remains feature 111.

0.1.444 手册修订245：移除游戏内 Let it Walk 关系说明，清理与伤害代码不变，不新增功能编号。 / Manual-only removal of Let it Walk relationship notes; no behavior or feature-count change.

124. 0.1.445：核心碰撞破坏支持草花等无碰撞体装饰物；保护预设补充常见自然植物。近战新增独立“破坏方块”开关，沿用保护清单与掉落偏好，旧设置默认关闭。 / Collision breaking includes outline-only decorations, the optional protection preset covers common plants, and Melee gains an independent terrain-breaking toggle with compatible Off defaults. Manual revision 246.

0.1.446：第124项改为每个近战模块独立的保护方块白名单；445已启用的模块一次性复制旧核心清单，编辑不再联动。手册247，不新增功能编号。 / Feature 124 now uses per-Melee protected lists with one-time 445 migration and independent edits. Manual 247; no new feature count.

125. 0.1.447：无线红石输出缓冲（0秒默认关闭），最终输出断电后保持最后强度指定时长；三个输出目的地一致，生命周期清理不延迟。 / Wireless redstone output buffer holds the last strength after output ends, defaults Off, and applies to all three destinations with immediate lifecycle cleanup. Manual248.

0.1.448：核心遥控器未适配领地开关的新配置默认值改为true；旧值保留，不自动迁移，实际已适配权限逻辑不变。手册249，不新增功能编号。 / New-config default true for unsupported-claim remote access; saved values and supported checks retain their behavior. Manual249; no new feature count.

126. 0.1.449：俄语本地化（原译 Bill-Fasber，PR #5）与按窗口适配、分页的语言选择器；维护者补齐新版文本，三语资源与手册引用校验。手册250。 / Russian localization credited to Bill-Fasber, adaptive paginated language selection and three-language resource/manual validation. Manual250.

0.1.449-fix1：添加目录按信号、攻击、功能稳定分组，接触传感器放在目标传感器旁边；保留个人预设顺序，不改能力位或执行顺序。纯界面修复，不新增功能编号，手册250。 / Client-only catalog grouping fix places Contact Sensor beside Target Sensor, retaining personal preset order and stable capability/execution order; no new feature count. Manual250.

127. 0.1.450：自动朝向的自身局部左右、上下小数瞄准偏移，默认0、滚轮0.1格；新模块碰撞检查默认关闭，旧设置与传感器绑定保留。无线红石缓冲滚轮调整属于配套修复，不另计功能编号。手册253。 / Decimal local left/up Auto Facing aim-origin offsets, default0 with a 0.1-block wheel step. New modules default collision Off while old settings and sensor bindings remain intact. Buffer scrolling is an accompanying fix, not a new feature entry. Manual253.

0.1.450 配套调整：近战破坏设置置于属性末尾，提供独立碎块／掉落开关与背包保护名单样本；扩展现有近战地形功能，不重复计入新增功能数。 / Melee breaking controls move to the end, with independent debris/drop switches and inventory protection samples; these extend existing terrain breaking without a separate feature count.

128. 0.1.452：生存生命核心的模块地形破坏可由服主统一关闭，涵盖近战、激光与爆破。 / Server owners can disable terrain damage from Survival Heart Core melee, lasers, and blasts.

129. 0.1.452：可设置失去视线后的目标保留时间，Target Alignment 和 Move Set 可以共用目标传感器的目标记录。 / Configurable target retention after losing sight, with shared Target Sensor records for Target Alignment and Move Set.

130. 0.1.452-review.4：Photomancy 蓝图携带阵营设置和直接盟友引用。玩家可在目标地图绑定、另建或跳过，确认的映射随目标存档保存。 / Photomancy blueprints carry faction settings and direct ally references, with permission-checked assignment and saved mappings in the destination world.

131. 实体穿透测试版：按标记或全身范围，为已触发的生命体关闭玩家和生物的移动碰撞。手册修订 256。 / Entity Pass-Through lets players and mobs move through a marked substructure or the whole connected body while triggered. Manual revision 256.

132. 近战破盾测试版：玩家成功格挡启用破盾的近战攻击后，盾牌进入原版 5 秒冷却。可选音效从被破盾玩家的位置播放给附近其他玩家。手册修订 258。 / Melee shield disabling applies the vanilla five-second cooldown when a player blocks a hit. An optional positional sound plays for nearby players when the shield is disabled. Manual revision 258.

133. 近战击退控制。额外击退为 0 时可编辑「原版受伤击退」，默认开启。额外击退大于 0 时原版击退同时生效，归零后恢复保存的选择。手册修订 259。 / Melee can disable Vanilla hurt knockback when Extra knockback is zero. It defaults to On. Positive Extra knockback enables both, and returning to zero restores the saved choice. Manual revision 259.

134. 0.1.457：视觉特效新增「蜂巢护盾」。平面蜂巢从标记面中心展开，在触发期间保持，触发结束后向中心收拢。手册修订 262。 / Honeycomb Shield reveals a flat honeycomb from the center of the marked face, holds while triggered, and closes inward afterward. Manual revision 262.

135. 0.1.458：无线红石渐变新增关闭时长，触发结束后从当前输出渐变至 0，回落途中再次触发时从当前强度继续。默认 0 秒，沿用输出缓冲。手册修订 263。 / Wireless Redstone Ramp adds a release duration. Output ramps to zero when the trigger ends and resumes from its current strength when retriggered mid-release. The default of 0 seconds keeps Output buffer behavior. Manual revision 263.

136. 待发布。生存生命核心新增 40,000 mB 单液体储槽，支持容器和兼容流体管道注入，可用空桶取液，清空需点击两次确认。服主可按流体 ID 或标签定价，熔岩默认每桶兑换 60 能量。手动兑换支持不足一桶的用量，自动补充能源每 8 tick 可兑换一整桶。 / The Survival Heart Core gains a 40,000 mB single-fluid tank with container and compatible pipe input, bucket withdrawal, and two-click dumping. Servers can price fluids by ID or tag, with lava defaulting to 60 Energy per bucket. Manual conversion accepts partial buckets, and Auto Refuel can convert one full bucket every eight ticks. Unreleased.

137. 待发布。目标对准可按距标记方块的侦测内半径排除过近的目标，适用于自行索敌、关联的目标感应和自定义动作抽选提供的目标。默认 0，预览显示两个生效的半径，指挥棒明确指定的目标或目的地仍可跳过距离限制。手册修订 265。 / Target Alignment gains a detection inner radius measured from the marked block. It applies to its own search, a linked Target Sensor, and Move Set targets. It defaults to zero, preview shows the active radii, and explicit Command Wand targets and destinations still bypass the distance limits. Unreleased, manual revision 265.

138. 待发布。核心可按生物类型或整个模组设置优先目标，红石核心可在「核心设置」的「目标白名单与阵营」中编辑。通过白名单和阵营规则等筛选后，自动索敌优先选取符合条件的名单目标，已有的有效锁定会保留。目标感应和目标对准可选择仅锁定名单内的目标。 / The core’s Priority Targets list accepts individual mob types or all mobs from a mod. For Redstone Cores, open this list from Core settings > Target Whitelist & Factions. Eligible listed mobs come first during automatic acquisition after whitelist and faction checks. Existing valid locks stay in place. Target Sensor and Target Alignment can filter to the list. Unreleased.

139. 待发布。场地边界可设为方形，以标记点为中心并沿世界 X、Z 轴对齐。越界判定、阶段继承、召唤和预览按选定形状运行。原有场地沿用圆形，玩家警告范围独立设置。 / Arena boundary can use a square aligned with the world's X and Z axes around the marked center. Boundary checks, inherited stages, summons, and preview use the selected shape. Existing arenas retain Circle and the player warning range remains separate. Unreleased.

140. 待发布。管理员可短时采样核心的服务端耗时和模块执行频率，按排行找出热点，并查询真实世界中的峰值位置、现位或卸载前的最后记录。 / Operators can briefly profile core tick times and module activity, rank cores, and look up peak, current, and last recorded world positions. Unreleased.

141. 待发布。「扭曲拖尾」新增「翼尖尾迹」。每个标记翼尖可在移动时留下白色细线，尾迹留在生成位置并逐渐淡去。可调节部件局部 X、Y、Z 偏移、线宽、不透明度和寿命，已有模块沿用折射带。手册修订 268。 / Distortion trail gains a Wingtip trail style. Each moving marked wingtip can leave a thin white line that stays in place and fades. Local X, Y, and Z offsets, line width, opacity, and lifetime are adjustable. Existing modules keep Refraction ribbon. Unreleased, manual revision 268.
     - 0.1.470 本地后续。「翼尖尾迹」新增预设和自定义 RGB 颜色，默认白色。每段尾迹沿用生成时的颜色直至淡出。手册修订 296。 / Local 0.1.470 follow-up. Wingtip trail supports preset and custom RGB colors, with white as the default. Each segment keeps the color it was emitted with as it fades. Manual revision 296.

142. 待发布。「目标对准」可用独立于正面的世界标记持续对准指定地点。沿用六方向信号，指挥棒指令结束后恢复该地点，蓝图复制时重映射地点。手册修订 269。 / Target Alignment can aim at a specified world location with a mark separate from its front mark. It uses the six directional signals, returns to the saved location after Command Wand orders, and remaps it on blueprint placement. Unreleased, manual revision 269.

143. 待发布。生命核心设置增加目标优先级面板及默认关闭的「近期伤害优先」。反击期间使用最近 5 秒实际受到的伤害，冷却期间按所选策略索敌。两段时长可独立设置为 1–30 秒，默认各 3 秒。 / Heart Core settings add a priority panel with optional, default-off recent damage ranking. Counterattacks use actual damage the core took over the last five seconds, and cooldown uses the selected strategy. Each duration can be set from 1 to 30 seconds and defaults to 3 seconds. Unreleased.

144. 待发布。目标感应可将当前目标的距离映射为 1–15 的红石信号，失去目标时归 0，支持标记面、内部频道和外部频率。固定强度仍为默认。手册修订 270。 / Target Sensor can map the current target’s distance to a 1–15 redstone signal through its marked face, internal channel, and external frequency. With no target, the output is 0. Fixed power remains the default. Unreleased, manual revision 270.

145. 待发布，测试包沿用 0.1.458 基线。新增 Java 附属近战阶段接口，结构方块和实体受击框共享同一核心的命中记录。附属可提交实际方块命中或世界坐标碰撞箱，并保留原生攻击节奏。 / Java addons can opt into a melee phase that shares one strike claim per Heart Core across body blocks and Entity Hitboxes, with support for validated block contacts and world-space collision boxes. The addon controls native attack timing. Unreleased, with a test build based on 0.1.458.

146. 待发布。红石核心的「核心设置」可填写或清空 Owner 用户名，供支持「主人（Owner）」目标的模块使用。放置和编辑权限会单独检查。手册修订 271。 / Redstone Core settings can set or clear an Owner username for modules with an Owner target option. Placement and editing permissions are checked separately. Unreleased, manual revision 271.

147. 待发布。红石核心可编辑本核心的玩家及生物白名单，绑定有权使用的现有阵营或清除归属，并可处理本核心待绑定的蓝图阵营。阵营筛选用于同阵营和直接盟友的 Sable Life 结构。手册修订 272。 / Redstone Cores can edit their own player and mob target whitelists and assign or clear a permitted existing faction, including a pending blueprint affiliation. Faction filtering covers same-faction and directly allied Sable Life structures. Unreleased, manual revision 272.

148. 0.1.469 分支测试版。创造生命核心可开启「允许篡夺」，并分别设置蓄力、控制时长和冷却。手持篡夺工具指向机身即可预览时长，按住使用键蓄力，受到攻击时打断。篡夺期间按临时阵营筛选目标，指挥棒可指定攻击目标。 / Creative Heart Cores can enable Override with charge, control and cooldown settings. Aim at the body with the Override Tool to preview the duration and hold Use to charge. Incoming attack damage interrupts the charge. While overridden, targeting uses the temporary allegiance and the Command Wand can designate an attack target. Branch test build 0.1.469.
     - 0.1.470 本地后续。「允许篡夺」和三个时长可直接在核心设置第 7 页编辑。关闭篡夺时输入框停用，并保留已有时长。手册修订 297。 / Local 0.1.470 follow-up. Allow Override and the three timers can be edited on page 7 of Core settings. Turning Override off disables the inputs and keeps the saved timings. Manual revision 297.
     - 0.1.470 本地后续。篡夺工具可在已加载且无遮挡的视线内，从最远 64 格处查看已激活组装生命体的篡夺状态。开始及维持蓄力仍要求进入交互距离。手册修订 299。 / Local 0.1.470 follow-up. The Override Tool shows an active, assembled creature’s Override status from up to 64 blocks away in loaded terrain with clear line of sight. Starting and holding a charge requires interaction range. Manual revision 299.
     - 0.1.470 本地后续。成功篡夺可向指定无线频道输出一次强度 15、持续 1 秒的脉冲，频道默认 0 关闭。新增成功机械锁扣声和紫水晶铃声、接管者专属的 3 秒预警与低沉的解除音。手册修订 301。 / Local 0.1.470 follow-up. Successful Override can send one strength-15 pulse lasting 1 second to a configured wireless channel, off at 0 by default. Adds a mechanical lock and amethyst confirmation, a private 3-second warning for the operator, and a low disengagement cue. Manual revision 301.
     - 0.1.470 本地后续。篡夺 HUD 在机体边缘和狭窄缝隙旁最多有 0.8 格预览容差，仍需无遮挡视线。蓄力仍须在交互距离内直接瞄准有效的机体方块。 / Local 0.1.470 follow-up. The Override HUD tolerates up to 0.8 blocks near edges and narrow gaps with clear line of sight. Charging still requires a direct hit on a valid body block within interaction reach.
     - 0.1.470 本地后续。Java 附属可继承 `OverrideToolItem` 从而沿用本体的蓄力与接管，并通过 `CoreOverrideClientApi` 获取 HUD 状态以绘制自定义 HUD。 / Local 0.1.470 follow-up. Java addons can extend `OverrideToolItem` to inherit charging and takeover, and read HUD state through `CoreOverrideClientApi` to draw their own HUD.

149. 0.1.469 分支测试版。激光新增默认关闭的「可被盾牌格挡」。迎着光束举起的盾牌会截停该束激光、光效和地形切割，盾牌耐久按原版规则在配置的伤害间隔结算。手册修订 273。 / Laser adds Shield can block, Off by default. A raised shield facing the incoming beam stops that beam, its visuals and its terrain cutting. Shield wear follows vanilla rules at the configured damage interval. Branch test build 0.1.469, manual revision 273.

150. 0.1.470 分支测试版。方块交互新增「使用物品」开关和单槽。支持 Create: Lightworks 灯具和 Create Aeronautics 激光指示器染色、方块标签扩展和按标记面放置。创造生命核心使用可重复使用的样品，生存生命核心和红石核心使用持久库存。默认沿用空手右键。手册修订 275。 / Block Interaction gains a Use item toggle and one slot. Supports dyeing Create: Lightworks lamps and the Create Aeronautics Laser Pointer, adding dye targets through a block tag, and placing blocks using the marked face. Creative Heart Cores use a reusable sample, while Survival Heart Cores and Redstone Cores use persistent stock. Defaults to empty-hand right-click. Branch test build 0.1.470, manual revision 275.

151. 0.1.470 分支测试版。部位伤害修正新增「弱点」范围，默认覆盖标记方块的任一面。可以缩到单面或面内圆形，也可以用两个对角标记框选最多 32×32 格的扩展矩形。命中弱点时按匹配的弱点规则优先结算。 / Part Damage Modifier adds a Weak point scope that defaults to any side of the marked block. It also supports a single face, a circle on that face, and an extended rectangle of up to 32×32 blocks selected by two corner marks. Matching weak point rules take precedence on a precise surface hit. Branch test build 0.1.470, manual revision 278.

152. 0.1.470 分支测试版。感应地雷可在加载的地面成批部署，支持定点、直线、矩形、圆环、间距和自定义外观。布防后按阵营和目标名单感应，可触发无线脉冲和可选的持续范围伤害。同一模块的重叠区域共享持续伤害间隔。 / Sensor Mine deploys batches on loaded ground with point, line, rectangle and ring layouts, spacing and a custom appearance. Armed mines use faction and target filters and can trigger a wireless pulse and a linked Surface Field. Overlapping fields from the same module share the sustained damage interval. Branch test build 0.1.470, manual revision 279.
     - 0.1.470 本地后续。直线模式可绕部署中心旋转，预览同步。手册修订 281。 / Local 0.1.470 follow-up. Line mode rotates around the deployment center and the preview follows the angle. Manual revision 281.
     - 0.1.470 本地后续。可选弧线抛射或特效后生成。触发时确定落点，抛射穿过自身机体并支持自选尾迹。环形可设置圈内布置的数量，爆炸可配置击退。手册修订 282。 / Local 0.1.470 follow-up. Optional arc or particle-first deployment fixes its sites on activation. The arc passes through the deploying build with a customizable trail. Ring interior count and blast knockback are adjustable. Manual revision 282.
     - 0.1.470 本地后续。「垂直击飞」独立于爆炸击退，爆炸伤害为 0 时也可向上弹起目标。手册修订 283。 / Local 0.1.470 follow-up. Vertical launch works independently of Blast knockback and can launch targets upward at zero blast damage. Manual revision 283.
     - 0.1.470 本地后续。「垂直击飞」的上限提高到 32 格，已有设置保留。手册修订 300。 / Local 0.1.470 follow-up. Vertical launch now supports up to 32 blocks. Existing values are preserved. Manual revision 300.
     - 0.1.470 本地后续。触雷音效可单独设置，爆炸粒子可自选扩散样式，附加效果可在零爆炸伤害时对符合条件的目标生效。手册修订 284。 / Local 0.1.470 follow-up. Separately configurable trigger sound, custom blast particle patterns, and attached effects for eligible targets, including at zero blast damage. Manual revision 284.
     - 0.1.470 本地后续。「目标脚下」可在触发时以符合条件的目标为中心，在下方已加载的地面布雷。旧配置和生存生命核心使用标记点。手册修订 285。 / Local 0.1.470 follow-up. At target's feet deploys mines on loaded ground around an eligible target's position at trigger time. Existing configurations and Survival Heart Cores use Marked point. Manual revision 285.
     - 0.1.470 本地后续。感应地雷预览用红圈显示准星附近最多三枚地雷的爆炸半径。手册修订 286。 / Local 0.1.470 follow-up. Sensor Mine previews show red blast radius rings for up to three mines near the crosshair. Manual revision 286.
     - 0.1.470 本地后续。红圈对应的落点也会显示地雷的物品外观。新建地雷的默认压力板约宽 0.3 格，已有地雷沿用设定的大小。手册修订 287。 / Local 0.1.470 follow-up. Blast ring previews also show the configured mine item. The default pressure plate on new mines is about 0.3 blocks across. Existing mines keep their saved size. Manual revision 287.
     - 0.1.470 本地后续。新地雷默认弧线抛射，侦测半径为 0.75 格。弧线抛射和特效后生成的「释放音效」每批播放一次，新地雷默认为发射器空射声。手册修订 291。 / Local 0.1.470 follow-up. New mines default to Arc toss and a 0.75-block detection radius. Release sound plays once per batch for Arc toss and Effect then deploy. New mines use a dispenser's empty click. Manual revision 291.

153. 0.1.470 本地后续。召唤武装新增迫击炮、球形爆破、感应地雷和悬浮追踪弹四种攻击模板。武装到期时取消自己的待发爆破和追踪弹，已部署地雷沿用独立计时与每核心 64 枚的共享上限。手册修订 288。 / Local 0.1.470 follow-up. Summoned Weapon gains Mortar, Sphere Blast, Sensor Mine and Hovering Homing Salvo templates. A weapon's expiry cancels its pending sphere blast and homing shots. Mines keep their timers and share the core's 64-mine limit. Manual revision 288.

154. 0.1.470 本地后续。召唤追踪弹与其他投射物共享 `maximumProjectilesPerCreature`（默认每核心 2048 枚）和 `maximumProjectilesPerWorld`（默认每维度 8192 枚）。齐射会等到两项额度都足以容纳整轮。手册修订 289。 / Local 0.1.470 follow-up. Summoned homing projectiles share `maximumProjectilesPerCreature` (2048 per core by default) and `maximumProjectilesPerWorld` (8192 per dimension by default) with other projectiles. A salvo waits for enough room under both limits. Manual revision 289.

155. 0.1.470 本地后续。核心设置的「死亡瞬间」可沿世界 Y 轴从相连机体中心偏移粒子与音效，范围 −64 至 64 格，默认 0。预览应用偏移，「恢复默认」将其归零。手册修订 297。 / Local 0.1.470 follow-up. Core settings can move the Death instant particles and sound vertically from the center of the connected body by −64 to 64 blocks. Defaults to 0. Preview uses the offset, and Restore resets it. Manual revision 297.

156. 0.1.470 本地后续。地震波新增「反向推进」，圆环从外缘向中心收拢，直线从远端向释放点推进。区域模式同时生效。地震波击飞高度上限提高到 32 格。新建使用通用「目标类型」的内置攻击模块默认选择「全部」，抓取与范围冻结默认选择「玩家和生物」。已有设置保留。手册修订 300。 / Local 0.1.470 follow-up. Earthquake wave adds Reverse wave for rings that close inward and lines that travel back from their far ends. Area takes effect all at once. Launch height now supports up to 32 blocks. Newly added built-in attack modules with the shared Target type setting default to All. Grab and Movement Freeze default to Players and mobs. Existing settings are preserved. Manual revision 300.

待发布，修正第 111 项的 Let it Walk! 兼容。脱落肢体清理保留关节仍连接的 Walker 腿段，并重新检查等待清理的腿段。 / Unreleased fix to entry 111. Detached Limb Cleanup checks Walker joints before removing queued segments and keeps segments that are still attached.

157. 0.1.470 本地后续。新增「光源」模块，从标记面发出随结构移动的彩色光，亮度和半径独立设置。支持常亮、闪烁和最多 12 种颜色的渐变，可调整每种颜色的停留、过渡时长，选择循环或保持末色。手册修订 303。 / Local 0.1.470 follow-up. Light Source casts colored light from a marked face as the structure moves, with separate brightness and radius controls. Choose Steady, Flashing, or Color gradient. A gradient supports up to 12 colors, each with hold and transition times, and can loop or keep its final color. Manual revision 303.

158. 0.1.470 本地后续。Java 附属可按核心类型注册核心设置页。普通生命核心的附属页从第 8 页开始，开关、整数和小数按页面及字段 ID 单独保存。 / Local 0.1.470 follow-up. Java addons can register Core Settings pages by core type. Addon pages start at page 8 for a Heart Core. Toggles, integers and decimals are saved by page and field ID.

159. 0.1.470 本地后续。Java 附属模块可读取所属核心的设置，附属可订阅核心死亡事件，并读取或输出内部频道信号。模块持续输出和定时脉冲按来源独立退出。 / Local 0.1.470 follow-up. Java addons can read the module's core settings, receive core death events, and read or drive internal channels. Module holds and timed pulses expire by source.

160. 0.1.470 本地后续。附属设置可添加本地化说明和以独立 ID 保存的下拉选项。附属可读取已加载核心的状态、阵营和目标传感器已记录的目标，并查询已知目标是否符合通用规则。 / Local 0.1.470 follow-up. Addon settings gain localized descriptions and stable-ID choices. Addons can query loaded core status, factions, cached sensor targets, and shared eligibility for known targets.

161. 0.1.470 本地后续。Java 附属可使用核心规则按距离、类别及视线主动索敌，同 tick 相同查询共享结果。服务端新增激活、解除生命化和篡夺成功事件。 / Local 0.1.470 follow-up. Java addons can search by range, target category and line of sight under the core's targeting rules. Identical requests within a tick share a result. Server events report core activation, release and override success.

162. 0.1.470 独立演示附属。一个普通生命核心设置页与信号模块串联目标查询、内部频道脉冲与持续输出，聊天显示附近的核心生命周期事件。 / A separate 0.1.470 demo addon links a Heart Core settings page and signal module to target search, internal pulses and held output. Nearby core lifecycle events are shown in chat.

163. 0.1.470 本地后续。可编程脉冲序列的复位改为只填写频道号码，按频道模式取信号。旧绑定在重新确认频道前沿用原信号来源。手册修订 304。 / Local 0.1.470 follow-up. Programmable Pulse Sequence resets use a channel number and follow its mode. Existing bindings keep their original input until the channel number is confirmed again. Manual revision 304.

164. 0.1.470 本地后续。安装已验证的 Iris 时，光影包开关均支持光源照明。客户端根据画面深度为可见表面叠加彩光。手册修订 304。 / Local 0.1.470 follow-up. Light Source works with shader packs enabled or disabled on the verified Iris version. The client uses scene depth to illuminate visible surfaces. Manual revision 304.

165. 0.1.470 本地后续。三种核心的方块交互均可使用 9 列 3 行库存，上方只读槽显示实际使用的物品。库存按从左到右、从上到下取用。普通生命核心可继续使用旧样品，放入实际库存物品后永久切换为库存。每成功放置一次消耗一个物品，染料由目标决定是否消耗。模块设置与已保存样品可复制，实际库存随世界存档保存。手册修订 306。 / Local 0.1.470 follow-up. Block Interaction on all three cores has a 9 × 3 stock grid and a read-only preview of the item in use. Stock is used left to right, top to bottom. A Heart Core can keep using a legacy sample until real stock is loaded. Loading stock makes the switch permanent. Each successful placement spends one item, and dye use follows the target's rules. Copies keep module settings and any saved sample. Actual stock stays in the world save. Manual revision 306.

166. 0.1.470 本地后续。方块交互的世界模式可悬空放置到预览白框位置。结构模式仍需刚体上的支撑方块。服务端 `[modules]` 下的 `allowBlockInteractionPlacement` 默认开启。关闭后，两种模式及三种核心的放置功能暂停，染色、空手交互和手动取回库存方块仍可用。手册修订 307。 / Local 0.1.470 follow-up. World-mode Block Interaction supports midair placement in Preview’s white cell. Structure mode still needs a support block in the marked rigid body. The server option `allowBlockInteractionPlacement` under `[modules]` defaults to `true`. Turning it off disables placement in both modes on all three core types. Dye, empty-hand interactions and withdrawal of stored blocks stay available. Manual revision 307.

167. 0.1.470 本地后续。远程攻击的射程或投放距离上限扩至 256 格，模块预览按有效标记或相关机体部件的位置判断 256 格观看范围。 / Local 0.1.470 follow-up. Ranged attacks support up to 256 blocks of reach or deployment distance. Module previews measure their 256-block viewing range from a valid marker or relevant body part.

168. 0.1.470 本地后续。篡夺工具会显示无法篡夺的原因。核心设置可以多选保护模块，任一所选模块触发时会阻止或中断篡夺蓄力。 / Local 0.1.470 follow-up. The Override Tool shows why a core cannot be overridden. Select protected modules in Core Settings. While any selected module is triggered, Override charging is blocked or interrupted.

169. 0.1.470 本地后续。管理员从核心阵营页创建的阵营由服务器管理。当前生命体加入新阵营，管理员仍可另行加入。 / Local 0.1.470 follow-up. Factions created by administrators from a core's faction page are managed by the server. The edited creature joins the new faction. Administrators can join separately.

170. 0.1.470 本地后续。光源最大照明半径为 48 格，与玩家接收光源的距离一致。原设置和默认半径 8 格兼容，旧客户端仍可显示到 16 格。 / Local 0.1.470 follow-up. Light Source supports a radius of up to 48 blocks, matching the player's tracking distance. Existing settings and the 8-block default are retained. Older clients render up to 16 blocks.

171. 0.1.470 本地后续。Move Set 增加可独立标记和预览的地形障碍框，设置距离、宽度和高度。优先招式可选择打断当前招式，旧招式默认沿用原逻辑。手册修订 308。 / Local 0.1.470 follow-up. Move Sets gain individually marked and previewable terrain obstacle boxes with configurable distance, width and height. Priority moves can opt in to interruption. Existing moves retain their defaults. Manual revision 308.

172. 0.1.470 本地后续。脚底保护可在移动预测中识别即将接触的支撑面。核心设置允许为异形脚标记随部件移动的保护区。手册修订 308。 / Local 0.1.470 follow-up. Floor protection recognizes upcoming landings during a movement sweep. Core Settings supports marking additional part-relative protection zones for unusual feet. Manual revision 308.

173. 0.1.470 本地后续。脚底保护区支持单点标记、重命名和独立设置 X、Y、Z 尺寸。双角创建的旧保护区沿用原位置和尺寸。手册修订 309。 / Local 0.1.470 follow-up. Foot protection areas support a single anchor, custom names and independent X, Y and Z dimensions. Existing two-corner areas retain their positions and dimensions. Manual revision 309.

174. 0.1.470 本地后续。脚底保护区上限提高到 32，新增按标记所属子结构实际碰撞保护的模式，旧自定义范围仍可使用。碰撞破坏按实际姿态与缩放计算。手册修订 310。 / Local 0.1.470 follow-up. Each core supports up to 32 foot protection areas, with an optional mode that follows the marked substructure's collision shapes. Existing custom areas remain available. Terrain breaking uses the part's actual pose and scale. Manual revision 310.

175. 0.1.470 本地后续。核心可在指定频道通电期间暂停碰撞破坏。断电后按原设置重新计时。模块独立的破坏配置继续生效。手册修订 310。 / Local 0.1.470 follow-up. A powered channel can pause core collision terrain breaking. Break delays start again after it clears. Modules continue to use their own terrain-breaking settings. Manual revision 310.

176. 0.1.470 本地后续。脚底保护区的「完全保护」可跳过标记点子结构造成的核心碰撞破坏，包括植物。关闭自动脚底保护时仍然生效，关闭「标记点子结构」会同时关闭「完全保护」。手册修订 311。 / Local 0.1.470 follow-up. Complete Protection skips core collision terrain breaking caused by the marked substructure, including plant destruction. It works with automatic floor protection off. Turning off Marked Substructure also clears Complete Protection. Manual revision 311.

177. 0.1.470 本地后续。Move Set 新增默认关闭的伤害侦测，按实际损失的生命值在可调时间窗口内累计，默认 80 HP／4 秒。优先招式可在满足条件时打断当前招式。同一个抽选器共用伤害记录，伤害招式开始时清空，并在招式运行与冷却期间暂停累计。手册修订 312。 / Local 0.1.470 follow-up. Move Set gains opt-in damage detection based on actual HP lost in a configurable window, with defaults of 80 HP and 4 seconds. Eligible Priority moves can interrupt the current move. Each Move Set shares one damage history, clears it when a damage-triggered move starts, and pauses tracking while that move runs or cools down. Manual revision 312.

178. 0.1.470 本地后续。Move Set 的「忽略条件参与抽选」开启时跳过所有选招条件，灰化相关设置、障碍标记操作和条件打断。原配置保留，伤害累计和障碍运行状态清空，优先／权重、冷却、时序及动作有效性照常生效。手册修订 313。 / Local 0.1.470 follow-up. The explicit Ignore conditions switch bypasses all Move Set conditions and dims the condition controls, obstacle marking actions and conditional interruption. Saved settings are kept, accumulated damage and obstacle state clear, and priority, weight, cooldown, timing and action validity still apply. Manual revision 313.

179. 0.1.470 本地后续。Move Set 新增双列分页条件面板，以及频道状态／上升沿、上一招结果、标记子结构伤害、自身运动／着地、生命阶段限次。原配置保留，反应条件可以和目标条件搭配。手册修订 314。 / Local 0.1.470 follow-up. Move Set gains a paged two-column Conditions screen and rules for wireless signal levels and rising edges, previous move outcomes, marked-part damage, motion and ground contact, and uses per health phase. Existing rules keep their behavior, and reaction moves can require a target. Manual revision 314.

第 171 项的界面调整。Move Set 将「允许打断当前招式」移到「时序」，与「连续重复同一招」相邻。手册修订 315。 / UI adjustment to entry 171. Move Set places Interrupt current move beside Consecutive repeats in Timing. Manual revision 315.

180. 0.1.500。Java 附属可注册 Move Set 条件，按招式独立启用，服务端判定并支持优先打断。保存使用稳定的附属 ID。 / Java addons can register Move Set conditions with per-move toggles and server-side evaluation for selection and Priority interruption. Enabled conditions are saved by stable addon ID.

第 173 项的界面调整。脚底保护区自动保存设置，编辑页预览后打开核心可回到同一保护区的编辑页。手册修订 317。 / UI adjustment to entry 173. Foot protection areas save automatically. Previewing from the editor returns to that area's editor when the core is reopened. Manual revision 317.

181. 0.1.502。高度控制模块，默认离地 10 格，支持跟随目标、水下潜深、介质限制、提前侦测和自然浮动。 / 0.1.502. Altitude Control defaults to 10 blocks of ground clearance and supports target following, dive depth, medium restrictions, look ahead and natural bobbing.

182. 0.1.502。信号接触传感器增加射线测距、液面检测、距离强度输出及命中预览。手册修订 318。 / 0.1.502. Signal Contact Sensor adds ray distance, liquid surface detection, distance strength and a hit preview. Manual revision 318.

183. 0.1.502。内置模块开关容量扩展到 256 种，保留原有顺序和低 64 位查询接口。每核心的安装数量限制独立配置。 / 0.1.502. Built-in availability tracking supports 256 types, retaining existing order and the first 64-bit query. Per-core installation limits remain separate.
184. 0.1.502。招式表可单独忽略目标与生命阶段，保留地形、移动、无线频道、上一招结果、伤害与附属条件。 / 0.1.502. Move sets can skip target and HP phase checks while retaining terrain, motion, channel, previous result, damage and addon conditions.
185. 0.1.502。自动朝向支持独立开关水平和垂直追踪，可保持航向只调整俯仰。 / 0.1.502. Auto facing supports independent horizontal and vertical tracking, including pitch-only tracking.
186. 0.1.502。目标对准可单独关闭左右修正，保留前后对准强度。 / 0.1.502. Target alignment can disable horizontal corrections independently of forward and backward signals.
187. 0.1.502。陀螺仪可分别控制俯仰稳定和侧倾稳定，并预览单轴倾角范围。 / 0.1.502. Gyroscope offers independent pitch and roll stabilization and a single-axis tilt preview.
188. 0.1.502。悬停锚点独立锁定偏航、俯仰和侧倾，转向与扶正可使用未锁定的轴。 / 0.1.502. Hover anchor can lock yaw, pitch and roll independently while steering and stabilization use free axes.

189. 0.1.512。自然生成支持露天、地表、洞穴和水下环境。水下深度按蓝图顶端计算，完整蓝图须沉入水面以下并避开水底。手册修订 321。 / 0.1.512. Natural spawning supports Open sky, Surface, Cave and Underwater. Underwater depth is measured to the top of the blueprint, and the whole volume must fit below the surface with clearance above the bottom. Manual revision 321.
190. 0.1.512。跨阶辅助支持自动判定或最多 32 个自选子结构，可独立导入脚底保护区。手册修订 322。 / 0.1.512. Step Assist supports automatic detection or up to 32 selected substructures and independent import from foot protection. Manual revision 322.
191. 0.1.512。招式条件显示数值上限，地形障碍检测最远 64 格，远处标记后可返回原条件页。 / 0.1.512. Move Set conditions show input limits, support terrain checks up to 64 blocks and restore the conditions page after distant marking.

192. 0.1.512。自然生成管理页显示等待加载的清理任务，可查看一个待清理对象最后记录的维度与位置。 / 0.1.512. Natural spawn managers can see when cleanup is waiting for a load and check the last known dimension and position of one pending object.

193. 0.1.518。跨阶辅助增加物理抬升，向接触台阶的部件施加向上的力。整体抬升仍为默认方式。手册修订 323。额外抬升高度可独立调节，手册修订 326。直线移动可沿锚点未锁定的位置轴移动，并可配合独立跨阶辅助，手册修订 327。 / 0.1.518. Step Assist can apply an upward impulse to parts that meet a step. Whole-body lift remains the default. Manual revision 323. Extra lift height is adjustable independently of the step limit in manual revision 326. Linear movement supports unlocked anchor axes and independent Step Assist in manual revision 327.

194. 0.1.518。悬停锚点的弹性固定支持每轴 0–90° 的旋转偏移和回正，默认 0° 保留原旋转锁。手册修订 324。 / 0.1.518. Hover Anchor supports elastic return with 0–90° of travel per locked rotation axis. The default 0° retains rigid rotation locks. Manual revision 324.

195. 0.1.518。招式目标要求新增「无需目标」和「仅无目标时」，默认显示当前判定，优先招式可按目标有无打断。手册修订 325。 / 0.1.518. Per-move target requirements now include Ignore target and No target only. Default displays the effective requirement. Priority moves can interrupt on target presence or absence. Manual revision 325.

196. 0.1.518。直线移动关闭重力后，陀螺仪仍能在行进中扶正机身。 / 0.1.518. Gyroscope can level the body during Travel with gravity off.

197. 0.1.518。水平行进可同时由高度控制调节升降，支持强制移动。 / 0.1.518. Altitude control can adjust height during horizontal Travel, including forced movement.

198. 0.1.518。陀螺仪扶正期间，自动朝向可继续水平追踪。仅纠正侧倾时也能垂直追踪。手册修订 328。 / 0.1.518. Auto facing can track horizontally during gyroscope recovery and vertically during roll-only correction. Manual revision 328.

199. 0.1.518。标记音效跟随部件移动和旋转，延迟音层按起播时的位置播放，兼容旧蓝图。 / 0.1.518. Marked sounds follow moving and rotating parts. Delayed layers use the current position, including on existing blueprints.

## 未发布 · Light Source & Sensor Mine

200. 未发布。光源可独立预览灯光和颜色，仅操作玩家可见。 / Unreleased. Light Source previews show the configured lighting and color only to the player who clicked Preview.

201. 未发布。感应地雷可在存在时间结束时自动爆炸，默认关闭。手册修订 329。 / Unreleased. Sensor Mine can optionally detonate on expiry, off by default. Manual revision 329.

## 未发布 · Detached Part Handling

202. 核心的脱落部件处理新增释放模式。 / Ordinary Heart Cores can release detached parts as ordinary Sable structures.
203. 断肢破坏可单独释放本次分离的部件。 / Part Break can release just the parts detached by that cut.

## 未发布 · Mob Model

204. 生物模型与坐姿、头部追踪、驾驶员独立受击与死亡联动。 / Mob Model, seated poses, head tracking, independent pilot health and death effects.

## 未发布 · Survival Heart Core

205. 生存生命核心爆炸保护可由服主统一设置，保留玩家选择。 / Server policy for Survival Heart Core explosion protection preserves player settings.

## 未发布 · Advanced Boss Health Bar

206. 可编辑的首领血条、内置外观、实时受击预览与显示动画。 / Boss bar editor, built-in styles, live hit preview and animations.
207. 作者可用资源包提供独立图层，支持缺失回退与重载恢复。 / Resource-pack layers with fallback and reload recovery.
208. 按生命值阈值切换独立外观。 / Independent styles at HP thresholds.
209. 跨核心的本地外观预设及 JSON 导入、导出。 / Reusable local boss presets with JSON import and export.

## 未发布 · Mob Model & Hitboxes

210. 生物变种、村民服饰与职业。 / Mob variants, regional outfits and professions.
211. 玩家模型及按名字或资源包选择皮肤。 / Player models with name-based or resource pack skins.
212. 驾驶员独立头顶血条。 / Individual overhead pilot health bars.
213. 实体受击框和驾驶员受击框的受击音效。 / Hit sounds for entity and pilot hitboxes.

## 未发布 · Chat Sensor & Ownership

214. 聊天感应模块与多规则无线输出。 / Chat Sensor and rule-based wireless outputs.
215. 多人监听授权、单机呼号、小队和全体呼叫。 / Listener lists, individual calls, squads and broadcasts.
216. 主人变更模块，支持五种玩家来源和清除主人。 / Change Ownership with five player sources and explicit clearing.
217. 改主时保留、清除或一次性继承阵营。 / Keep, clear or adopt a faction when ownership changes.
218. Java Ownership API、主人变更事件和聊天匹配事件。 / Java Ownership API, ownership lifecycle and chat match events.
219. 视觉特效新增粒子贴图，支持部件附着、资源包和逐帧动画。 / Visual Effects gains attached Particle Sprites with resource pack textures and frame animation.
220. 自然生成可按昼夜限制，管理员可跨世界导入和导出规则列表。 / Wild encounters gain day and night filters and operator commands for transferring rule lists between worlds.
221. 直线移动支持瞬移打断并恢复沿线移动。 / Teleport can interrupt and resume Travel.
222. 末影闪避支持多选来弹相对方向、检查整机落点、闪避后恢复行进和成功信号。 / Ender Dodge adds selectable directions relative to incoming shots, whole-body landing checks, Travel resumption and a success pulse. Unreleased.
223. 消息显示支持上下排序，聊天感应新增「非主人玩家」。 / Message Display adds up and down controls. Chat Sensor adds Non-owners. Unreleased, manual revision 339.
224. 直线移动优先执行新触发的沿线移动，同时触发按列表顺序选择。 / Linear Movement prioritizes newly triggered Travel routes, with list order breaking ties. Unreleased, manual revision 340.
225. 指挥棒支持沿线移动中改道，保留剩余行程、蓄力和冷却。 / Command Wand redirects Travel without extending its range or restarting charge or cooldown. Unreleased, manual revision 341.
226. 新增相对跟随，可按目标朝向保持位置和调整朝向。 / Relative Follow adds position and orientation control relative to a target. Unreleased, manual revision 342.
227. 新增目标生命感应器，支持生命值范围和限时扣血检测。 / Target Health Sensor checks HP ranges and recent HP loss. Unreleased, manual revision 342.
228. 粒子贴图库支持搜索、预览和选择原版与资源包贴图，保留手填 ID。 / Particle Sprite adds a searchable texture library with previews for Minecraft and resource packs. Manual ID entry remains available. Unreleased, manual revision 344.
229. 粒子特效双栏选择器支持单粒子动态预览，无法播放时显示贴图或名称。 / Particle Effect previews one particle between the lists, with a texture or name fallback. Unreleased, manual revision 345.
230. 目标生命感应器升级为目标状态感应器，每个模块最多 32 条条件。 / Target State Sensor replaces Target Health Sensor with up to 32 conditions and migrates settings and server switches. Unreleased, manual revision 346.
231. 月牙光片两端收尖，细长火花沿运动方向拖尾。 / Pointed Crescent Shard and directional Streak Spark. Unreleased.
232. 每个聊天感应器的消息规则上限从 32 条提高到 64 条。 / Each Chat Sensor now supports 64 message rules, up from 32. Unreleased.
233. 首领血条新增五种几何样式和像素、平滑边缘。 / Boss bars gain Capsule, Box, Bevel, Diamond and Arc with Pixel or Smooth edges. Unreleased, manual revision 347.
234. 相对跟随新增可选的沿墙跟随。 / Relative Follow adds optional wall sliding. Unreleased, manual revision 348.
235. 速度感应器支持标记子结构、分轴测速、角速度和动态信号。 / Velocity Sensor reads marked parts, axis speeds and angular speed with dynamic output. Unreleased, manual revision 349.
236. 受击无敌时间和范围。 / Hit invulnerability with per-attacker and global timers. Unreleased, manual revision 350.
237. 受击保护从下一 tick 开始，修复 TaCZ 霰弹与 CBC 炮击结算。 / Hit protection starts on the next tick. Fixed TaCZ pellet and CBC shell damage. Unreleased, manual revision 351.
238. 目标状态感应器新增手持物品和空手条件。 / Target State Sensor adds Held item and Empty hand conditions. Unreleased, manual revision 352.
239. 新生魔艺伤害兼容涵盖直接攻击、元素连招、凋零、雷击、尖牙和烟花。 / Ars Nouveau damage support covers direct hits, elemental combos, Wither, Lightning, Fangs and Firework. Unreleased.
240. 首领血条支持跨资源包浏览贴图、预览整套样式和恢复原版。 / Boss bars support browsing textures across resource packs, previewing complete styles and restoring vanilla. Unreleased.
241. 首领血条名称可跟随生命体名称格式或按阶段自定义颜色。 / Boss bar names can inherit creature formatting or use a custom color per phase. Unreleased, manual revision 353.
242. 受击无敌独立面板与分类计时。 / Hit invulnerability panel and independent damage timers. Unreleased, manual revision 354.
243. 末影闪避支持枪弹、近战、爆炸和正面标记。 / Ender Dodge supports bullets, melee, explosions and a marked front. Unreleased, manual revision 354.
244. 新核心默认近战保护 2 tick。 / New cores default to 2 ticks of melee protection. Unreleased, manual revision 355.
245. 声音感应器与三种声源位置联动。 / Sound Sensor with position links for Auto facing, Target alignment and Linear movement. Unreleased, manual revision 356.
246. 喷火与粒子特效碰撞扩散。 / Visual surface spread for Flame and Particle Effect. Unreleased, manual revision 357.
247. 喷火可选扩散伤害、倍率和距离衰减。 / Optional Flame spread damage, multiplier and falloff. Unreleased, manual revision 358.
248. 粒子图案选择面板、七种新图案、轨迹参数和批量同步。 / Particle pattern picker, seven new shapes, motion controls and batched sync. Unreleased, manual revision 359.
249. 招式组扩容与模块文件夹排序。 / Move Set capacity and module folder ordering. Unreleased, manual revision 360.
250. 只读模块关系图。 / Read-only Module Graph. Unreleased, manual revision 361.
251. 多选项属性选择面板。 / Picker for settings with four or more options. Unreleased, manual revision 362.

0.1.558 → 0.1.569（本地测试版）覆盖第 241–251 项，558 + 11 = 569。 / Local test build 0.1.569 adds entries 241–251 to 0.1.558.

252. 招式组内独立招式文件夹与显示排序。 / Per-Move Set folders and display ordering. Unreleased, manual revision 363.

253. 声音感应器事件分类多选与音效 ID 过滤。 / Sound Sensor event categories and sound ID filters. Unreleased, manual revision 365.

254. 声音来源筛选与双栏监听面板。 / Sound source filtering and two-pane Sound Sensor editor. Unreleased, manual revision 366.

0.1.558 → 0.1.572（本地测试版）覆盖第 241–254 项，558 + 14 = 572。 / Local test build 0.1.572 adds entries 241–254 to 0.1.558.

255. 招式文件夹右侧面板与批量归档。 / Move Set folder side panel and batch assignment. Unreleased.

256. 模块关系图只看关联与全图视角恢复。 / Module Graph related-only view and full layout restoration. Unreleased.

257. 声音分类面板自动保存。 / Sound category autosave. Unreleased, manual revision 368.

258. 附着贴图统一选择与独立宽高。 / Unified attached sprite library and independent dimensions. Unreleased.

259. 视觉特效悬停预览，扭曲效果以方块墙为背景。 / Visual Effects hover preview with a block wall for distortion effects. Unreleased.

260. 随标记部件移动的热浪，可单独调整宽、高、深。 / Heat Haze attached to a marked part with independent width, height and depth. Unreleased.
261. 相对跟随、自动朝向和信号转向支持分轴控制。 / Independent rotation axes for Relative Follow, Auto facing and Signal turning. Unreleased.
262. 蓝图工具和野外蓝图生成工具按 Pocket Sized 保存的部件尺寸计算放置位置。 / Schematic Tool and Wild Encounter placement respects per-part Pocket Sized scales. Unreleased.
263. 声源记忆到期后继续调查，途中可按新声音改道。 / Continue investigating after sound memory expires and redirect on new sounds. Unreleased.
264. 红石核心新增五种模块，生存生命核心与红石核心可分别设置消息权限及冷却。 / Five additional Redstone Core modules and separate message limits for Survival Heart and Redstone Cores. Unreleased.
265. 红石核心支持按目标选招，兼容旧动作表。 / Redstone Core Move Set target checks with legacy selection behavior preserved. Unreleased.
266. 标记处红石可在相连子结构上独立标记、预览和重置输入点。 / Independent Anchor Power input with preview and reset across connected parts. Unreleased.
267. 八种视觉特效，含双端电弧与光束。 / Eight visual patterns including two-point arcs and beams. Preview only.
268. 整体与标记子结构的纯色模型残影。 / Solid-color afterimages of the whole creature or the marked part. Preview only.
269. 半球能量屏障与残影防抖。 / Domed energy barrier and afterimage motion threshold. Preview only.
270. 声音感应器可单独过滤创造模式玩家。 / Per-sensor filtering for creative players. Preview only.
271. 声音感应器支持跨分类监听和独立的黑白名单。 / Combined Sound Sensor filters with separate allow and block lists. Preview only.
272. 速度感应器可切换为定时净位移检测。 / Optional displacement detection in Velocity Sensor. 0.1.582.
273. 速度和位移独立开关与双频道输出。 / Independent speed and displacement switches and output channels. 0.1.582.
274. 瞬移闪避支持自定义粒子和音效。 / Custom particles and sounds for Teleport Dodge. 0.1.582. 默认效果直接列入编辑器。 / Editors prefilled with default effects. Unreleased.
275. 瞬移闪避方向多选与目标相对落点。 / Teleport Dodge direction picker and target-relative landing. 0.1.582.
276. 光源始终显示。 / Always display for lights. 0.1.582.
277. 自然生成管理工具新增「客户端全部存档」自动套用和可分页的手动预设，支持合并、替换与独立追踪。 / Wild Encounter Tool adds Client Whole Saves and paginated saved presets with merge, replace and per-save tracking. Unreleased.
278. 两个死亡阶段的样式窗口支持选择粒子和混合预览。 / Both death stages support particle selection and mixed particle previews in the pattern picker. Unreleased.
279. 死亡烟花支持独立开关、形状、高度、升空动画、拖尾和闪烁。 / Optional death firework with shape, height, launch animation, trail and twinkle settings. Unreleased.
280. 远程弹体与斩击可设置随飞音效和掠过音效。 / Projectile and slash flight and flyby sounds. Unreleased.
281. 相对跟随支持独立开关转向碰撞检测。 / Optional rotation collision checks for Relative Follow. Unreleased.
282. 蜂窝护盾支持独立宽高、蜂窝边长和四种展开方式，并同步预览。 / Honeycomb Shield grid dimensions, cell size, four expansion modes and matching preview. Unreleased.
283. 球面蜂窝护盾支持半径、弧度、蜂窝大小和展开、常驻与收起动画预览。 / Spherical honeycomb shields with adjustable radius, arc, cell size and a preview of opening, holding and closing. Unreleased.
284. 目标传感器独立索敌优先级，默认继承核心。 / Target Sensor priority by distance, HP or HP percentage, inheriting core priorities by default. Unreleased.
285. 目标传感器支持按最大生命值最高或最低索敌。 / Target Sensor can prioritize the highest or lowest Max HP. Unreleased.
286. 核心按目标类型和血量或距离分级索敌，自主索敌模块可独立设置。 / Core target type and sorting preferences with per-module overrides. Unreleased.
287. 目标传感器支持按时间循环或按通电频道指定索敌优先级。 / Target Sensor supports timed rotation and Signal Override. Unreleased.
288. 核心、目标传感器和索敌序列新增随机选项。 / Random targeting for cores, Target Sensors and priority sequences. Unreleased.
289. 目标传感器序列支持每项独立频道，返回自动保存。 / Per-step wireless channels and save on exit for Target Sensor sequences. Unreleased.
290. 核心、目标传感器及序列随机步骤可分别设置随机间隔。 / Configurable random intervals for cores, Target Sensors and individual Random steps. Unreleased.
291. 模块数量达到上限时，添加按钮显示上限提示。 / The + Add tooltip explains the module limit when reached. Unreleased.
292. 能量球支持蓄力、多人反弹、爆炸、独立信号输出和外观预览。 / Energy Orb supports charging, cooperative deflection, explosions, separate output channels and an appearance preview. Unreleased.
293. 能量球旋涡末端收尖，尾迹功能已移除。 / Energy Orb vortex arms taper to a point. Flight trails have been removed. Unreleased.
294. 能量球采用三维渲染，支持拖动预览和按距离调整精度。 / 3D Energy Orbs, rotatable preview and distance-based detail. Unreleased.
295. 发光球体加入可选放射光、透明外缘和近远两档球面精度。 / Radiant Sphere gains optional light rays, transparent edges and two detail levels. Unreleased.
296. 能量球晶体的像素核心和双层旋转方框采用统一像素尺寸和对称渐变。 / Consistent pixel scale and symmetric gradients on the Energy Orb’s Crystal core and counter-rotating frames. Unreleased.
297. 信号指定采用首个通电项，全部断电时恢复传感器设置。 / Signal Override selects the first powered row and falls back to the sensor’s own priority. Unreleased.
298. 随机索敌间隔支持上下限，目标传感器可单独指定类型偏好。 / Random retargeting supports interval ranges and Target Sensor has an independent type preference. Unreleased.
299. 能量球电弧、始终面向镜头的平面旋涡和蓄力位置调整，修正球心下移。 / Updated Energy Orb arcs, camera-facing 2D vortex and charge position controls. Fixed center drift during charging. Unreleased.
300. 发光球体使用三档精度的三维球面渐变。 / Radiant Sphere uses a smooth 3D gradient with three levels of detail. Unreleased.
301. 发光球体可选择 3D（默认）或 2D，预览同步显示。新建时默认为纯色，无外层。 / Radiant Sphere supports 3D (default) and 2D rendering in the preview and in flight. New orbs start with a solid color and no shell. Unreleased.
302. 能量球可调整光环、电弧和漩涡，网格仅保留旧配置显示。 / Adjustable Energy Orb rings, electric arcs and vortex arms. Wireframe remains available to legacy configurations only. Unreleased.
303. 能量球新增可调的放射光柱外层。 / Energy Orb gains an adjustable Radiant Burst shell. Unreleased.
304. 召唤武装可引用能量球。武装消失或生命体死亡会中断蓄力。已发射的球可在武装消失后反弹回召唤武装的标记点。生命体死亡后，飞行中和返程中的球沿当前方向直飞。 / Summoned Weapon can fire Energy Orbs. Weapon expiry or owner death cancels charging. Launched orbs can return to the Summoned Weapon marker even after the weapon expires. If the owner dies, outbound and returning orbs continue straight. Unreleased.
305. 能量球属性分为外观、发射、蓄力、反弹、爆炸和音效六类，分别记住页码。已开启的蓄力、反弹和爆炸带绿色勾选。可在预览窗口直接调整外观并即时查看效果。 / Energy Orb settings now have six tabs with independent pages. Green check marks show when Charge, Deflect or Blast is enabled. Edit the orb’s appearance directly in the preview to see changes immediately. Unreleased.
306. 67 个内置模块统一整理属性顺序。新增 28 个分类面板，与能量球共用分页和勾选样式。切换分类可回到上次查看的页码。 / Reorganized properties across all 67 built-in modules. Another 28 modules now use tabs like Energy Orb. Each tab remembers its page, and green check marks indicate enabled options. Unreleased.
307. 指挥棒支持绑定最多 16 台机器。手持时按 Tab 管理核心，可逐台勾选、按 G1–G8 分组选择或全体指挥。目标感应器和武器可分别跟随左键指定的目标。旧指挥棒保留原绑定和开关设置。 / Bind up to 16 machines to a Command Wand. Hold it and press Tab to select individual cores, choose a group (G1–G8) or use All Command. Target Sensor and weapon targeting can independently follow your left-click target. Existing wands retain their bindings and settings. Unreleased.
309. 指挥棒按物品保存 G1–G8 的自定义名称。按 Tab 打开分组名称，清空后点勾恢复默认。 / Each Command Wand stores its own G1–G8 names. Press Tab and open Group names. Clear a name and click the check mark to reset it. Unreleased.
310. 能量球可穿透生物并逐次衰减直击伤害。反弹沿用剩余次数，同一目标只受一次直击，只有最终撞击才会引爆。默认关闭。 / Energy Orbs can pierce living targets and retain a configurable percentage of direct damage after each pass. Reflection keeps the remaining passes. Each target takes one direct hit, and only the final impact can trigger an explosion. Piercing defaults to off. Unreleased.
325. 战斗事件规则列表首行对齐启用开关，后续规则与右侧属性逐行对齐，底部为翻页按钮留出间距。 / Combat Event rules line up with the enable toggle and the settings below it, with space reserved for the page controls. Unreleased.
326. 追踪弹可选允许玩家一击击落，击落时不爆炸。能量球可按间隔连发，多颗可同时蓄力和飞行。两项默认关闭。 / Players can optionally shoot down homing missiles in one hit without detonating them. Energy Orbs can fire at regular intervals while earlier orbs charge or fly. Both options default to off. Unreleased.
327. 能量球新增发射模式。「直线（标记方向）」无需目标，沿出手时的标记面朝向发射。旧蓝图默认保留目标瞄准。 / Energy Orbs can now fire straight along the marked face without a target. Existing blueprints retain target aiming. Manual revision 378. Unreleased.
328. 能量球可设置最大飞行时间（0.05～60 秒，默认 30 秒）。蓄力不计时，反弹后重新计算时间和距离。模块顶部分类按钮高度随界面密度调整。 / Energy Orbs have a configurable flight limit of 0.05–60 seconds, defaulting to 30 seconds. Charging takes no flight time. Deflection resets both time and distance. Module category buttons scale with UI density. Unreleased.
329. 修复大尺寸能量球的放射光造成球心出现扇形缺口的问题。 / Fixed gaps in the center of large Energy Orbs with radial rays enabled. Unreleased.
330. 未发布。能量球新增四种爆炸动画，可叠加落地粒子并在外观窗口预览。 / Unreleased. Energy Orb adds four blast animations with impact particles and playback in Appearance.
331. 未发布。能量球新增粒子爆发及同步预览。 / Unreleased. Energy Orb adds Particle Burst with matching preview playback.
332. 未发布。能量球爆炸样式选择页加入实时预览。 / Unreleased. Energy Orb now previews blast styles in the picker.
333. 未发布。修复解除生命化后属性分页重置。 / Unreleased. Fixed the dashboard losing its property page after release.
334. 未发布。调整 Move Set 按钮和 Alex 名称。 / Unreleased. Updated Move Set button colors and the Chinese Alex label.
335. 未发布。新建目标感应、目标对准和战斗模块的独立索敌范围及新音轨播放半径默认为 64 格。 / Unreleased. New independent target searches and sound layers default to 64 blocks.
336. 未发布。蓝图阵营待绑定按钮移至返回左侧，跳过与解除绑定的确认框不再暂停单人游戏。 / Unreleased. Pending blueprint factions appear beside Back. Skip and unbind confirmations no longer pause single-player worlds.
337. 未发布。三语手册修订至 379，新建喷火模块默认开启碰撞扩散，扩散伤害仍默认关闭。 / Unreleased. Manual revision 379 updates all three languages. New Flamethrowers enable Surface spread by default and leave Spread damage off.
338. 未发布。平面与球面能量屏障使用独立蜂窝格，动态明暗默认开启，旧屏障和预览同步更新。 / Unreleased. Flat and spherical Energy Barriers use independent cells with Animated Glow enabled by default, including in previews and existing saves.
324. 视觉特效的六种符号在释放和预览时不再上下浮动或缩放，释放时仍会淡入淡出。 / All six Visual Effects symbols stay steady in the world and preview without bobbing or pulsing. They still fade in and out in the world. Unreleased.
323. 新建视觉特效模块的图案颜色默认为浅蓝色（#66CCFF），已有模块和预设保留原色。 / New Visual Effects modules use light blue (#66CCFF) as the default pattern color. Existing modules and presets keep their colors. Unreleased.
322. 能量球反弹后不再区分阵营，直击和爆炸都能伤害发射者、友方和反弹玩家。反弹时与球体重叠的玩家仅在该球离身前受到保护。 / Reflected Energy Orbs can hit their launcher, allies and the player who reflected them, both directly and through blast damage. If the orb overlaps that player when reflected, they are protected until it clears them. Unreleased.
321. 移除斩击的掠过声。箭、枪、迫击炮和追踪弹的掠过声在飞行满 4 格后才能触发，按掠过瞬间的累计距离判定。释放声和持续飞行声不变。 / Removed flyby sounds from Slash. Arrow, Gun, Mortar and Homing now require 4 blocks of travel before a flyby sound can play. Distance is checked at the point of passage. Launch and flight sounds are unchanged. Unreleased.
320. 服务器配置按用途分区，三种核心的模块开关按游戏内添加列表排列，附属模块禁用名单放在各组末尾。保留已有配置键和自定义值。 / Server settings are grouped by purpose. Each core lists its module toggles in the same order as the in-game module picker, followed by its disabled add-ons. Existing keys and custom values are preserved. Unreleased.
319. 直线移动的「沿线移动」新增「跟随信号强度」，默认关闭。开启后，标记处红石和无线频道按「设定速度 × 信号强度 ÷ 15」实时调速，归零时取消行进。强制位移移至碰撞页首行。 / Linear Movement adds Scale speed with signal below Travel speed, off by default. Anchor Power and wireless channels scale speed in real time by signal strength divided by 15. Zero cancels travel. Force movement is now first on the Collision tab. Unreleased.
318. 新建能量球默认使用暖金色球心和浅金色外层，开启放射光，发光强度为 0.4。已有模块保留原设置。 / New Energy Orbs use a warm gold core and a pale gold outer effect, with Light Rays enabled and Glow intensity set to 0.4. Existing orbs keep their settings. Unreleased.
317. 点击能量球的「外观」直接进入实时预览编辑窗口。外观设置只在窗口内显示，返回后保留原分类和页码。 / Select Appearance to open the live Energy Orb editor directly. Appearance settings now appear only in the editor. Back returns you to your previous tab and page. Unreleased.
316. 能量球的分类顺序调整为发射、蓄力、反弹、爆炸、外观、音效。外观紧挨音效，首次打开时显示发射。 / Energy Orb now opens on Launch by default, followed by Charge, Deflect, Blast, Appearance and Sound. Unreleased.
315. 模块面板左下角用绿色表示运行，淡紫色表示待机，黄色提醒检查配置或运行限制，红色提示损毁或错误。标记失效时优先显示原因。 / The module dashboard uses green for active states, pale purple for standby, yellow for configuration issues or restrictions, and red for damage or errors. Invalid marks show the reason first. Unreleased.
314. 模块面板左下角显示招式名称和已执行时间、能量球蓄力、飞行和反弹状态，以及能量球、箭矢和枪械等待目标或距离下次发射的时间。 / The dashboard shows the current move and elapsed time, Energy Orb charge, flight and deflection, and whether Energy Orb, Arrow or Gun is waiting for a target or counting down to the next shot. Unreleased.
313. 模块管理面板在本次连接中按核心记住上次选择的模块、分类、列表和属性页，以及文件夹展开状态。重新打开时，属性页按原先的首个属性定位。 / During a session, the module dashboard remembers the selected module, category, list page, property pages and expanded folders for each core. Reopening locates the first property you were viewing, even after a layout change. Unreleased.
312. 箭矢和枪械可在伤害页开启实体穿透，设置穿透次数和每次保留的直击伤害。每个目标只直击一次，最终撞击才引爆。生存生命核心按理论直击总伤害计费，爆炸只计一次。旧设置默认关闭穿透。 / Arrow and Gun now offer entity piercing in the Damage tab. Set the number of passes and the damage retained after each pass. Each projectile hits each target directly once and can explode only on final impact. Survival Life Cores charge for potential direct damage plus one blast. Existing weapons keep piercing off. Unreleased.
311. 生存生命核心按能量球可造成的直击总伤害和直径计费，爆炸只计一次。旧球保留原价，直到调整直径或启用穿透。 / Survival Life Cores price Energy Orbs by potential direct damage and diameter, counting the blast once. Existing orbs keep their previous cost until resized or piercing is enabled. Unreleased.
308. 直线移动可选自行索敌或关联目标感应器。指挥棒的目的地与攻击目标分别计时，移动途中可以重新指定集火目标。 / Linear Movement can acquire its own target or use a linked Target Sensor. Command Wand destinations and targets have independent timers, so you can redirect fire while moving. Unreleased.

0.1.600 开发快照按指定版本号收录至第 297 项。 / The 0.1.600 development snapshot includes entries through 297.

0.1.607 本地测试包收录至第 304 项。 / The 0.1.607 local test build includes entries through 304.
0.1.608 本地测试包收录至第 306 项。 / The 0.1.608 local test build includes entries through 306.
0.1.609 本地测试包收录至第 308 项。 / The 0.1.609 local test build includes entries through 308.
0.1.610 本地测试包收录至第 324 项。 / The 0.1.610 local test build includes entries through 324.
0.1.611 本地测试包收录至第 329 项。 / The 0.1.611 local test build includes entries through 329.
0.1.612 本地测试包收录至第 331 项。 / The 0.1.612 local test build includes entries through 331.
0.1.613 本地测试包收录至第 336 项。 / The 0.1.613 local test build includes entries through 336.
0.1.614 本地测试包收录至第 338 项。 / The 0.1.614 local test build includes entries through 338.

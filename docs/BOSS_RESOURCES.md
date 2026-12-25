# Boss bar resources / 首领血条资源

## 中文

在「外观 → 材质」中，先选图层，再点「浏览贴图」。按命名空间或文件名搜索，预览后确认。替换贴图会保留这一层的颜色、尺寸和偏移。也可以直接输入资源 ID。

「整套样式」会替换基础外观和全部生命阶段，保留当前显示距离。「恢复原版」会清除自定义外观及阶段，保留原版颜色和显示距离。点击「应用」后才会写入核心。想留一份原来的设计，可以先保存为预设。

在资源包中使用以下路径。例子中的 demo 可以换成自己的命名空间。

- `assets/demo/textures/sablelife/bossbar/blue/fill.png` → 贴图 `demo:blue/fill`。单张 PNG 最大 512 × 128 像素、256 KiB。
- `assets/demo/sablelife/bossbars/blue.json` → 整套样式 `demo:blue`。在预设页选中保存好的预设，点导出，把剪贴板里的完整 JSON 原样保存为 UTF-8 文件，最多 16,000 字节。把设计中用到的贴图也放进资源包。

选择器会列出所有已启用资源包里的可用 ID。相同 ID 只显示一次，采用优先级最高的文件。想同时提供多个版本，请使用不同的命名空间或路径。按 F3 + T 重载。损坏的贴图和缺少必要贴图的样式无法选用。蓝图只携带外观参数和资源 ID，其他玩家也需要启用相应的资源包。

## English

In Appearance → Textures, select a layer and click Browse textures. Search by namespace or file name and preview the image before choosing it. Replacing an image keeps the layer’s tint, size and offsets. You can also enter a resource ID directly.

A complete style replaces the base design and all health phases while keeping the current display distance. Restoring vanilla clears custom styling and phases but keeps the vanilla color and display distance. Only Apply writes the draft to the core. Save a preset first if you want to keep the old design.

Use your own namespace in place of demo in these resource pack paths.

- `assets/demo/textures/sablelife/bossbar/blue/fill.png` → texture `demo:blue/fill`. Each PNG can be up to 512 × 128 pixels and 256 KiB.
- `assets/demo/sablelife/bossbars/blue.json` → complete style `demo:blue`. Export a saved preset and paste the entire clipboard contents into a UTF-8 JSON file of at most 16,000 bytes. Include the referenced textures in your pack.

The browser combines resources from all enabled packs. For duplicate IDs, only the highest-priority file appears. Give variants distinct namespaces or paths to list them separately. Press F3 + T to reload. Broken images and styles missing required textures cannot be applied from the browser. Blueprints store settings and resource IDs, so other players also need the matching packs.

# Copper & jade • Sable Life boss bars

[简体中文](README_zh_cn.md)

![Full health, a recent hit, and 30% health](copper-preview.png)

Each jade block represents 5% HP. Copper bands mark each quarter. After a hit, amber blocks briefly show the damage before revealing the empty stone slots. Keep the bar at 160 × 8 and the frame at 172 × 14 for square tiles.

1. Install [the resource pack](sablelife-copper.zip) in the Minecraft 1.21.1 resource packs folder and enable it. The editable sources are in [sablelife-copper](sablelife-copper).
2. Copy the contents of [copper.json](copper.json). Open **Core Settings → Boss health bar → Appearance → Presets**. Enter a new name, click **Import from clipboard**, then **Use full preset**.
3. Test a hit, lower the health by scrolling over the percentage, then click **Apply**. Enable the bar and activate the core. At 25% HP or lower the sample switches to the mechanical style and flashes. Healing above 25% restores the jade bar.
4. Share the pack separately from the blueprint. A missing or invalid layer causes a vanilla fallback for that client and phase. The design remains intact. Enable the corrected pack and reload with F3 + T.

## Resource layout

Use one PNG per layer. In the **Textures** tab select a layer, type its ID and confirm it. For example, `copper:jade` maps to `assets/copper/textures/sablelife/bossbar/jade.png`. Subfolders such as `copper:panel/frame` work. IDs are at most 96 characters. Use lowercase ASCII letters, digits, underscores and hyphens in each component. Separate path segments with a slash. Dots can separate namespace components. Do not include an extension, local path or URL.

Each PNG must be at most 512 × 128 pixels and 256 KiB. Use transparent pixels in the frame so the fill is visible. Left and right frame edges preserve up to six pixels and top and bottom edges preserve up to four. Smaller images use at most a third of each dimension per edge. The center stretches. Fill and damage trail reveal the left portion of the texture. The cache allows 128 IDs and 2,097,152 pixels per client between reloads.

## Portable design v1

Start with an exported preset. One JSON object contains `version` (1), `distance` (1–256 blocks, normally 64), `normal` (a skin) and `phases` (an array). Each additional phase has an integer `at` (1–99) and a complete `skin`. Use up to eight distinct thresholds in ascending order. The smallest threshold greater than or equal to current HP percentage wins. Otherwise the base skin applies. Changes to max HP also reevaluate the phase.

Every skin contains both `settings` and `layers` objects. Use integer values. Omit default settings and unused layers. Keep the exported spelling and case. Duplicate keys, extra fields, malformed IDs, noncanonical defaults and designs over 16,000 characters are rejected.

| Setting | Range | Default |
| --- | --- | --- |
| style | 0 Vanilla, 1 Mechanical, 2 Futuristic, 3 Ancient, 4 Minimal, 5 Resource pack | 0 |
| vanillaColor | 0 pink, 1 blue, 2 red, 3 green, 4 yellow, 5 purple, 6 white | 2 |
| health, background, frame | RGB as a decimal integer from 0 to 16777215 | #E65151, #302632, #FFFFFF |
| nameColor, trailColor | Same RGB format | #FFFFFF, #FFC257 |
| width, height | 60–360, 4–28 GUI pixels | 182, 5 |
| segments, opacity | 0–40, 10–100% | 0, 100 |
| showName, trail, smooth, flash | 0 off, 1 on | 1, 0, 0, 0 |
| display | 0 hidden, 1 percent, 2 current / max | 0 |
| trailTicks, threshold | 1–100 ticks, 1–100% | 12, 25 |

Layer keys are `background`, `health`, `trail`, `frame`, `icon`. Every layer requires all six fields shown here.

```json
{"id":"copper:brass","tint":16777215,"width":172,"height":14,"x":0,"y":0}
```

Width 0–360 and height 0–40 use GUI pixels. Zero inherits the bar dimension or 14 for the icon. Layers are centered on the bar except the icon, which sits to its left. Offsets are −32 to +32 horizontally and −16 to +16 vertically. White tint preserves the image. Non-default skin colors multiply the layer tint. Enable the trail to display its layer. Resource pack style requires at least one layer. Other styles can also use layer overrides.

Save presets under unique names of 1–40 characters (up to 128 entries). Applying copies the design to the core. **Use on this phase** copies only the selected preset’s base skin. Deleting the preset leaves all applied copies intact. Clipboard exchange excludes names, ownership, live HP and texture files.

# Particle Sprite example · Blinking mechanical eye

1. Copy `sablelife-eye` into the client's `resourcepacks` folder and enable it. To use a ZIP, put `pack.mcmeta` and `assets` at the root of the archive.
2. Add Visual Effects and mark the front face of the eye block. Enable Spatial effect and choose Particle Sprite under Spatial effect pattern. Turn off camera shake and zoom for a purely decorative eye.
3. Click Sprite texture, search for `demo:eye` and click Use texture. You can also enter the ID and click ✓. Select white, set both width and height to 0.9 blocks, enable Full brightness and set Animation to Loop. Use 0.15 seconds per frame.
4. Preview lasts five seconds. Keep the trigger active for a persistent eye. Marked face rotates with the block. Face camera keeps the center attached but turns the image toward the viewer. XYZ offsets use the part's local axes. Full brightness does not light nearby blocks.

## Make your own

`demo:eye` resolves to `assets/demo/textures/sablelife/sprites/eye.png`. IDs may have up to 80 characters. Use lowercase ASCII letters, digits, underscores and hyphens. Separate subfolders with /. Omit extensions, URLs and local paths.

Use a square PNG with transparency. To animate it, stack up to 64 equal square frames vertically, top to bottom. Maximum width is 256 pixels, total height 2048 pixels and file size 256 KiB. Static mode shows the first frame. The module reads the PNG directly and ignores particle behavior and .mcmeta animation.

Each viewer needs the pack. Blueprints store the ID and settings. Missing or invalid textures fall back to the energy dot. Press F3 + T after adding or repairing the file. White tint and opacity 1 preserve the original colors.

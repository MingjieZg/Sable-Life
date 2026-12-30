# Updates from 0.1.320 to the current build

## 0.1.614

[Highlights since 0.1.518](releases/0.1.614_EN.md)

- Pilot death now sends a single 4-tick pulse at strength 15 to either sequence mode. Set a red/blue frequency for external TX.

- Afterimage animation speed now defaults to 0.3. Wireless channel rows now have consistent heights and spacing. The number of rows per page scales with UI density.
- Selected creatures in the Command Wand fleet list have a green button background and retain their checkmark.
- Aligned list entries with editing controls in the command editor, sound timeline and wireless channel settings. Adjusted button alignment in Move Set, the sprite picker and the manual.
- Aligned list rows with the controls on the right in seven editors, including Input Conditions and Combat Events. The first two rows of the Visual Effects picker now group shockwaves, radial blur, heat haze and echo rings together. Existing selections are unchanged.
- Flat and spherical Energy Barriers now use separate cell outlines with Animated Glow on by default in the world and preview. Existing Energy Barriers load as flat circular barriers.
- New Flamethrower modules have Surface spread on and Spread damage off by default. Existing modules keep their settings. Revised the Simplified Chinese, English and Russian manuals.

### 0.1.613

- The pending blueprint faction button sits beside Back. The name field, Create and Delete stay in place. Create opens the blueprint faction settings for review while a binding is pending.
- New Target Alignment and combat modules with a separate search range default to 64 blocks. New sound layers also default to a 64-block playback radius. Attack reach, blast radii and existing settings are unchanged.
- New Target Sensors default to a 64-block radius, up from 12. Existing settings are preserved.
- Enabled moves use the standard button background in Move Set. Only disabled moves have a red background. The Chinese model picker now displays Alex by name.
- Skipping or unbinding a blueprint faction no longer pauses single-player worlds while the confirmation is open.

- Each Command Wand stores its own G1–G8 names. Press Tab and open Group names. Clear a name and click the check mark to reset it.
- Energy Orbs can pierce living targets and retain a configurable percentage of direct damage after each pass. Reflection keeps the remaining passes. Each target takes one direct hit, and only the final impact can trigger an explosion. Piercing defaults to off.
- Survival Life Cores price Energy Orbs by potential direct damage and diameter, counting the blast once. Existing orbs keep their previous cost until resized or piercing is enabled.
- Arrow and Gun now offer entity piercing in the Damage tab. Set the number of passes and the damage retained after each pass. Each projectile hits each target directly once and can explode only on final impact. Survival Life Cores charge for potential direct damage plus one blast. Existing weapons keep piercing off.
- During a session, the module dashboard remembers the selected module, category, list page, property pages and expanded folders for each core. Reopening locates the first property you were viewing, even after a layout change.
- The dashboard shows the current move and elapsed time, Energy Orb charge, flight and deflection, and whether Energy Orb, Arrow or Gun is waiting for a target or counting down to the next shot.
- The module dashboard uses green for active states, pale purple for standby, yellow for configuration issues or restrictions, and red for damage or errors. Invalid marks show the reason first.
- Energy Orb now opens on Launch by default, followed by Charge, Deflect, Blast, Appearance and Sound.
- Select Appearance to open the live Energy Orb editor directly. Appearance settings now appear only in the editor. Back returns you to your previous tab and page.
- New Energy Orbs use a warm gold core and a pale gold outer effect, with Light Rays enabled and Glow intensity set to 0.4. Existing orbs keep their settings.
- Linear Movement adds Scale speed with signal below Travel speed, off by default. Anchor Power and wireless channels scale speed in real time by signal strength divided by 15. Zero cancels travel. Force movement is now first on the Collision tab.
- Server settings are grouped by purpose. Each core lists its module toggles in the same order as the in-game module picker, followed by its disabled add-ons. Existing keys and custom values are preserved.
- Removed flyby sounds from Slash. Arrow, Gun, Mortar and Homing now require 4 blocks of travel before a flyby sound can play. Distance is checked at the point of passage. Launch and flight sounds are unchanged.
- Reflected Energy Orbs can hit their launcher, allies and the player who reflected them, both directly and through blast damage. If the orb overlaps that player when reflected, they are protected until it clears them.
- New Visual Effects modules use light blue (#66CCFF) as the default pattern color. Existing modules and presets keep their colors.
- All six Visual Effects symbols stay steady in the world and preview without bobbing or pulsing. They still fade in and out in the world.
- Reopening the same core after releasing it now restores the selected module, category and property page.
- Hover over any of the four Energy Orb blast styles to preview it. New orbs use Energy Burst. Saved orbs retain Particles Only and Implosion.
- Energy Orb’s Particle Burst sends selected impact particles outward from the hit point. Adjust the count, radius and duration, then play the preview in Appearance.
- Energy Orb adds Energy Burst, Shockwave, Implosion and Supernova. Layer impact particles over any style, tune the color, radius and duration, and play the result in Appearance. Existing orbs keep their particle effects.
- Fixed gaps in the center of large Energy Orbs with radial rays enabled.
- Energy Orbs have a configurable flight limit of 0.05–60 seconds, defaulting to 30 seconds. Charging takes no flight time. Deflection resets both time and distance. Module category buttons scale with UI density.
- Energy Orbs can now fire straight along the marked face without a target. Existing blueprints retain target aiming. The Launch tab now labels the size setting “Final orb diameter”.
- Players can optionally shoot down homing missiles in one hit without detonating them. Energy Orbs can fire at regular intervals while earlier orbs charge or fly. Both options default to off.
- Combat Event rules line up with the enable toggle and the settings below it, with space reserved for the page controls.

### 0.1.609

- Bind up to 16 machines to a Command Wand. Hold it and press Tab to select individual cores, choose a group (G1–G8) or use All Command. Target Sensor and weapon targeting can independently follow your left-click target. Existing wands retain their bindings and settings.
- Linear Movement can acquire its own target or use a linked Target Sensor. Command Wand destinations and targets have independent timers, so you can redirect fire while moving.

### 0.1.608

- Bullets, arrows, mortar shells, homing missiles and flames ignore the firing construct’s connected structures. Projectiles also ignore its hitboxes. In Direct Pursuit, missiles leave the hovering formation along their deployment direction and curve toward the target according to tracking strength. Set charge time to zero for a continuous launch.
- Blueprint Spawn now disables editing controls when you lack permission. The module picker, preset list and Move Set action picker only offer Virtual Command Block and Message Display when you have permission to use them.
- Reorganized properties across all 67 built-in modules. Another 28 modules now use tabs like Energy Orb. Each tab remembers its page, and green check marks indicate enabled options.
- Energy Orb settings now have six tabs with independent pages. Green check marks show when Charge, Deflect or Blast is enabled. Edit the orb’s appearance directly in the preview to see changes immediately.
- Summoned Weapon can fire Energy Orbs. Weapon expiry or owner death cancels charging. Launched orbs can return to the Summoned Weapon marker even after the weapon expires. If the owner dies, outbound and returning orbs continue straight.
- The Energy Orb’s Crystal style now features a pixelated cube inside two translucent frames that rotate in opposite directions. The core and both frames share one pixel scale at all viewing distances, with symmetric patterns and soft, muted gradients. The preview shows the same design.
- Energy Orb arcs lift off the surface and curve back. The flat vortex faces the camera, with three translucent spiral arms spaced 120° apart. Charge position lets you follow the marker or stay where charging began. Growing orbs now keep their center in place.
- New Energy Orbs start with a single color that fades at the edges. Glow starts at zero, with the shell and light rays off. Increase glow for a bright center and enable Light Rays to show beams. Existing orbs keep their appearance.
- Radiant Sphere defaults to 3D and adjusts detail with viewing distance. Choose 2D for a camera-facing core. The preview uses the same rendering mode as the projectile. Plasma, Black Hole, Crystal, crossed rings and electric arcs retain their 3D geometry. Drag with the left mouse button to rotate the preview.
- Set the number, width and radius of crossed rings. Electric arcs and vortex arms each have their own count and width. Choose Radiant Burst to surround the orb with rotating beams. Set their count, width and length, then use the shell controls for color and rotation speed. The 3D beams fade toward their tips. With a compatible Iris version, orbs using Radiant Burst cast no shadows. Wireframe is no longer in the shell picker. Existing orbs that use it retain their appearance.
- Energy Orbs pass through the firing construct and its hitboxes until deflected.
- Energy Orb’s Impact visual opens the particle picker directly. It starts with one explosion particle per hit.
- Energy Orbs no longer leave trails in flight or in the preview. Vortex arms taper to a point. Homing orbs now update their aim as the targeted construct moves.
- Energy Orb joins the attack modules. Preview its appearance and configure charging, tracking and explosions. Players can combine hits or damage to interrupt a charge, deflect an orb or disperse it. Interrupts, deflections and hits on the launcher have separate output channels.
- Hover over the disabled + Add button at the module limit to see the limit and where to change it.
- Core Settings separates target type priority from target sorting. Modules that acquire targets inherit the core by default or can sort independently by distance, current HP, HP percentage or Max HP. Overrides bypass damage, list and type preferences while preserving filters. Linked modules use the Target Sensor’s selection.
- Cores, Target Sensors and priority sequences support Random sorting. Set an interval of 0.05–600 seconds for the core, an independent Target Sensor or each Random step. The default is 5 seconds. Inherited priorities use the core interval. Sensors prefer a different equally ranked target when available and keep a lone target.
- The targeting sequence editor aligns the mode button with the priority column, matches input and button heights, and centers a smaller Add button between the page controls.
- Set minimum and maximum retargeting delays for the core, Target Sensor and each Random row. Equal values give a fixed interval. Target Sensor can prefer a type independently, for example picking a random player before considering mobs.
- Target Sensor’s Signal Override uses the first powered row from the top. When all channels are off, the sensor returns to its usual priority. Select Random to set that row’s interval next to its channel. Time mode still loops and resets on stop. Linked modules share the selected target.
- Existing signal sequences keep their channel assignments, row order and intervals. A powered channel now selects its row directly. If several rows share a channel, only the top one can take effect. Assign distinct channels to control those rows separately. Back or Esc saves changes.
- Target Sensor can prioritize the nearest target or the highest or lowest current HP or HP percentage. Linked modules share the selected target. New and existing sensors inherit core priorities by default. You can also prioritize the highest or lowest Max HP, regardless of damage taken.
- Wild Encounter asks for confirmation in a centered dialog before merging, replacing or updating a preset. Press Esc or choose Cancel to leave settings unchanged.
- The UI density button to the left of Presets in Wild Encounter shares the four density settings with the module panel.
- Wild Encounter now centers the Client Whole Saves heading, description and buttons, with extra space before manual presets.
- Death fireworks now have a Launch animation toggle, enabled by default. Rockets rise with sparks and a launch sound. Turn it off to burst immediately at the chosen height. Height 0 always bursts in place.
- Right-clicking a core or creature shows only the core name, state, HP and creature name in chat. Inspecting an active core no longer displays an action bar hint. Activation now shows only “Life Core activated.”
- Visual Effects now lists Honeycomb Shield (Flat) and Honeycomb Shield (Spherical). Preview the spherical shield with a radius of 0.1–32 blocks, an arc of 5°–360° and a cell size of 0.1–4 blocks. Partial shields end in whole cells without a separate border. At 360° the sphere closes. Spherical shields and previews open from the front and fold in reverse. New spherical shields stay open at 90% opacity while triggered by default. Contact, repeat playback and legacy domes keep their timed playback. Existing domes keep their original mesh until you change the arc or cell size.
- Honeycomb Shield in Visual Effects now offers a grid layout. Set width and height independently from 1 to 64 blocks and hexagon side length from 0.1 to 4 blocks. The preview shows radial, horizontal, vertical or bottom-up expansion. Dense grids use larger cells to limit rendering cost. Existing shields keep their round layout and size.
- Open Presets next to Close in the Wild Encounter Tool. Save rules from all dimensions to Client Whole Saves to add new rules when a save loads in this instance. Local settings for the same dimension and blueprint take priority. Disabling automatic imports leaves existing rules intact. Browse saved presets by page, save, update, delete, merge or confirm a replacement. Merge skips conflicts. Replace preserves counts and cooldowns for matching rules. Each save tracks its own encounters.
- Visual Effects now labels Electric Arc and Energy Beam with “Two Point” in the picker and settings.
- Use Select particles in either death pattern window and return to preview the mix. Each stage uses its own particle count and spread, plus the color, size and lifetime of each particle type. The window samples up to 512 particles. Use Preview in the world to see the full effect.
- Enable Death firework to launch a harmless firework alongside existing death particles and sounds. It rises through blocks from the death effect center. Choose one of five shapes, trail, twinkle and a height from 0 to 128 blocks. The default is 12. Set 0 to burst in place. The feature starts off. Select particles now aligns with the right column of patterns.
- Arrows, gun rounds, mortar shells, homing missiles and slashes can play both flight and flyby sounds. Set the flyby distance and minimum speed independently. Existing sound settings are preserved.
- New Target Sensor, Target Alignment, Auto Facing, Linear Movement, Mob Model and Altitude Control modules default to All targets. Relative Follow now offers an optional rotation collision check, off for new modules. Existing settings are preserved.
- Button spacing in both death stages, the pattern picker and firework settings now matches the top row. In both stages, Restore Defaults and Preview line up with the firework toggle and Firework Settings.
- All three core types now use the same five-unit gap between paired buttons and before the confirmation buttons for names, owners and numeric addon settings.

- Teleport Dodge now starts with portal particles and the Enderman teleport sound in the editors. Edit either list directly or clear it to turn that effect off.

## 0.1.582

- Target-relative dodge buttons now follow a compass layout. Changes save automatically. Use Back in the upper right to return.

- Teleport Dodge supports ten self-relative and four target-relative directions, target distance, facing on arrival and a maximum range. New lights default to Always display. Existing lights keep their trigger requirements.

- Ender Dodge is now Teleport Dodge. Choose Off, Default or Custom separately for particles and sounds at departure and arrival.

- Velocity Sensor groups each detection switch with its settings. Displacement detection follows the speed output channel when speed detection is on.

- Velocity Sensor now measures speed and displacement simultaneously with separate switches, signal strengths and output channels. Both use the same mark and trigger.

- New configurations allow 512 modules per core by default, up from 256. Existing settings and saved modules are preserved. Server admins can still choose a limit from 16 to 1024.

- Velocity Sensor can measure net displacement of a marked face in 3D, horizontally or vertically. Losing the trigger resets the timer. Existing sensors keep their speed settings.

## 0.1.581

- With creative player detection off, Sound Sensors ignore lever clicks, pressure plate sounds and block-category footsteps that can be traced to creative players.

- Fixed positional player footsteps bypassing the Sound Sensor’s creative player filter when the sound had no attached player.

- Sound Sensors can listen for game events, sound sources and whitelisted IDs together. Blacklisted IDs take priority. Matching multiple rules triggers the sensor only once. Existing sensors keep their previous settings.

- Sound Sensors now ignore sneaking footsteps when filtering by sound source or ID. Sneaking leaves the last known sound position unchanged.

- New Sound Sensors ignore creative players by default, including projectiles and gunfire with an identifiable shooter. Existing sensors keep listening as before. Turn on “Detect creative players” to test in Creative mode.

- Lens Flare no longer has side rings. Connected strokes meet smoothly. Energy Barrier now comes in flat and domed shapes. Afterimage ignores slight jitter. Existing Shock Diamond effects still play, but the picker no longer lists them.

- Afterimage can follow the whole creature or just the marked part. Each moving part leaves a fading silhouette in the selected color.

- Visual Effects offers Lens Flare, Energy Vortex, Energy Barrier, Afterimage, Electric Arc and Energy Beam. Motion Lines have been removed from all blueprints. Existing blueprints can still play Shock Diamond. Arcs and beams can connect two faces on one rigid body. Afterimage leaves fading outlines along the marked face’s path. These effects are cosmetic.

- Use the green or red button next to a move’s name to toggle that move. It now lines up with the Back button above it. The list marks disabled moves with [OFF]. The status line tells you whether the move or the whole Move Set is disabled. Use the module settings to toggle the entire set.
- Adjust sprite width and height in the Sprite Texture picker. Turning off Camera Shake now hides Shake Frequency as well.
- Fixed the upside-down Shield Fracture preview in the Visual Effects picker.
- Anchor Power can read redstone from a separate block on any connected part. Left-click Mark input to choose it, right-click the same button to restore the default, or use Preview input to highlight the input in cyan. A missing input stops the trigger without moving the module’s effect.

- Channels added from the Wireless Channels or Sequence panel now default to Sequence / internal. Existing channels keep their current mode.

### 0.1.576 (development snapshot)

- After a quick off/on cycle of the wireless master switch, the first Chat Sensor toggle turns the signal on and Contact Sensors no longer replay old pulses. Target State and Velocity Sensors start with fresh samples. Message Display cancels queued messages. Chat rules and message delivery keep their cooldowns.
- Turning off the wireless master switch immediately clears Sound Sensor memory and cooldowns. Switching it right back on no longer replays an old signal.
- Sound Sensors ignore sneaking players’ footsteps but still detect actions such as placing blocks. Sounds attached directly to players and tagged as hostile now count as player sounds. ID filters still use the original sound ID.
- Redstone Core Move Sets can check targets. Existing saves retain their previous behavior. Imported HP phases, per-phase limits and damage taken remain saved but do not affect selection or interrupts on Redstone Cores.

- Redstone Cores support Relative Follow, Target State Sensor, Message Display, Sound and Combat BGM. Message Display is opt-in separately for Redstone and Survival Heart Cores. Both default to a 64-block local radius, a shared one-second cooldown per core and titles enabled.
- [Message Display](MESSAGE_DISPLAY.md)

- Auto facing, Target alignment and Linear movement keep investigating after Sound Sensor memory expires. A new matching sound redirects them. Gameplay signals still expire on time.
- Fixed an extra empty field appearing after reloading a Sound Sensor with no sound IDs.
- Fixed the Apply button briefly turning gray when changing options or switching tabs in the boss bar appearance editor.
- The Schematic Tool and Wild Encounters now position blueprints using the size of each part saved by Pocket Sized. Wild Encounter previews and clearance checks use those sizes too. Blueprints without saved scales still use the original placement rules.
- Relative Follow and Auto facing can split horizontal and vertical tracking. Multiple Signal turning modules can control yaw, pitch and roll independently. Existing priorities still apply on each axis.
- Hover over a Visual Effects pattern to preview it. A block wall makes the distortion from Ring Shockwave, Radial Blur and Heat Haze easier to see. Heat Haze adds rising distortion above a marked vent with independent width, height and depth (0.1–32 blocks each), plus adjustable speed and strength.

- Click Sprite texture in Visual Effects to browse built-in, vanilla and resource pack textures together. Type or scroll to resize the preview, then click Use texture to save the texture and dimensions together. Reset size restores both dimensions to 0.4 blocks without changing the selected texture. Existing blueprints keep their square sprites.

- Fixed an intermittent crash when switching languages from the Heart Core screen with the default font.
- Sound Sensor now labels the listening mode as a single choice and marks selected events and sound sources with checkmarks. Changes save automatically. Use Back in the upper right to return to module settings.

- Use Related only beside Fit all to isolate a node and its upstream and downstream connections. Show all restores the previous layout and camera. Auto layout is now called Restore.

- Manage Move Set folders on the right while browsing moves on the left. Ctrl-click individual moves or Shift-click a range to assign or ungroup them together. The reorder arrows now match the folder button width and align with the list edge.

- Changing a module or move folder color updates the checkmark and color strip without dimming the panel. Long Module Graph connections now meet the arrowheads horizontally.

- Manage folders beside the live module list. Move folders repeatedly without closing the editor, then use Back to return to Groups. Sound Sensor highlights active choices in green and separates bulk actions from the list. Add sound IDs with Enter or Add, paste several at once, and page through the list to remove individual entries.

### 0.1.558 → 0.1.572 (local test build)

- Sound Sensor supports 12 event categories, including block placement and breaking. The two-pane editor also lets you filter by Minecraft sound source or use a server sound ID whitelist or blacklist. Existing blueprints keep their original filters.

- Organize moves in folders within each Move Set. Manage module folders under Module manager → Groups. Pick a swatch to change the folder color. Contact Sensor, Velocity Sensor and Sound Sensor now appear without the Signal prefix. Restored the full Search modules hint.

- Groups now lists empty folders in sidebar order, so you can assign a module as soon as you create a folder.

- Left- or right-click a module setting with four or more options to pick from a list. Shorter lists still cycle in both directions.

- The read-only Module Graph maps references and signal channels. Search, pan, zoom or jump to a module from the graph. The original list remains available.

- Each Move Set supports 64 moves and 32 actions per move. Organize modules in named, colored folders with independent display order. The original list retains execution order.

- Particle Effect now has a pattern picker with Cone, Fan, Arc, Helix, Vortex, Disc and Hemisphere. Adjust emission angles, radii, size, spin and motion. Density allows up to 128 per type with batched synchronization.

- Flame and Particle Effect can spread along surfaces for up to 128 blocks. Adjust speed, fan width, surface offset, deceleration and fading. Flame can optionally deal spread damage with its own multiplier and distance falloff. It defaults to off. Walls block the spread, and direct and spread hits share a hit interval.

- Sound Sensor detects footsteps, the start of eating, goat horns and TaCZ shots. Filter by owner, then hold a signal or send a pulse. Auto facing, Target alignment and Linear movement can use the last sound position without switching combat targets.

- New cores default to 0.10 seconds of melee protection with separate timers. Other timers start at zero. Existing cores retain their settings.

- Hit invulnerability can use one timer or separate timers for melee, projectiles, explosions and other damage across the body and hitboxes. Ender Dodge supports bullets, optional melee and explosion dodges, and a marked front.

### Boss names and tooltips

- Boss bars now inherit the creature’s name colors and formatting by default. Each HP phase can use a custom color for the name and HP. Previously saved RGB colors still apply. Futuristic is hidden from the picker and still renders in existing designs.
- The Inspection Tool and Wild Encounter Tool now explain their purpose on hover.

### Boss health bars

- Search and preview textures from enabled resource packs. Replace one layer or apply a complete style with health phases. Restore vanilla while keeping the vanilla color and display distance. See the [resource pack guide](BOSS_RESOURCES.md).

### Ars Nouveau

- Harm, Cut, Crush and Windshear can hit body blocks. Ars Nouveau calculates the damage and applies Amplify. Windshear requires an airborne target, and Crush checks whether the target is underwater. Hitbox-only mode still requires a receiver.
- Chain Ignite into Flare or Freeze into Cold Snap. Wither keeps its normal pulse timing across overlapping hitboxes. Releasing or unloading the construct clears these temporary spell effects.
- Lightning, Fangs and Firework rockets with explosion stars can hit structures within their attack areas. A single rocket deals damage only once per construct, even through overlapping hitboxes. Explosion keeps its existing behavior.

### Target State Sensor

- Check for a held item or an empty hand in the main hand, off hand, either hand or both hands. Search by name or ID and select up to 32 items per condition. Matching uses item IDs only.

### Defense settings

- Hit protection starts on the tick after HP drops. Every pellet that lands on the first tick counts. A setting of 0.05 s protects only the next tick.
- Fixed missed hits on moving hitboxes and missing armor-piercing damage from TaCZ pellets. CBC shells now deal direct damage once across overlapping hitboxes. Impact explosions still count separately. When the shell has a shooter, both direct hits and explosions respect Per Attacker protection.

- Heart Cores can ignore hits for 0–10 seconds after losing HP (off by default). Choose Per Attacker or Global. The body and hitboxes share protection. Ordinary player melee hits can now land once per tick on either, with attack strength still affecting damage.

### Velocity Sensor

- Mark a body or connected part to measure overall speed, movement along world or local X/Y/Z, or angular speed. Set a direction and threshold, then send a fixed wireless signal or scale it from 0 to 15 with speed.

### Particle Effect

- Crescent Shard now tapers to two sharp tips. Streak Spark follows its flight direction with a bright head and a fading tail.

- Click a particle in either list to preview a single sample between the lists. Particles with only a texture or name available remain selectable.

### Relative Follow and Target State Sensor

- Fixed a crash when the language picker tried to draw text while fonts were reloading.
- Relative Follow adds **Slide along walls** (off by default). When blocked, the machine can still move along clear axes. Ignore Y leaves height to physics or Altitude Control.
- Relative Follow keeps a marked block two blocks behind the owner or target by default, leaving height alone. Choose a relative height, offset along the line of sight or match orientation alone. Following resumes after Travel, Teleport or Ender Dodge.
- Target State Sensor combines up to 32 enabled or inverted conditions on one target using All or Any. Detect HP, recent loss, swings, damage, movement and item use. Existing health checks and both Heart Core server switches migrate automatically.

### Message Display and Chat Sensor

- Select a message and use ↑ or ↓ to change its playback order. Its subtitle, duration and delay move with it.
- Chat Sensor adds **Non-owners** to **Listen to**. It excludes the current permanent owner. If there is no owner, all eligible players in range can trigger the sensor.

### Ender Dodge

- A new Function module can teleport a machine just before an arrow, trident, snowball or egg hits its body or an Entity Hitbox. Select any combination of left, right, forward and backward relative to the incoming shot. Left and right are enabled by default.
- Configure chance, distance, cooldown, ground support, particles, sound and a success pulse. Blocked destinations give other selected directions a chance. Travel resumes after a dodge. If no destination works, the impact resolves normally.

### Contact Sensor

- Contact Sensor ignores arrows embedded in blocks, including blocks on moving Sable structures. Arrows become detectable again when they come loose.

### Linear movement

- Teleport can interrupt Travel. Keep the original trigger active to resume from the new position for the remaining distance or toward the original destination.
- The newest eligible Travel trigger replaces the current route. List order breaks ties. A held signal cannot take control back mid-route.
- Right-click terrain with the Command Wand to redirect Travel while charging or moving. Changing course preserves the remaining distance, charge progress and cooldown. Forced movement turns from the current position.

### Natural spawning

- Choose Any Time, Day or Night per rule. Existing rules default to Any Time. Preview and Test spawn remain available at any hour.
- Operators can reuse rules across worlds with `/sablelife wild export <name>` and `/sablelife wild import <name>`. Lists cover all dimensions and reference separate blueprint files. Identical rules are skipped. Conflicts or missing blueprints cancel the entire import.

### Visual Effects

- **Particle Sprite** stays attached to a marked face while triggered, including when the part turns. Use a built-in dot, ring, starburst or lightning bolt, or browse and preview Minecraft and resource pack textures. You can still enter a texture ID directly. Static and animated PNGs are supported. Adjust color, size, opacity, brightness, orientation, rotation and local offsets. See the [blinking eye example](../examples/particle-sprite/README.md).

### Chat Sensor, Change Ownership and factions

- **Chat Sensor** is a Signal module. By default it listens to the owner's ordinary chat within 32 blocks. Choose named players, the owner plus named players, faction members, faction members and allies, or everyone nearby. The range is 1–256 blocks in the same dimension. Match bare messages or address a construct by name, custom call sign or squad. Enable broadcasts to accept `All` or `全体`.
- Each sensor checks up to 64 message rules in order. The first matching rule wins. Use exact, prefix or substring matching to pulse, toggle, turn on or turn off an internal channel. Channel 0 emits only a match event. The module keeps no chat history.
- **Change Ownership** is a Function module. Choose the nearest player, an empty-handed visitor interacting with the body, the top recent damage dealer, the speaker who matched a specific rule, or a named player. Defaults are 8 blocks, no replacement and one successful use. Clearing an owner requires an explicit trigger and permission to replace. Success and failure can pulse separate channels. A speaker must pass both modules' checks.
- Keep the original faction by default, clear it, or adopt the new owner's sole eligible public faction once. If adoption fails, both owner and faction stay unchanged. Ownership grants no editing or dismantling privileges. A temporary override blocks permanent changes by modules and addons.
- Shared configurations retain rules and call signs. Set up listener lists and named candidates locally. New blueprint instances start with unused one-shot modules. Existing saves keep their original owners. Only cores with a Chat Sensor listen for chat.
- The [Ownership API and chat events](OWNERSHIP_API.md) support queries, validated changes, cancellation and notifications. See the [Java addon example](../examples/ownership-addon).

### Mob Model, hitboxes and the Override Tool

- Choose regional clothing and professions for villagers and zombie villagers. Cats, wolves, horses, parrots, axolotls, foxes, mooshrooms and sheep also have variant selectors.
- Display Steve, Alex, a player skin by Java username, or a wide or slim resource pack skin. Blueprints store the name or skin ID. For `crew:pilot`, supply a 64×64 PNG of up to 64 KiB at `assets/crew/textures/sablelife/skins/pilot.png`. Missing resources use a default skin. Press F3 + T after restoring the pack.
- Each pilot on a life core can show its own health bar within 64 blocks. Pilot and Entity Hitbox receivers can play a separate sound when they take damage. Existing blueprints start with these features off.
- The Override Tool tooltip explains temporary combat allegiance, what happens without a clear faction, and who keeps ownership.

### Advanced Boss Health Bar

- Open **Core Settings → Boss health bar → Appearance** to preview a hit and try different HP levels. Choose Vanilla, Futuristic, Minimal, Capsule, Box, Bevel, Diamond, Arc or Resource Pack. The five new shapes offer Pixel and Smooth edges. Existing Mechanical and Ancient designs still render as before. Customize colors, size, segments, name, health text, opacity, distance, smoothing, damage trails and low-health flashing.
- Add up to eight HP thresholds. Each phase can have its own style, animations and textures. Healing switches the bar back. These visual effects leave health and combat unchanged.
- Save full designs as personal presets. Copy, rename, delete or share them as JSON. Applying a preset stores an independent copy on the core.
- Resource packs can supply background, health, trail, frame and icon textures. Clients missing a texture see the vanilla bar and keep the design. [Example pack and author guide](../examples/bossbar/README.md).
- Mining and drops now share a row. The chunk count sits with its switch. Existing worlds and blueprints retain their original bar colors and visibility settings.

### Detached parts

- Fixed right-clicking **Handling** to go back one option. Left-click moves forward, and both directions wrap around.
- Fixed a dying core claiming and deleting newly attached structures after a reload. During the countdown, cleanup follows the original blocks as they move and leaves newly glued or placed blocks alone.

- Ordinary Heart Cores can keep ownership, clean up parts after a delay, or release them as ordinary Sable structures. Released parts no longer receive the core’s protection or transfer damage to it. They survive limb cleanup and the core’s death and grant no limb loot.
- Part Break gains **Release detached parts**, off by default. When enabled, it overrides the core setting only for parts confirmed to have separated in that break. Reconnected parts, groups containing another core and parts already claimed for loot are excluded.
- Part Break checks large structures over several ticks and waits longer for larger builds to split. It can release the larger section even when the core moves with the smaller one.
- Survival Heart Cores cannot release parts. Existing saves and blueprints keep their marks and delays. The previous cleanup toggle maps to Cleanup when on and Keep when off.

### Mob Model

- **Mob Model** attaches a mob to a marked part. Adjust position, rotation and scale on each axis, show a seated pose or track a target with the head.
- **Pilots** on life cores can have separate hitboxes, HP and damage multipliers. On death, remove the pilot, kill the core or pulse an internal channel. Redstone cores support display only. The manual explains what happens when a part detaches, a chunk unloads or the marked block breaks.

### Server settings

- Server owners can use `survivalHeartCoreExplosionProtection` to protect Survival Heart Core blocks or allow explosions to break them. The default honors the player's setting and restores it after an override. Ordinary Heart Cores and damage to core HP are unaffected.

### Module improvements

- Light Source now previews the configured color, brightness, radius and animation for the player using Preview, even without a trigger.
- Sensor Mine adds Detonate on expiry, off by default. Mine lifetime and Arming delay start together on placement. A mine that triggers early cannot detonate again.

<a id="01512"></a>

## 0.1.518

Changes since 0.1.500 for Minecraft 1.21.1 on NeoForge. Use the same Sable Life version on the server and all clients.

### Move Set conditions

- The new “Ignore target and HP phase” option under “Move conditions” lets moves qualify without a target. Wireless channel, previous result, movement, damage, terrain and addon conditions still apply. Existing move sets keep their previous behavior.
- Each move now supports four target requirements. Default shows whether the current conditions require a target and preserves existing behavior. Require target, Ignore target and No target only override that choice for one move. The outer Move conditions setting still controls the entire set.
- Patrol and attack can share a Move Set. Use No target only for patrol and Require target for a Priority attack with interrupts enabled. Match their target filters so the attack can interrupt patrol when an enemy appears and patrol can resume after combat.
- No target only now waits for sight memory to expire. Patrol and attack track contacts separately. Opening the conditions panel neither starts a timer nor runs addon checks again.
- Numeric fields show their upper limits in the units used for input. Terrain obstacle detection now reaches up to 64 blocks, with the default still at 4. Beyond 32 blocks, the check runs in sections from near to far and stops at the first obstacle.
- After marking or re-marking terrain, ground contact or a damage part outside editing range, reopening the same core returns you to the original move and conditions page.
- To turn while roaming, give walking a weight, mark the obstacle detection area for the turn and set the turn to Priority with interruption enabled.

### Step Assist

- The new Step Assist function module lifts connected parts by the height of a low step during travel. Adjust maximum height, look-ahead distance, lift duration and cooldown, or toggle headroom and landing checks. Existing blueprints keep their current modules.
- Detect grounded parts automatically or select up to 32 substructures. Import an independent copy from foot protection, rename, re-mark, preview or remove parts. Marking and preview return to the same list page.
- Step Assist gains a Lift mode setting. Whole-body lift raises all connected parts together and remains the default for existing blueprints. Physical lift pushes up on parts that meet the step, allowing the body to tilt under gravity.
- Step Assist uses the collision shapes of grounded parts and travel speed to time each lift. Empty corners of the bounding box no longer trigger a step during diagonal travel. A lift can start no farther away than the configured look-ahead distance or 0.45 blocks, whichever is less. A small gap helps the feet clear the edge without sliding back down.
- Step Assist adds Extra lift height (0–1 block). New modules default to 0.2 blocks. Existing saves and blueprints keep their previous 0.035-block clearance. The headroom check includes this extra height. Maximum step height still limits which steps qualify.
- Step Assist keeps its lift while turning, can retry after a short retreat and checks overhead clearance for irregular bodies. Selected part names and marks survive blueprint transfers. Reopening a core after marking a distant part returns to the previous page.

### Movement and orientation

- Linear movement can use position axes left free by Hover anchor. During Travel, active Step Assist takes over from the built-in step setting to prevent double lifts.
- Gyroscope can level the body during Travel with gravity off. Altitude control can adjust height during horizontal Travel, including forced movement. When moving toward a target, turn off Use target height to let Altitude control manage height.
- Auto facing can track horizontally during gyroscope recovery. Vertical tracking also remains available during roll-only correction.

### Hover anchor

- Lock yaw, pitch and roll independently. The old Lock rotation setting sets all three locks on or off. While anchored, Signal turning, Auto facing and Gyroscope can use unlocked axes around the marked point.
- Hover Anchor now supports elastic rotation in Elastic pin mode. Set Maximum angle per axis to 0–90°. Only locked axes use this limit. At the default 0°, rotation stays fixed as in existing saves.
- For a swimming creature, lock pitch and roll only. Leave yaw, X, Y and Z free. Altitude control can maintain depth while Propulsion and steering move the creature. The anchor can stay active throughout the move.

### Altitude control and contact sensing

- Mark a block to maintain a default ground clearance of 10 blocks, follow a target vertically or swim below the local water surface. Set the active medium, ascent and descent speeds, acceleration, tolerance and stability.
- Look ahead and Natural bobbing are independent and off by default. Ground clearance can sample four points along horizontal travel up to 128 blocks ahead in loaded terrain. Bobbing has adjustable amplitude and period.
- Contact Sensor can measure 1–128 blocks along a ray. Detect terrain, other Sable structures and liquid surfaces, with held, pulsed or distance-based output. Preview highlights the nearest hit. Existing configurations keep their contact box.
- Altitude Control picks an eligible controller for the current medium. Look ahead ignores overhead roofs, and the controller limits compensation when vertical travel is blocked. Saved Hold current height modules keep their behavior until you select a different mode. The mode is hidden for new modules. A physics failure suspends only the affected controller.
- Rays scan only the part of each structure that they intersect. Preview has its own work limit. Incomplete samples preserve the last confirmed contact so recovery does not emit a second pulse.
- Air-only target tracking holds above open water if a target dives. A submerged tracker can surface when no other controller can take over.

### Auto facing

- Horizontal tracking appears above Vertical tracking and defaults to on for new and existing modules. Existing Vertical tracking settings are preserved. Vertical tracking alone matches the target’s elevation without changing heading, even when a collision prevents tilting. With both options off, the module leaves turning to other controllers.

### Target alignment and Gyroscope

- Horizontal tracking in Target alignment defaults to on. Turn it off to stop left and right corrections while retaining vertical tracking, forward and backward signals, and other sources on shared channels.
- Pitch stabilization and Roll stabilization in Gyroscope both default to on. Existing calibrations still work. To keep a creature from banking while allowing it to climb or dive, mark the forward-facing side of a fixed part, calibrate and leave only Roll stabilization on. The green arc shows the allowed roll.

### Natural spawning

- Choose Open sky, Surface (cover allowed), Cave or Underwater under Spawn environment. Existing rules keep their original placement behavior through the Open sky and Surface modes.
- Underwater depth measures from the surface to the top of the blueprint. Set it from 0 to 128 blocks, with a default of 4. The entire blueprint must fit in water, clear of the floor and other structures. This mode always checks the full bounds and leaves terrain intact. Preview and Test spawn use the same depth.
- Left-click Spawn environment to move forward or right-click to go back. Rule changes save silently. Errors still appear.
- When cleanup is waiting for an unloaded object, hover over the button to see its last known dimension and coordinates. Pending objects still count toward the limit. Cleanup resumes when they load.
- The server checks permissions and nesting depth before parsing natural spawn rules. Invalid requests leave the previous rules intact.

### Moving sound sources

- Approach, ambient, hurt and trigger sounds move and rotate with the marked part. Delayed layers start at the marker’s current position. Existing blueprints work without remarking.
- Charge sounds for lasers, homing projectiles and linear movement also follow their source on the structure. Explosions, impacts and block contact sounds stay where the event took place.

### Core interaction and particles

- Fixed a client crash when switching languages repeatedly. Button labels now use glyph measurements captured while the font loads.
- Binding a blueprint faction restores the Create and Delete controls. Factions created from blueprints by the single-player host or a server admin show “Created by Server” and the admin does not automatically join. Regular players keep their name as creator. Binding an existing faction preserves ownership.
- Right-clicking a core with a Create wrench now removes its disguise without opening the editor or activating the core while sneaking. Existing interaction permissions still apply.
- Motion trail defaults to off for new Particle Effect modules. Existing modules, blueprints and presets keep their settings.

### Module capacity and reliability

- The core can track availability for 256 built-in module types. Existing type order, module counts per core and addon registration stay unchanged.
- Light Source skips viewers without a working network channel. If the Iris shader-state query fails, the client logs the cause, limits retries and checks the API again on resource reload.
- Wide diagonal obstacle checks now reach the far end of the marked region. Terrain checks and Contact Sensors use separate per-tick budgets. Altitude Control uses the actual water surface to tell when a mark is submerged.

### Rendering and blueprint compatibility

- With Iris installed, Light Source uses depth-based rendering when the shader-state API and the client's depth buffer are usable. A failed check skips Light Source illumination. Clients without Iris continue to use Veil for Light Source.
- Walker Remote blueprint support checks the Photomancy API, Walker cores and receiver binding data before registering. A failed check skips this integration.
- A missing addon interface blocks only moves that use the affected condition. Walker Remote blueprint integration preserves existing mappings when it detects a conflict or an incompatible interface.

### Addon examples

- API Demo 1.0.2 still supports 0.1.470 and can load with Sable Life 0.1.500 and later, including 0.1.518.

## 0.1.500

Existing server configurations keep their `maximumModulesPerCreature` setting. New configurations default to 256.

Changes since the [0.1.440 stable release](releases/0.1.440_EN.md), including the intervening test builds.

### Signal Modules and Wireless Channels

#### Move Sets

- The Add Module picker uses the same row height as the action list. Maximum target distance shows its input cap. Ground contact, damage-part and obstacle marking return to the same move's Conditions page.
- Java addons can [register Move Set conditions](MODULE_ADDON_API.md#move-set-conditions). Enable them per move and combine them with built-in conditions for server-side selection and Priority interruption. Saved choices survive addon removal. Entry 180.

- Open Conditions from a move to see its name above a paged, two-column editor. Priority mode, weight, cooldown and rest after the move are on the Timing tab. Conditions can check a wireless channel's power or rising edge, the previous move's hit, miss, interruption or completion, actual damage to a marked substructure, the core's motion or ground contact, and the number of uses in the current health phase. Existing moves keep their behavior. Enabled conditions must all pass, and a reaction move can also require a target. Entry 179.
- Choose a wireless channel on this core, the required signal and an optional previous move result. Set the result to No requirement to use the channel alongside any other enabled conditions. Condition labels use consistent alignment and spacing.
- Hit and Miss read confirmed outcomes from direct Flame, Melee, Pulse, Arrow, Gun, Mortar and Homing actions. In-flight attacks stay pending, and unresolved attacks stay unconfirmed. Completed and Interrupted follow the move timeline.
- Interrupt current move now sits beside Consecutive repeats in Timing. Any eligible Priority reaction move can use the existing interruption rules.
- In a move's Conditions editor, set up terrain obstacle detection by marking a face and setting the detection distance, width and height. The box follows the core and survives the loss of the marked block. A priority move with Interrupt current move enabled can take over from a weighted move or a later priority move when it detects terrain. Detection must clear before the same box can trigger another move. Entry 171.
- Damage detection in a move's Conditions editor defaults to Off. When enabled, it counts actual HP lost, including during other moves, and qualifies the move at 80 HP lost in the most recent 4 seconds with the default settings. A zero window keeps accumulating while the Move Set is active. A move can qualify without a living target, subject to applicable health phase and obstacle conditions. Priority moves with Interrupt current move enabled use the existing interruption order. Minimum move time sets the reaction's minimum duration. The Move Set shares one damage history, clears it when a damage-triggered move starts, and resumes tracking after that move and its cooldown end. Entry 177.
- Turn on Ignore conditions when selecting moves to bypass move conditions, including target, health phase, obstacle and damage checks. The condition controls, obstacle marking actions and conditional interruption are dimmed. Saved settings are kept, and accumulated damage and obstacle state clear. Priority, weight, cooldown, timing and action validity still apply. Entry 178.

#### Wireless Redstone and Programmable Pulses

- Marked faces on Wireless Redstone modules and Wireless Channels notify only the receiver on that face. This prevents an unrelated zero-strength update from cutting thrust on a Synaxis jet. Multiple marked faces still work together, shared faces use the highest signal strength, and All faces mode still updates all six neighbors.
- Rapid forward and backward mode clicks on the Wireless Channel and Sequence screens apply in order, even before the previous change appears.
- Editing a wireless channel keeps active signals on other channels running. Reapplying a setting with the same value leaves the signal state intact.
- Renaming a Signal Logic module or changing its group preserves its input edge history and any pulse already in progress.
- Programmable Pulse Sequence reset settings now use a channel number. Set 0 to disable reset. New bindings use the selected channel's mode. Existing bindings retain their input until the channel number is confirmed again. Manual revision 304.
- All five Wireless Channel modes use the “Channel:” prefix. The two module-output modes use their original labels, “Channel: sequence / internal” and “Channel: sequence / external TX”. Both take output from signal-producing modules, including Pulse Sequence. Manual revision 302.
- Wireless Redstone ramp endpoints and other redstone signal strength inputs display whole numbers. Scrolling adjusts strength one level at a time. Ramp, pulse, and buffer durations still show two decimal places.
- Removed the lighter strip behind the red and blue frequency slots and made the space above and below that row equal.
- Output buffer holds the last nonzero strength after output falls to zero. It defaults to 0 seconds, applies to Hold, Pulse, Ramp and inverted output at all destinations, and clears immediately on disable or lifecycle cleanup. In Ramp mode, a positive Release ramp duration takes over and lowers the current strength gradually to zero. A trigger during that fall resumes from the current strength. Entries 125 and 135.
- Create Redstone Link receivers read the strength already held on their frequency when registering, so a signal that was already on can trigger a pulse.

#### Contact Sensor

- Detect terrain, other Sable structures, players, mobs or projectiles using a marked box. Set its start distance, local X, Y and Z dimensions, and horizontal and vertical angles. It can hold output or send a timed pulse on first contact, including during a Move Set window. Its own connected parts and projectiles are excluded. Find it beside Target Sensor in the Add Module catalog. Entry 123.

#### Target Sensor

- Target Sensor groups Radius, Inner detection radius and Front end radius together.
- Distance output maps the current target's distance to redstone strength 1–15 on the marked face, internal channel or external frequency. Zero means no target. Configure the distances for full and minimum power. The Fixed mode remains the default, and sight memory uses the last visible position. Forward sensors also detect targets across short, wide cones on rotated parts. Entry 144.

#### Targeting and Facing

- With Line of Sight enabled, supported modules can keep a sighted target for 0–60 seconds behind cover, with a default of 0. Target Alignment and Move Sets can share a Target Sensor's selection and expiry. Target Sensors check the player's chest and shoulders, tracking lasers follow the upper chest, and weapons check visibility from the muzzle. Previews can read live targeting state. Entry 129.
- Target Alignment can exclude targets closer than a configurable inner radius of up to 31 blocks. The check applies to its own search, linked sensors and Move Set targets. Specified location uses a separate world mark, resumes after Command Wand orders and is remapped on blueprint placement. Entries 137 and 142.
- Auto Facing supports local left/right and up/down aim-origin offsets, with a default of 0 and a scroll step of 0.1 blocks. Vertical offset follows Vertical tracking. Collision check defaults to Off for new Auto Facing and Signal Turning modules. Existing settings are retained. Entry 127.
- Move Sets evaluate linked sensor producers first. Actions with the same start time follow the authored order, and delayed attacks use their original action and targeting state.

### Attack Modules

#### Attack Range, Targeting and Earthquake Wave

- Lasers, sword slashes, flamethrowers, earthquake waves, ground strikes, sphere blasts and directional pulls support up to 256 blocks of reach. Mortars, homing shots, mines deployed at a target, and target-centered earthquake waves can acquire targets up to 256 blocks away. Explosion and mine detection radii are separate settings. Entry 167.
- Newly added built-in attack modules with the shared Target type setting default to All. Grab and Movement Freeze default to Players and mobs. Target whitelists and faction filters still apply. Existing modules keep their saved target or their original default.
- Earthquake wave can reverse its travel. Rings close inward from the outer edge, and lines travel from the far end to the release point. Damage and visuals follow the reversed front, and horizontal push follows its direction. Area takes effect all at once. Launch height goes up to 32 blocks, defaults to 3, and scrolls in 0.25-block steps. Entry 156, manual revision 300.
- Enable Shield can block on a Laser to stop the beam, visuals and terrain cutting at a shield facing the attack. Shield wear follows the configured damage interval. The setting defaults to Off. Entry 149.

#### Melee

- Melee can break loaded terrain inside its attack box and sweep. Configure the module's own protected list, flying debris and item drops separately. Older modules without a terrain-breaking setting default to Off. Survival Heart Cores pay per block removed. Entry 124.
- Enable shield disabling to apply the vanilla five-second cooldown after a blocked melee hit, with an optional positional sound. At zero Extra knockback, Vanilla hurt knockback can be turned off. Positive Extra knockback applies both types and preserves the saved option for when Extra knockback returns to zero. Entries 132 and 133.

#### Sensor Mine

- Each activation deploys a batch of mines from a marked face onto loaded ground below. Choose Point, Line, Rectangle or Ring, with even or random spacing. Preview shows available sites. A batch can deploy up to 32 mines and a core can keep up to 64 active.
- Lifetime starts at deployment. Set the arming delay, detection radius and blast radius independently. Mines use faction and target lists, can pulse an internal wireless channel and can display an item or block sample. Terrain damage defaults to Off.
- New mines default to Arc toss with a 0.75-block detection radius. With the new defaults and the default Energy multiplier, a Survival Heart Core pays 21 Energy to deploy one mine. Existing mines retain their deployment method and radius.
- Choose Direct, Arc toss, or Effect then deploy. Triggering fixes the landing sites. The arc passes through the deploying build and leaves a customizable trail with thin smoke by default. Effect then deploy shows particles at the sites first. Both delayed modes have a deployment time, and skip sites that unload or lose support. Lifetime and arming delay start when mines land or appear. Older configurations without a saved method keep Direct.
- Release position adds At target's feet. On trigger, the batch centers on an eligible target and lands on loaded ground below. A target assigned by Move set or a command must still qualify. The marked face sets layout direction and the arc launch point. Landing sites stay fixed once selected. Existing configurations and Survival Heart Cores use Marked point. Manual revision 285.
- Line mode can rotate the layout around its deployment center from −180° to 180°. Preview and deployment use the same angle. Existing settings default to 0°. Manual revision 281.
- Ring can fill its interior with 1–32 mines per batch using uniform or random placement. Edge placement still uses spacing. Pending and airborne mines count toward the 64-per-core cap. Blast knockback is adjustable and defaults to 0. Manual revision 282.
- Added Release sound. Arc toss plays it at launch. Effect then deploy plays it at the first landing site before the effects start. It plays once per batch and defaults to a dispenser's empty click on new mines. Manual revision 291.
- Choose trigger and arming sounds separately. New mines play a stone pressure plate click together with an explosion sound on detonation by default. Custom blast particles can use Center, Disk, Ring or Upper hemisphere. The pattern and visual radius affect the animation. Each blast applies the chosen status effects at their configured levels and durations once per eligible target in range, including at zero blast damage. The usual Survival Heart Core effect restrictions apply. Manual revision 284.
- Vertical launch sets an approximate launch height on detonation independently of Blast knockback. It ranges from 0 to 32 blocks, defaults to 0, and scrolls in 0.25-block steps. Set Blast damage to 0 to make a single-use jump pad for eligible targets. Manual revision 300.
- A triggered mine can release a linked Persistent area damage effect. Overlapping fields from the same mine module share the sustained damage interval. Survival Heart Cores pay per accepted landing site on activation and pay separately for the linked field. Entry 152, manual revision 279.
- Preview shows red rings for the blast radii of up to three mines near the crosshair. Blast particles can use a separate range. All estimated landing points retain their pink markers. Yellow shows the detection radius in Single point mode and the layout in other modes. Manual revision 286.
- Preview displays the configured item at up to three landing points marked with blast rings. On new mines, the default Heavy Weighted Pressure Plate is about 0.3 blocks across. Existing mines keep their saved size. Manual revision 287.

#### Summoned Weapons and Projectiles

- Mortar, Sphere Blast, Sensor Mine and Hovering Homing Salvo can be used as attack templates. Target-position mortars and homing shots can use the weapon's selected target. Sphere charges hold their cast position, and weapon expiry clears its pending charge and homing shots. Each weapon can deploy one mine batch. The mines outlive their weapon and share the core's 64-mine cap. Manual revision 288.
- Deployed summoned mines and weapons waiting to deploy follow wireless channel renumbering. Deleting their output channel clears the output.
- A summoned mortar shell can create its linked Surface Field after the weapon expires. The field keeps its own duration.
- Summoned homing projectiles share the server limits for other projectiles. `maximumProjectilesPerCreature` defaults to 2048 per core, and `maximumProjectilesPerWorld` defaults to 8192 per dimension. A salvo waits until all its projectiles fit under both limits. Manual revision 289.
- Gun shots, mortar shells and standalone homing salvos settle Energy for projectiles that spawn. The core receives an Energy refund for projectiles rejected by the shared limits.
- Summoned mortar shells and homing shots are removed when their chunk stops tracking them, returning their shared capacity.
- Hovering projectiles acquire and track targets from a fixed hover point once charged. Spread targets prefers different eligible targets within a salvo, and matching hover positions can share line-of-sight checks.

### Function Modules

#### Light Source

- The Light Source function module casts colored light from a marked face as the structure moves. Each light has independent brightness and radius. Choose Steady, Flashing, or Color gradient and control activation with wireless channels or Move set. The flash period ranges from 0.10 to 60 seconds and defaults to 1 second.
- The light radius can reach 48 blocks, matching the distance at which players receive the light. The default radius is 8 blocks. Older clients connected to an updated server render up to 16 blocks. Entry 170.
- New Light Source modules default to brightness 15. The gradient editor button reads **+Add Color**.
- A gradient supports up to 12 colors with separate hold and transition times. Loop gradient returns to the first color. Turn it off to hold the last color until the trigger ends. Mob spawning uses world lighting. Manual revision 303.
- The gradient color list centers the slim reorder arrows and the grip to the left of each color.
- Gradient colors, order, and timings save automatically. Back saves the last valid change before returning.
- With Iris 1.8.14-beta.1, Light Source works with shader packs enabled or disabled. The client adds color to visible surfaces after the shader pack composites the scene. Manual revision 304.
- Fixed Light Source failing to illuminate blocks with shaders disabled in modpacks that enable stencil on the main render target. The depth copy now uses the same format as the main target.

#### Block Interaction

- Enable Use item and open the item slots to use dyes or block items. Dyes recolor supported Create: Lightworks lamps and the Laser Pointer bundled with Create Aeronautics. Block items place once per trigger using the marked face. Use item defaults to Off for empty-hand right-clicks on vanilla wooden doors, trapdoors, fence gates, buttons, and levers.
- The Use item control in the module panel now labels the supported items as “Block and Dye only.” The Russian manual covers stock, World placement and the server switch.
- All three core types have a 9 × 3 stock grid. Load or withdraw items in the grid. The read-only Use item slot above it shows the item the module will use. The module uses the first occupied slot from left to right, top to bottom, and moves on when it empties. Each successful placement spends one item. Dye consumption follows the target's rules.
- A Heart Core can keep using a sample saved in an older version until you load real stock. Adding stock switches the module to stock and saves the change. Once switched, an empty inventory skips the action. New modules use stock. Turning Use item off keeps the inventory contents. Entry 165, manual revision 306.
- Datapacks can add blocks with native dye right-click interactions to the `sablelife:block_interaction_dye_targets` block tag. Blueprints and copied configurations carry module settings and saved samples. Real stock saves with the original core. Held item support was introduced in entry 150, manual revision 275.
- In World mode, Block Interaction can place blocks in midair at Preview’s white cell. The placement cell is next to the reference block position on the marked side. Enlarging the interaction box does not add placement cells. Structure mode still needs a support block in the marked rigid body. Both modes follow native block placement rules and server permissions.
- The `allowBlockInteractionPlacement` switch under `[modules]` in `sablelife-server.toml` defaults to `true`. Setting it to `false` disables placement in World and Structure modes on all three core types. Dye and empty-hand interactions stay available. Stored blocks can still be withdrawn and are skipped when the module selects dye. Entry 166, manual revision 307.
- The interaction box has independent X, Y and Z side lengths from 1 to 30 blocks. Older cubic settings migrate to the same value on all three axes. Empty-hand mode uses the nearest supported block, and modules on the same core share a per-tick scan budget.

#### Part Damage Modifier

- New weak points default to Whole block and accept hits from any side of the marked block. Switch to Single face to reuse the marked side and optionally narrow it to a circle with a radius and offsets. Rectangle uses Melee's two-mark workflow to cover up to 32×32 blocks with aligned corner marks on the same part.
- Vanilla melee, direct projectiles and attacks with a precise block impact can activate weak point rules. Matching weak point rules take precedence over whole-body and part rules. Existing saves retain their selected weak point area. Entry 151, manual revision 278.

#### Visual Effects

- Honeycomb Shield opens from the center of a marked face, holds while triggered and closes afterward. Set its color, size and animation speed, and choose whether it follows the marked part or stays where it appeared. Entry 134.
- Shield Fracture follows the marked face's orientation. Cracks spread from the impact point, and shards tumble, scatter and fade.
- Wingtip trail adds thin fading lines at moving marked points. Configure local X, Y and Z offsets, width, opacity, view range and preset or custom RGB color. New trails default to 2 seconds and support up to 8 seconds. Refraction Ribbon remains the default style, and previously drawn segments keep their colors as they fade. Entry 141.

#### Arena Boundary and Entity Pass-Through

- Arena Boundary supports a world-axis-aligned Square in addition to Circle. Boundary checks, preview, inherited stages and summon placement follow the selected shape. The player warning radius stays separate. Entry 139.
- Entity Pass-Through allows players and mobs to pass through a marked substructure or the whole connected body while triggered. It supports always-on, signal and Move Set triggers. Structure physics and attack hitboxes retain their usual behavior. Entry 131.

### Core Settings, Protection and Factions

#### Terrain Collision and Floor Protection

- Foot marking reopens the marked area's editor. Going back shows that area in the list, and canceling a new mark returns to the list.
- The Foot Protection Area editor saves the name, dimensions and protection mode automatically. Preview shows the latest settings. Reopening the core returns to the same area's editor. Manual revision 317.

- Protect supporting floor now checks for landings during the same movement sweep used for collision breaking. For unusual feet, Core Settings lets you mark one or more protected foot zones that follow their respective parts. Entry 172.
- Mark a foot protection area with a single click, then name it and set its X, Y and Z dimensions in the editor. Existing areas keep their bounds. Entry 173.
- Each core supports up to 32 foot protection areas. Marked Substructure uses the actual collisions of the marked part. The X, Y and Z inputs are disabled in this mode, and the saved dimensions are available when switching back to a custom area. Terrain breaking uses the structure's actual scale, and floor protection can recognize landings from the preceding physics pose. Entry 174.
- Enable Complete Protection under Marked Substructure to skip all core collision terrain breaking caused by that part, including plant destruction. It works with Protect supporting floor off. Other parts follow the core's collision settings, and attack modules follow their own block breaking settings. Turning off Marked Substructure also clears Complete Protection. Entry 176.
- Collision terrain breaking can pause while a selected channel is powered and resume when it clears. Module terrain breaking follows each module's settings. Entry 175.
- Body collision breaking detects grass, flowers and other plants with no solid collision. An optional protection preset covers common plants. Server owners can use `allowSurvivalHeartCoreTerrainBreaking` to protect terrain from Survival Heart Core melee, lasers and blasts while their attacks remain usable. Entries 124 and 128.
- Releasing a multipart creature with Force Chunk Loading removes its loading tickets. Other creatures retain their own tickets.

#### Override and Factions

- Allow Override and the charge, duration and cooldown inputs are available below Detached limb cleanup on page 7 of Creative Heart Core settings. Turning Allow Override off disables those inputs and keeps the saved times. Manual revision 297.
- Aim the Override Tool at an active creature to check its status from up to 64 blocks away with a clear view. Hold Use within interaction range to charge. Moving, taking attack damage, releasing Use or leaving range interrupts charging. Charge, control and cooldown default to 5, 15 and 45 seconds. The controlled core uses the operator's faction when available. A bound Command Wand can designate attack targets during control. Entry 148.
- The Override Tool shows why a core cannot be overridden, including ownership, faction membership and the target whitelist. After enabling Allow Override, select one or more Protected modules on Core Settings page 7. An active trigger on any selected module prevents or interrupts charging. Entry 168.
- Creative Heart Core settings add Override output channel on page 7. A successful takeover sends one strength-15, one-second pulse to the chosen enabled wireless channel (1–65535) in either Sequence mode. The default, 0, disables the output. The operator hears a private warning once with 3 seconds left, and a low sound marks the end. Entry 148, manual revision 301.
- The Override HUD stays visible as your aim grazes the creature’s edge or crosses a narrow gap within a margin of up to 0.8 blocks. Preview still requires a clear line of sight. Charging requires aiming directly at a valid body block within interaction reach.
- The Override Tool sits lower and appears smaller in first person, leaving more of the view clear.
- Factions administrators create from the core's faction page display Created by Server. The creature joins the new faction, and the administrator can join separately in Details. Existing player factions retain their owners. Entry 169.
- Redstone Cores can configure an Owner username, player and mob target lists and Priority Targets, and bind or clear an existing faction they are permitted to use. Same-faction and directly allied structures are considered by faction targeting. Entries 146 and 147.
- Priority Targets accepts individual mob types or whole mods. Eligible listed mobs are preferred during automatic acquisition, with optional list-only targeting for Target Sensor and Target Alignment. Heart Cores can prioritize the attackers that removed the most HP over the last five seconds, with separate counterattack and cooldown durations. Entries 138 and 143.

#### Blueprint Factions and Placement

- Photomancy blueprints carry faction settings and direct allies. Players with permission can bind a local faction, create one or skip the binding. The destination world remembers confirmed mappings. Automated spawn jobs preserve placed, dormant cores while binding is pending, including across restarts. Arena spawns use the configured placement point, including offsets, for boundary checks. Entry 130.

#### Death Effects and Refueling

- Death instant adds Y offset (blocks) for playing its particles and sound above or below the center of the connected body. It ranges from −64 to 64 blocks and defaults to 0. Preview uses the offset, and Restore resets it. Vanish effects after the delay have their own settings. Entry 155, manual revision 297.
- Restore and Preview share a row on both death effects pages and align with the outer edges of Release and Back.
- Refuel uses tighter spacing between the bucket input, tank, dump button and bucket output. The output aligns with the item fuel input row, and the tank has evenly spaced graduations with equal top and bottom margins.
- The configuration guide describes item and fluid refueling separately. An empty item material list only disables item refueling. This documentation update applies to the existing configuration keys, module IDs, channel modes and save fields.
- Survival Heart Cores hold up to 40,000 mB of one fluid using containers or compatible pipes. Withdraw fluid with a bucket or confirm twice to dump it. Server owners can price fluids by ID or tag. Lava defaults to 60 Energy per bucket. Manual refueling accepts partial buckets, and Auto Refuel can convert one full bucket every eight ticks. Entry 136.

### Tools, Interface and Manual

#### Inspection, Blueprints and Handheld Tools

- Module previews are visible within 256 blocks of a valid marker or relevant limb. Remote previews still require access to the core.
- Use Search modules at the top of Module previews to filter by name as you type. Selected modules stay checked when hidden by the filter. Manual revision 298.
- The Wild Encounter Tool uses a thin 3D model in third person, matching the Command Wand's held length. Its first-person pose and inventory icon stay the same.
- The Override Tool and Command Wand have trident-length third-person models. The Command Wand retains its inventory art and first-person pose.
- Preview ahead and Test spawn ask you to retry while crafting-table protection is indexing. If surrounding unloaded chunks lack protection records, the message asks you to load those chunks first.
- New server configurations enable `allowCoreRemoteWithUnsupportedClaims`. Existing worlds keep their configured value, and supported integrations continue enforcing their claim permissions.

#### Commands and Performance

- `/sablelife help` uses separate colors for commands and parameters in chat, with descriptions in white.
- Run `/sablelife blueprint spawn <name> <true|false> [x y z]` as an administrator to place a blueprint at the surface or at exact coordinates, with optional activation. The command supports name completion. `/sablelife` and `/sablelife help` show command usage. Entries 121 and 122.
- Operators can use `/sablelife profile` to sample core tick costs and module activity for up to 60 seconds and locate the current, peak or last recorded positions of cores. Entry 140.

#### Data Copier and Item Display

- Data Copier accepts up to 2,000,000 bytes of compressed configuration data and checks that the data can be read back. Its tooltips show clipboard size. Clipboard storage deduplicates by originating account, with active quotas of 64 MiB per account and 2 GiB per world. Operators can check, archive and restore clips with `/sablelife clipboard`.
- Existing Photomancy blueprints restore Item Display models with their module settings and remapped marks. Large Item Display snapshots are sent in parts to compatible clients, and queued full refreshes restore displays after an interruption.

#### Interface and Manual

- Switching between Sable Life menus preserves the mouse cursor position.
- Fixed the Russian Sensor Mine Release sound label and restored the Complete Protection instructions to Core Troubleshooting.

- The dashboard's module search field matches the width and edges of Core settings. The Module Manager button's left edge aligns with Wireless Channel.
- The Add Module screen has a UI density control aligned with Functions, and Back aligns with Presets.
- The first three dashboard buttons are the same width on Heart and Survival Heart Cores. Release aligns on the left with module help. On Redstone Cores, Language and UI density sit next to Close.
- In the Manual, Language, UI density and Back match the columns and widths of Signals, Attacks and Functions respectively.
- Panel buttons center visible glyphs horizontally and vertically, including the Heart Core experience unit, the Blueprint Faction confirmation, and manual illustrations. Protected-block icons and the tank dump confirmation icon are centered in their controls.
- Russian localization is available, with the original translation by Bill-Fasber. The language picker fits the window, marks the current language and paginates longer lists. The Add Module catalog groups the All view by Signal, Attack and Function. Entry 126.
- Drafts in Move Sets, Target Alignment, Command Program and Sequence stay bound to their original fields or rows during selection changes.
- Current instructions consistently use Target Alignment and Heart Core. The channel rename help identifies the Enter key correctly. Target Sensor summaries, forward/backward alignment outputs and Linear Movement collision descriptions match their current behavior. Manual revision 280.

### Addon APIs and Preset Compatibility

- Java addons can register pages with toggles, integers and decimal fields for Heart, Survival Heart or Redstone Cores. Pages sort by ID after the built-in pages, starting at page 8 for a Heart Core. Each core saves values by page and field ID and keeps them when an addon is removed. Entry 158. [Addon API guide](MODULE_ADDON_API.md#core-settings-pages)
- Addon modules can read their core's registered settings. Addons can listen for server-side core deaths, read internal channels, contribute held module outputs, and pulse a loaded core in the same dimension. Entry 159. [Addon integration guide](MODULE_ADDON_API.md#internal-wireless-channels)
- Addon pages support localized descriptions and option pickers with stable saved IDs. Addons can read loaded core status, effective factions and existing Target Sensor selections, and check whether a known target passes shared targeting rules. Entry 160. [Core query API](MODULE_ADDON_API.md#core-status-and-target-queries)
- Addons can search for targets by radius, type and line of sight using existing core rules. Equal searches within a tick share a result. Server events report completed core activation, release and override success. Entry 161. [Target search](MODULE_ADDON_API.md#search-for-targets) · [Core events](MODULE_ADDON_API.md#other-core-lifecycle-notifications)
- The optional API Demo 1.0.1 addon adds a Heart Core settings page and one signal module to try target search, internal pulses, held signals and nearby lifecycle messages. It supports both 0.1.470 and 0.1.500. Entry 162. [Try the demo](MODULE_ADDON_API.md#try-the-01470-api-demo)
- Java addons can extend `OverrideToolItem` to share the built-in charge, takeover and feedback. They can keep the built-in HUD or use `CoreOverrideClientApi` to draw their own. Entry 148. [Override API guide](MODULE_ADDON_API.md#heart-core-override)
- Java addons can use `BodyCombatApi.beginMeleePhase` to submit a validated block contact or a world-space collision box. Each native damage phase shares one hit claim per Heart Core across its body and overlapping Entity Hitboxes. Addons control their own attack timing. Entry 145. [Melee integration guide](COMBAT_API.md#native-melee-phase)
- Saving, deleting, or reordering other personal presets preserves presets whose datapack or Java addon is missing. They appear again when their module definitions are available.

### Rendering and Mod Compatibility

- Fixed structure health bars disappearing while their names remained visible with shaders enabled. Bars and names now render in the same pass and still respect block occlusion.
- Fixed multiple structure health bars sometimes showing the same fill with Iris installed and shader packs disabled. Each bar now uses its own health fraction.
- LittleTiles recovery can finish pending native rebuilds and reuse cached geometry when restoring mesh buffers. It checks the installed rendering interfaces. Toolgun cleanup uses supported interfaces and can fall back to native Sable cleanup.
- Optional Epic Fight and Iron's Spells adapters check the native classes they use. Iron's Spells 3.16.4 is supported.
- Let it Walk! keeps attached leg segments during detached cleanup and includes them when recording structures for Arena respawns. Pending death cleanup survives chunk unloads and restarts. Compatible Photomancy blueprints can restore saved Redstone Receiver bindings when both the receiver and Walker core are included.
- Optional damage integrations support Epic Fight: Nightfall attacks and expanded Scorched Guns 2 weapon types. Native attack phases retain separate hits, and Body and Entity Hitbox contacts in Hybrid mode share one damage claim per phase. Validated Maimed Mobs compatibility excludes virtual hitboxes from crushing.
- Entity Hitboxes ignore attackerless wall impacts and block suffocation, while supported weapon damage follows the configured hit mode.

## 0.1.469 branch test build

### Heart Core Override

- The Override Tool uses new 16×16 pixel art and a vanilla-style item model with the same held length as the trident. Its third-person pose follows the trident, with a grip near the middle of the shaft and an upright blade face. In first person, the purple blade sits on the underside of the shaft.
- The Command Wand uses the same thin, trident-length model in third person and keeps its original first-person pose and red-and-purple inventory icon.
- Enable Allow Override in a Creative Heart Core's settings. Charge, control duration and cooldown default to 5, 15 and 45 seconds. Aim the Override Tool at the body or an attached part to check the status, then hold Use to charge. Releasing, taking attack damage, moving or leaving interaction range interrupts charging. The struck part emits one rising cue per second and a pulse on completion. After control ends, a single cooldown applies to the core for all players.
- Aim the Override Tool at an active, assembled creature to check its status from up to 64 blocks away in loaded terrain with a clear line of sight. When the target is available but out of interaction range, the HUD prompts you to move closer. Start and hold a charge within interaction range. Manual revision 299.
- An overridden core temporarily uses the operator's identifiable faction and its own targeting lists. When the operator has no unambiguous faction, the core treats the operator as friendly. Shift-right-click the core with a Command Wand to bind attack orders for the control window. Entry 148. [Java addon API](MODULE_ADDON_API.md#heart-core-override)

### Laser shield blocking

- Laser gains Shield can block. It defaults to Off for new and existing modules. When enabled, a shield raised toward an incoming beam stops that beam. Visual effects and terrain cutting end at the shield, protecting targets behind it. Shield wear follows vanilla rules at the configured damage interval. Entry 149, manual revision 273.

## Development history before 0.1.500

### Redstone Core target whitelist and factions

- Open Target Whitelist & Factions from Core settings. The Players and Mobs tabs let you exclude automatic targets for this core. The Priority Targets tab lets you prioritize mobs by type or mod. Faction filtering covers Sable Life structures in the same faction or in a directly allied faction. Use Players to exclude individual players.
- In Factions, assign a permitted existing public or private faction, or select None to clear it. The same choices resolve a pending blueprint faction for this core. These actions only set the current core’s affiliation. World faction management handles membership and alliances, and remembered blueprint mappings are managed separately. Entry 147, manual revision 272.

### Redstone Core Owner username

- Open Core settings from the Redstone Core dashboard to set or clear the Owner username. Target Sensor, Target Alignment, Auto Facing and Linear Movement can use that player when set to Owner. Placement and editing permissions are checked separately. Assembled Redstone Cores run directly. Entry 146, manual revision 271.

### Addon melee collision API

- Java addons can opt in through `BodyCombatApi.beginMeleePhase`. Each native damage stage shares one claim per Heart Core across structural blocks and overlapping Entity Hitboxes. Addons keep their own attack timing, damage calculations, and ordinary entity hits. They can supply a validated block contact or a world-space collision box. Entry 145. [Addon API guide](COMBAT_API.md#native-melee-phase)

### Target Sensor distance output

- Choose Fixed or Distance under Output mode. Distance uses the sensor’s current target to produce a signal from 1 to 15, with higher power for nearer targets and 0 when no target remains. Set the distances for full and minimum power, or enter 0 to use the corresponding detection boundary. With sight memory enabled, an obscured target’s signal uses its last visible position.
- The distance signal uses the marked face, internal channel, and external frequency. Fixed remains the default for new and existing modules. Switching back restores the saved fixed power and inversion settings. Entry 144, manual revision 270.

### Wingtip trail

- Distortion trail has a Wingtip trail style. Refraction ribbon remains the default, and existing modules keep their original effect.
- Use a separate module and face mark for each wingtip. Preview shows the emission point. Set each offset from −64 to 64 blocks along the marked part’s local X, Y, or Z axis. Each defaults to zero. Motion above the threshold leaves a thin white line. Existing sections stay in place and fade. Adjust line width, opacity, lifetime, and viewing range. Entry 141, manual revision 268.
- New Wingtip trails default to a lifetime of 2 seconds and can be set up to 8 seconds. The two styles keep separate lifetime settings. Existing settings are preserved. Manual revision 294.
- During fast movement or turns, the front of a Wingtip trail follows the mark shown in the current frame. Older segments fade in place.
- Wingtip trail supports preset and custom RGB colors under Trail color. White is the default. Color changes apply to new segments, and older segments fade with their original colors. Manual revision 296.

### Core performance diagnostics

- Operators and the server console can run `/sablelife profile start [seconds]` to sample briefly, for 15 seconds by default or any duration from 1 to 60 seconds. Use `/sablelife profile report cost` for core tick times or `/sablelife profile report activity` for recorded operation rates. `/sablelife profile stop` ends the sample early.
- Timing measures server-side core ticks. Activity tracks Target Sensor scans, Block Interaction searches and successful interactions, homing checks and deployments, and Move Set selection passes and starts.
- Reports show core names, dimensions, world coordinates, and peak tick locations. `/sablelife profile locate <core UUID>` resolves a loaded core's current position and displays the last recorded position for unloaded cores. The chat teleport button fills in a command to go two blocks above that position for the operator to review and run. The report stays in memory for the current server session. Entry 140.

### Survival Heart Core liquid fuel

- Refuel has a narrow 40,000 mB tank aligned with the container slots on the right. It holds one registered fluid at a time. The gauge has a mark every 5,000 mB and a longer mark every 10,000 mB. Put a filled container in the input slot marked with a lava bucket and collect the resulting container from the output slot, or right-click the tank with a filled container to add fluid directly. Left-click the tank with an empty bucket to withdraw 1,000 mB when it holds enough of a fluid that can be bucketed. The tank tooltip shows the right-click and left-click instructions on separate lines. Click the small dump icon below the tank to show a check mark. Click again to empty the tank if its contents still match the first click.
- Compatible pipes can insert fluid through the input-only NeoForge fluid capability. The tank contents save with the core in the world. Cores placed from blueprints start with an empty tank.
- Set the Energy value per 1,000 mB in `survivalTokens.fluidDepositValues` using fluid IDs or tags prefixed with `#`. The default `minecraft:lava=60` gives 60 Energy per bucket of lava. Manual Refuel quotes the amount that can be converted, including partial buckets, and settles it with the existing two-click confirmation.
- Auto Refuel can convert one full 1,000 mB portion of priced fluid at each eight-tick interval and also processes solid fuels. It leaves amounts below 1,000 mB and unpriced fluids in the tank. Entry 136.

### Target Alignment detection inner radius

- Set Detection inner radius from 0 to 31 blocks, below Radius. It defaults to 0, so there is no minimum distance. Target Alignment measures from the marked block and excludes targets closer than the inner radius from its own search, a linked Target Sensor, and Move Set. Preview shows the outer sphere and adds an inner sphere when the setting is above 0. Explicit Command Wand targets and destinations still bypass the distance limits and follow the module's trigger and line-of-sight settings. Entry 137, manual revision 265.

### Target Alignment specified location

- Target Source now offers Specified location. Keep the front mark and use the separate location button to mark a world block. The aim point is one block above it. The six directional outputs, vertical tracking, and line-of-sight setting still apply. Command Wand orders take priority, and alignment returns to the saved location when they end. Switching target sources keeps the location. Blueprint placement remaps it to the copy's new position and orientation. Entry 142, manual revision 269.

### Block Interaction range

- Set each X, Y, and Z side of the interaction box independently from 1 to 30 blocks in steps of 1. Each defaults to 1. An existing single side length is copied to all three axes. World and Structure modes each simulate one empty-hand right-click on the nearest supported block to the reference point. Supported targets are vanilla wooden doors and trapdoors, fence gates, buttons, and levers. Manual revision 266.

### Priority Targets

- Open Priority Targets under the core’s Target Whitelist & Factions screen. Both the priority list and the mob whitelist accept individual mob types or all mobs from a mod. Each list holds up to 256 entries. The passive and neutral groups remain available in the mob whitelist.
- Automatic targeting applies eligibility, whitelist, and faction rules first. Eligible priority mobs come first when acquiring a new target. When none qualify, ordinary selection continues. Adding priority entries leaves an existing valid lock in place.
- Lock only listed targets defaults to Off in Target Sensor and Target Alignment. Turn it on to select eligible mobs from the priority list only. Choose a target mode that can select mobs. An empty list yields no target. Target Alignment still accepts explicit Command Wand targets. Entry 138.

### Heart Core targeting priority

- Open the priority panel on page 2 of the core settings to choose one of the four existing strategies. Enable Prioritize Recent Damage to rank eligible attackers by the core HP they removed in the last five seconds. Hits landed by a summon count toward the summon. Equal damage falls back to the selected strategy.
- Set Counterattack duration and Cooldown duration independently from 1 to 30 seconds. Each defaults to 3 seconds. A hit opens a counterattack window. Targeting returns to the selected strategy during cooldown and can reconsider damage-priority locks. Later hits do not extend either window. The option defaults to Off on new and existing cores. Entry 143.

### Hovering homing projectiles

- After reaching its hover point and completing its charge, each projectile acquires automatic targets from that point. Tracking range continues to use the same fixed point. Spread targets prefers different eligible targets within a salvo. Explicit targets from Command Wand and Move Set follow their existing rules. Manual revision 267.

### Square arena boundary

- Set Arena shape to Circle or Square. A square aligns with the world's X and Z axes. Arena half-side measures from the marked center to an edge. Preview, boss boundary checks, inherited stages, summon placement, and summon returns use the selected shape. The player warning range remains a separate circle. Existing arenas retain Circle. Record the first-stage arena again after changing its shape if future respawns should use the new shape. Entry 139, manual revision 267.

### Stability fixes

- Fixed wireless channels missing a signal already held by a Create Redstone Link. A receiver samples the current strength of the matching frequency once when it registers. The first high reading can trigger a pulse, including on registration. Later signal changes propagate on Create’s usual wireless redstone timing.
- Fixed missing Let it Walk! legs on Arena respawn. Record Structure now includes leg segments still attached to the hull through Walker joints. Re-record the intact Walker if the existing Arena template is missing its legs.
- Fixed Let it Walk! walkers losing leg segments after natural spawning with Detached Limb Cleanup enabled. Cleanup checks the Walker joints and keeps segments still attached to the hull, including segments already queued for cleanup. Genuinely detached parts follow the core’s cleanup settings. Segments already removed can be restored from a complete blueprint or backup.
- After successfully placing a blueprint, a player receives one reminder if a Heart Core they can edit still needs a faction binding. Blueprints with a valid automatic faction mapping are ready to use.
- Added optional damage compatibility with Epic Fight: Nightfall. Native Pioneer, Broadblade, and Yamato melee attacks can hit living structures, and Yamato's Judgment Cut End preserves its timed damage pulses. Body and Entity Hitbox contacts with the same Heart Core count as one hit per phase. The melee and Judgment Cut End hooks are enabled independently after their interfaces pass validation. Nightfall 3.4.0's effects configuration can still interrupt Judgment Cut End casts on dedicated servers.
- Fixed Maimed Mobs structure crushing instantly killing a Heart Core through its Entity Hitbox. When the compatibility check passes, Maimed Mobs skips virtual hitboxes and still crushes ordinary mobs.
- Entity hitboxes ignore attackerless wall impacts and block suffocation so incidental overlap cannot drain the core's health. Weapon damage follows the configured Body, Entity Hitbox, or Hybrid mode.
- Expanded Scorched Guns 2 damage compatibility covers projectile types, ricochets, electrical arcs, shrapnel, beams, gun melee, explosions, and turrets. Living structures resolve damage according to their Body, Entity Hitbox, or Hybrid mode. Hybrid counts each hit once and preserves separate projectiles and native damage phases. The adapters are based on Unofficial Port 1.1.6.1 and Neoforged 1.5. Each damage hook checks its native interface before enabling on newer versions.
- Collision check defaults to Off for new Signal Turning modules, matching Auto Facing. Existing modules use their saved setting. Legacy modules with no saved value use On.
- With Photomancy 1.0.1, Let it Walk! Redstone Control 1.2.0 and later can use this compatibility bridge when the Receiver passes the startup binding-data check. Redstone Receivers placed by the blueprint tool reconnect to the Walker cores placed with them and retain their wireless frequencies. Existing blueprints can restore links when both the Receiver and its target core were saved. If the target was left out, bind the Receiver again after placement.
- Let it Walk! 1.0.0 Connector and Create-powered Walkers share the existing leg damage routing, hit deduplication, and hull-death cleanup. Version 0.1.5 is still supported.
- Fixed deactivation for multipart creatures with Force Chunk Loading enabled. Both the core screen and the Creative Release Tool now clear the creature's loading tickets while preserving tickets owned by other creatures.
- The Survival Heart Core tank can be emptied once the confirmation check mark is visible. A change to the tank contents requires a fresh confirmation.
- Circular and square arenas check the configured blueprint spawn point, including offsets. Rotated blueprints still align to that point when using Bottom Center.
- A blueprint awaiting faction binding can retain its placed, dormant core during an automated spawn or respawn. Binding or skipping lets the same core finish activation, including after a restart.
- With Lock only listed targets enabled on a Redstone Core, an empty list prompts the player to add Priority Targets under Core settings > Target Whitelist & Factions. Manual revision 290.
- Forward Target Sensors detect targets throughout short, wide cones, including when rotated. Linked Target Alignment and Move Sets can use the same target.
- Automatic hovering projectiles reuse deployment sight checks for matching hover positions. The configured projectile count still applies.
- Block Interaction modules on the same core share a per-tick scan budget and queue pending interactions. Each interaction checks for the nearest supported block when it runs.

## 0.1.458

- **Blueprint factions on first placement**. The pending entry shows the source faction's name. When there is no usable local faction, the setup opens on the Create tab with the source settings filled in. Players can confirm creation and binding or skip the faction. Manual revision 264.

- **Wireless Redstone release ramp**. Set Release ramp duration in Ramp mode to lower the current output gradually to zero when the trigger ends. A trigger during the fall continues toward the configured end strength from the current output. A fresh trigger starts from the configured start. It defaults to 0 seconds, which keeps the original Output buffer behavior. A positive duration takes over release in Ramp mode and retains the saved buffer setting. Entry 135, manual revision 263.

## 0.1.457

- **Honeycomb Shield**. Whole hexagonal tiles appear outward from the center of the marked face, forming a flat, roughly circular honeycomb. The shield holds while triggered and closes inward when the trigger stops. Increasing size adds tiles. Hexagon sides are normally 0.5 world blocks and gradually grow above size 3. Set its color and choose whether it follows the marked part or stays at its release position. Pattern animation speed controls both opening and closing. Preview duration applies to the manual preview. Entry 134, manual revision 262.

## 0.1.456

Adds four features to 0.1.452, entries 130–133. See the [release notes](releases/0.1.456_EN.md).

- **Melee knockback control**. At zero Extra knockback, you can turn off Vanilla hurt knockback to deal melee damage without knockback from the module. A positive Extra knockback value applies both kinds of knockback. Returning to zero restores the saved setting. Vanilla hurt knockback is checked by default and applies the small vanilla hurt knockback. Manual revision 259.

- **Melee shield disabling**. Melee can apply the vanilla five-second shield cooldown when a player blocks the hit. An optional shield-break sound plays at the defender for nearby players when the shield is disabled. The defender hears the vanilla cue. The setting defaults to Off for existing Melee modules.

- **Entity Pass-Through test build**. This Function module lets players and mobs pass through one marked substructure or the whole connected creature while triggered. It supports always-on, signal and Move Set triggers. Structure physics and attack hitboxes retain their usual behavior.

- **0.1.452-review.4** updates LittleTiles client mesh recovery. It lets pending rebuilds finish and reuses cached model geometry when restoring vertex buffers.

- **Blueprint faction mapping**. Photomancy blueprints carry faction settings and direct ally references. After placing a blueprint in another world, use the core’s faction tab to bind a local faction, create one, or skip the assignment. Confirmed player mappings are saved in the destination world, and local factions confirm alliances. [Candidate notes](releases/0.1.452_EN.md)

- The **0.1.452 review candidates** improve recovery and compatibility. `review.1` retains saved blueprint jobs when quotas decrease and releases ownership after confirming permanent removal. `review.2` fixes Move Set ordering and target inheritance, weapon previews, concurrent large Item Displays, editor drafts and Data Copier archive restore. `review.3` keeps pending cleanup for Let it Walk leg segments when their chunks unload. [Local candidate notes](releases/0.1.452_EN.md)

- **0.1.452 stability pass**: Weapons check visibility at the muzzle, previews read existing state and inherited targets keep the original expiry. Compatible clients receive large Item Display snapshots in parts and original models stay in saves. The Data Copier verifies saved data, applies a 64 MiB account quota and supports operator status, archive and restore commands. Optional integration contracts and editor draft handling were tightened. [Local candidate notes](releases/0.1.452_EN.md)

- Target Sensors check a player’s chest and shoulders from the marking. Tracking lasers aim at the upper chest and adjust for stance. Target Alignment and Move Set can use a linked Target Sensor. With Line of Sight enabled, sensors, alignment, move conditions, and independently aimed weapons can retain the last visible target for 0–60 seconds, defaulting to zero. A linked Target Sensor supplies its own timer.

- When Photomancy places a blueprint, the Heart Core loads its modules and marks first and then restores each Item Display’s original model automatically. The tool and command both accept existing .nbt files.

- Sable Life logs the exception type and full stack trace when the official Photomancy command fails to load a blueprint file.

- Data Copiers can copy and paste core configurations with nested model items, including grouped models from Yuushya Modelling.

- Data Copier clipboards live in `data/sablelife_clipboards` in the world save. Inventory sync carries references and usage. Identical clipboards from the same originating account share a file. The active world quota is 2 GiB. Existing disk references keep working, and legacy item-stored clipboards can be copied again.

- The server setting `allowSurvivalHeartCoreTerrainBreaking` defaults to On. Off disables terrain damage from Survival Heart Core melee, lasers, and blasts while preserving attacks and module settings.

- The Data Copier now accepts up to 2,000,000 bytes of compressed configuration, up from 1,000,000, to accommodate larger item data in modules such as Item Display. The item tooltip shows the stored size and the limit, starting at zero when empty. The size-limit message also shows the limit.

- **0.1.450 Melee breaking controls**: Grouped at the end of properties; independent flying-debris and block-drop switches, plus inventory samples for the protected list. Existing drop preferences migrate compatibly.
- Optional integrations check dependency versions and the interfaces they use. LittleTiles, weapon add-ons, Walker, claim protection and Toolgun accept compatible newer releases. Epic Fight and Iron’s Spells also verify native class bytecode. Iron’s Spells 3.16.4 is supported.

- Auto Facing adds decimal local left/right and up/down aim-origin offsets in blocks, defaulting to 0, with positive values for left/up and a 0.1-block wheel step. Vertical offset follows Vertical tracking. Collision check defaults Off for new modules while saved values, marks and sensor bindings remain intact. Wireless Redstone Output buffer now scrolls by 1 second while retaining typed decimal precision. Manual253.

- Fixed Contact Sensor appearing at the end of the Add catalog. The All list groups purple signals, red weapons and yellow functions; contact detection sits beside Target Sensor with the same order in filtered categories. Personal presets retain their custom order. This changes only client catalog presentation, preserving capability bits, saves and execution order.

- Russian localization from Bill-Fasber (PR #5), with maintainer terminology corrections and translations for current modules/settings. The language picker discovers available translations, marks the active language, fits the window and paginates long lists. Russian keys, formatting and manual references join the existing validators. Manual250.

- Core Remote now defaults allowCoreRemoteWithUnsupportedClaims to true for new configurations. Existing true/false values remain unchanged; use false to reject unavailable claim integrations. Supported claim permissions, failed checks and other core access rules are unchanged. Manual249.

- Wireless redstone adds Output buffer, Off at 0 seconds. Final output retains its last nonzero strength after falling to zero; short gaps can merge. Works with Hold, Pulse, Ramp and inverted output at all destinations. Disable/lifecycle cleanup clears buffers; old data retains its behavior. Manual 248.

- Melee terrain breaking now has an independent protected list per module. An empty list permits breakable terrain. Enabled 445 modules copy their previous core list once, then save it independently; edits do not change the core or other melee lists. Manual revision 247.

- Core collision breaking now detects outline-only decorations such as grass and flowers, without treating them as solid support. The optional surface protection preset adds common plants and flower/sapling/leaf tags; applying it merges entries while old custom lists remain unchanged.
- Melee gains Break blocks, Off by default: clears loaded terrain in its attack box and sweep, using independent protections and drop settings independently of body collision breaking, delay and floor protection. Other Sable structures remain intact; Survival cores pay the melee rate per successfully removed block. Older modules stay Off. Manual revision 246.

- Removed Let it Walk relationship notes from the in-game manual at the author's request. Verified cleanup behavior and independent damage ownership remain unchanged. Manual revision 245.

- Fixed Let it Walk! 0.1.5 leg segments remaining after the main creature dies. Death jobs remember the Walker's exact segment IDs and remove them in bounded batches after the main body. Attached independent cores are retired too; defeating a foot core alone does not remove the main body. Normal release preserves legs, and a foot reclaimed under a new creature ID during the delay is protected. Pending attachment cleanup survives world saves and restarts.

- Added the independent Contact Sensor: check terrain, other Sable structures, players, mobs and projectiles; configure Start distance, local XYZ size and angles. Supports Move Set windows, Hold and timed contact pulses, excluding own connected parts and projectiles. Bilingual manual revision 243.

- Added an independent administrator blueprint command: `/sablelife blueprint spawn <name> <true|false> [x y z]`, with name completion, default surface placement and optional exact coordinates. Its queue and failure cleanup are separate from module and Arena records.
- Added `/sablelife help`; bare `/sablelife` also lists every command and its concise purpose. Both manuals document the command workflow. Manual revision 242.

Current source version: `0.1.452`.
- Historical 0.1.440 release preparation includes MIT/template licenses and source dependency lockfiles. At that time, production classes and gameplay resources matched the original 440 test build. Public materials include performance reports; detailed functional evidence stays local.

- Propulsion adds marked-face or fixed world direction selection. Choose North, South, East, West, Up or Down and apply angle offsets. Existing modules retain marked-face behavior. The force point follows the mark, and speed control and both previews use the same direction. Manual revision 240.
- The Inspection Tool uses the authored 16×16 purple inspection-ring texture with the ordinary handheld item model.
- The Inspection Tool can be crafted with one spyglass and one redstone dust, shapeless. Obtaining a spyglass unlocks the recipe book entry. Both manuals explain crafting, binding and persistent previews. Manual revision 241.
- The 0.1.440 crafting release is retained. Earlier 439 world-direction and 438 damping-editor test builds are retained.

[中文版](UPDATE_0.1.320_TO_CURRENT.md)

Categorized changes since 0.1.403-fix1: [0.1.403-fix1 → 0.1.440](releases/0.1.440_EN.md).

Included in 0.1.403-fix1: Gyroscope now uses cyan/orange arrows and a green tilt-boundary wireframe through the shared solid-line renderer. Focused native and vanilla/five-shader checks passed; this does not increment the independent feature count.

## Current source changes


- Motion Damping uses a compact single-page editor for all six directions, with smaller number fields and one confirmation button per row. Three-decimal precision, wheel controls and server validation are retained.

Previous published build: `0.1.440`, including the compact damping editor, world-direction propulsion and Inspection Tool recipe.

- Wireless Channels and Wireless Redstone modules default to 16 newly authored output faces each. The world/server setting maximumRedstoneOutputFaces supports 1–64. Editors display the server limit; marking start and confirmation enforce it. Existing saved faces up to 64 remain readable, operational and editable. Only additions are limited. Manual revision 239.
- Added independent Propulsion and Motion Damping modules for all three cores, with per-core configuration switches and Move Set support. Propulsion applies a marked-point impulse or sustained thrust with optional directional speed control. Damping applies center-of-mass braking in six world/local directions. Both can run together; runtime state is not saved and existing motion settings are retained. Manual revision 238.

- Included an isolated, optional client adapter for LittleTiles mesh recovery. It activates only for verified dependency versions and interfaces, and makes bounded native rebuild requests for confirmed mesh losses on Sable structures. It does not scan the world or change saved data. The `littleTilesMeshRecovery` option in the client's `config/sablelife-client.toml` defaults to On. The built-in adapter skips itself if the earlier standalone recovery addon is installed; remove that addon after upgrading.
- Fixed Arrow Launcher entity collision queries against Sable structures. Both world-space and plot-space endpoints are converted to world coordinates before applying the arrow's width, avoiding oversized queries that could skip a mob in front of a structure. Wide-arrow collisions, block impacts and existing save formats are retained. This is independent of LittleTiles mesh recovery.
- The earlier standalone LittleTiles mesh recovery client test addon `1.0.0-test1` restores bounded native rebuild requests after an existing mesh is discarded as invalid or a nonempty mesh upload fails on a Sable structure. That addon leaves the older main JAR, saved data and server logic unchanged. New builds include the optional recovery adapter; the original combat scene still needs continued observation. Instructions.
- A removable LittleTiles rendering diagnostic client addon 1.0.0 is provided separately. It can capture one host block's cache state and manually request a Sable section rebuild or a LittleTiles mesh rebuild. Main-mod rendering and save logic are unchanged; this is not a confirmed fix for invisibility. Instructions.
- Added world/server option allowCoreRemoteWithUnsupportedClaims, default Off. It allows Core Remote and remote inspection access when a claim integration is unavailable. Supported claim permission checks and other core access checks remain enforced. Denials identify the mod IDs and setting. Existing configs retain protected access. Manual revision 237.
- Core Remote denial messages distinguish binding reach, game mode and editing permissions, world protection, unsupported claim mods or AeroClaims APIs, and denied or failed claim checks. Default authorization rules are unchanged, making it possible to identify why a Creative player cannot access a Survival Heart Core.
- Auto facing can select a Target sensor on the same core by module name and number. It follows the target selected within that sensor's detection area and sight settings, using core target priority, and stops turning when the sensor loses its target. Bindings survive saves, blueprints, full configuration copies, renaming and reordering. Existing modules keep Self targeting by default. Manual revision 236.
- Signal turning can run alongside the Gyroscope with Turn during gyro recovery enabled. This works with both directional signals and random horizontal turns. Existing saves default to Off. Manual revision 234.
- Signal turning adds a Random horizontal turn mode. Each trigger or Move Set action picks one angle, from −90° to 90° by default. Random mode hides the six directional inputs and keeps their channel settings for when you switch back. Manual revision 233.

## Local test build 0.1.425

This build uses multiplayer protocol 50 and manual revision 236. It includes the changes below and those from the previous 0.1.425 test build.

- Wireless Redstone raises the output face limit from 8 to 64 per module. All faces share the module settings. Face 1 uses the original Mark and Preview buttons at the bottom. Add faces 2 and up in the properties, with each face's Remark, Preview, and Remove controls available through the property pages. Previews show face numbers, and existing marks keep their numbers.
- Radial blur also works when facing away from the source. It uses the center of the screen and transitions smoothly as the player turns. Distance falloff still applies. Manual revision 231.
- The default module limit per core is now 256, configurable from 16 to 1024. Existing config values and saved modules are preserved. An inline config note explains that cores with more modules may take longer to load, including from blueprints. Large dashboards sync details for the selected module, and the Data Copier compresses large configurations. Manual revision 230.
- Arena battle timer reminders can appear as screen titles or chat messages. Players receive them within the configured range in the same dimension. Existing arenas default to titles. Manual revision 228.

## Previous 0.1.425 test build

This build uses multiplayer protocol 50 and manual revision 227. It includes items 106–112 below, covering Survival Heart Core auto-refueling, multi-stage arena fights and timers, Let it Walk! leg damage compatibility, and separate modifiers for general, melee, and direct projectile damage.

- Arena Boundary initializes its respawn and defeat announcements as text. Both fields stay consistent when modules are copied, saved, or reloaded, and existing announcements continue to work.
- Structure cleanup falls back to native Sable removal if the Toolgun 0.3.6 interface is unavailable. Failed death cleanup jobs retain their pending records and retry after 100 ticks.
- Java addon linkage errors during startup, ticking, and shutdown are isolated to the affected module. Its saved settings remain available, and other modules and cores keep running.
- The packaged JAR cleared all nine parts of the affected blueprint on death and successfully respawned it in the arena. The replacement structure and its wireless signal still worked after saving and reopening the world. The cleanup timeout in the combined tests came from the dragon blueprint test removing shared chunk tickets. After correcting ticket ownership in the test, the affected case passed both reruns. The final run passed all 47 checks. A separate cleanup retry test timed out on the first run and passed on rerun.

This build also includes the **0.1.425-breaching-test** fix for missed damage when TaCZ bullets hit non-core blocks on a living structure with Tactical Breaching installed. Sable Life applies the bullet's damage at impact when Tactical Breaching cancels a valid structure hit. Tactical Breaching still handles block destruction and penetration. In Hybrid mode, each bullet damages the same creature only once across both hit paths.

- The test JAR passed 11 GameTests in each of the four combinations of TaCZ `1.1.8-hotfix-r7` and `1.2.0` with Tactical Breaching `1.0.5` and `1.0.7`. The tests covered structure hits, penetration and block destruction, single and overlapping Entity Hitboxes, and Hybrid mode.
- TaCZ alone and a simulated unsupported Tactical Breaching version passed 11 tests each. With TaCZ absent, 67 Entity Hitbox regression tests passed. The integration skips its hook if a dependency is missing, the version is unsupported, or the hook signature has changed.

**Interface and preview changes**

- Shortened the natural spawn announcement placeholder so it fits in smaller windows.
- The particle picker includes seven new tintable particles (item 105). Attraction's Capture length adjusts by one block per scroll step.
- Removed the long action-bar instructions from Wireless Redstone, Target Sensor, Signal Turning and Auto Facing previews. Attraction shows a short legend for the capture area, pull destination and stopping distance. All five previews passed in-game checks in English and Simplified Chinese. All 16 related server GameTests passed.
- Part Break can preview the watched Sable part and the blocks to break together. Cyan outlines the entire watched part, and pale yellow marks the blocks to break. Hover over Preview for the legend. The watched part can also be previewed on its own. Damage Accumulation Trigger shows a Preview button in Marked part mode and outlines the entire watched Sable part in cyan.
- Refined the exclamation mark, question mark, lightning bolt and fault spark textures. The exclamation mark's stem matches the width of its dot and follows the same lower curve. The exclamation and question marks have symmetrical dots with transparency along the edges.

## Recent feature follow-ups

Servers can enable Message Display on Survival Heart Cores. It defaults to off. When enabled, chat, titles and action bar messages reach players within the configured radius in the same dimension. Server-wide broadcast is exclusive to ordinary Heart Cores. Each core type can now disable Java addon and Datapack modules by ID, and existing server-wide exclusions still apply. Manual revision 220.

After a multi-part blueprint spawns, the core gives joints five ticks to reconnect before marking modules as permanently detached or processing detached limb loot and cleanup.

Blueprint modules, natural spawning and Arena respawns wait for placement, connections, marks and Linear Movement destinations to be ready before activating a core. Mark a new Arena center after loading a blueprint. Arena respawns use the recorded center.

The original **0.1.404 build (protocol 48, manual revision 200)** added custom modules and mob-type targeting exclusions and fixed potion effects and repeated contact damage on entity hitboxes. See the [0.1.404 release notes](releases/0.1.404_EN.md).

Datapack modules support up to eight numeric options each. Definitions still use `format: 1`, and existing saved settings carry over. See the [Datapack module guide](DATAPACK_MODULES.md).

The Wireless Redstone ramp arrow is centered horizontally and vertically between the start and end strength fields.

New Wireless Channels are enabled when added. Existing channels keep their saved settings.

Fixed a disconnect when marking the watched part in Part Break and Damage Accumulation. Both modules can track actual health lost on a marked part, then break blocks or emit a signal when the threshold is reached.

Heart Core and Survival Heart Core can customize the particles at a structure hit, with a shared particle count and adjustable spread. Existing cores default to the original dark hearts.

After a tracking laser starts firing, losing its target holds the beam's last direction for the rest of the burst. The beam can still hit targets in its path.

Persistent Area Damage can detonate once after a delay. The blast uses the existing circular or rectangular footprint and supports optional terrain destruction, particles, and sound. Repeated impacts that refresh the same area leave its blast timer alone.

Removed two unused core textures, shared the block geometry between the Heart Core and Redstone Core, and let the vanilla atlas load the Redstone Core crystal.

Gun, Arrow Launcher, Mortar and Hovering Homing Salvo can switch between particles and a tracer with configurable color, length and width. Homing tracers appear after launch. Existing modules keep their particle settings. The current source uses multiplayer protocol 50.

The local test build adds damage compatibility for Create: Gunsmithing 1.4.9 with NTGL 3.2.0. Projectiles, rockets, grenades and melee can damage the structure itself. Entity Hitbox and Hybrid modes settle each impact once. The integration checks dependency versions and hook signatures before enabling.

Source follow-up **0.1.403 / protocol 46 / manual 197** adds six world-space Visual Effects patterns and symbols. Color, size, lifetime, animation speed, placement and following are configurable. This is feature addition 83. See visual pattern verification.

Included in fix7: large receiver mob navigation, sight and attraction distance now use the nearby receiver volume. Four zombies attacked four outer faces successfully; eight new native scenarios and 43 existing regressions passed. See verification.

**fix5 includes** Survival Heart Core target aiming, large-hitbox query fixes, Arena respawn names, review fixes and the natural-spawn workbench notice. See package notes.

fix6 additionally fixes shader-enabled health-bar names and removes the aqua announcement example. All 24 visual checks across five shader packs and three vanilla graphics modes passed. See package notes.

The current source contains **120 independent feature additions** since 320, giving version **0.1.440**. The original **0.1.404** release covers the first 85.

## Already present in 320

- Module references, groups and channel management, including navigation to referenced modules and individual Move Set actions, with warnings before deleting referenced entries.
- Collapsible module groups, search, and group preservation when copying or using presets.
- Channel inspection showing contributors, receivers, consumers and signal waveforms.
- Particle density for Persistent Area Damage; setting it to zero hides the visual effect while retaining damage.

## 120 independent additions after 320

1. Per-core player name whitelist, supporting offline names, case-insensitive matching and the All target category.
2. Per-core target priority.
3. Owner binding for following, facing, navigation, sensing, owner protection and kill attribution.
4. Server-wide factions, one faction per creature, and same-faction friendly-fire settings.
5. An administrator master switch allowing ordinary Heart Cores to be edited in Survival mode.
6. A separate Survival Heart Core with its own Survival settings and crafting recipe.
7. An Energy Refuel screen with accepted materials, value previews and confirmation before conversion.
8. A server-configurable Energy value list for multiple materials and their storage blocks.
9. Retention of purchased health, with activation charging only for the missing health that needs to be restored.
10. Energy costs based on the amount of health actually regenerated.
11. Activation using the remaining funded health when Energy is insufficient, and automatic deactivation when health reaches zero.
12. A single-use Energy transfer record on the core item to prevent copied balances from being claimed repeatedly.
13. Resetting Energy and funded health in blueprint copies to prevent duplication of stored resources.
14. Live module Energy estimates and formula tooltips.
15. Administrator-configurable Energy rates for individual modules.
16. Server-side Energy charging for attack and powerful control modules.
17. Survival Core part damage reduction charged by reduction percentage and active duration.
18. Move Set selection that can ignore target and health conditions.
19. Move Set support for Redstone Cores.
20. Safe Linear Movement support for Redstone Cores.
21. Entity Hitbox modules with configurable dimensions, offsets and marked body parts.
22. Hybrid structure/entity damage entry points, shared creature health and deduplication of identifiable repeated hits.
23. A server setting for the maximum number of simultaneously active entity hitboxes per creature.
24. Selection of the nearest valid hitbox when mobs retaliate after being hurt.
25. An optional hitbox setting that attracts hostile mobs and mobs with retaliation AI.
26. Deactivation tools that can operate through applicable entity hitboxes.
27. Craftable Survival Release Tool for releasing Survival Heart Cores.
28. A Block Interaction module with single-use and repeated right-click behavior.
29. World and marked-structure interaction modes, with interaction area and position controls.
30. A continuous laser visual that follows moving parts and supports custom colors.
31. A vertical laser sweep angle that can be combined with horizontal sweeping.
32. An option to keep custom projectile items facing the camera.
33. A Fan pattern for Flamethrower, with an adjustable opening angle and end thickness.
34. Directional Attraction areas.
35. A stable intake movement mode for Attraction.
36. Adjustable screen-shake frequency.
37. Continuous outline previews for marks and entity hitboxes.
38. Diagonal stripe previews on marked Wireless Redstone faces.
39. A self-death signal and external pulses that can continue after the original body disappears.
40. Three player-mining modes: Prohibited, Always Allowed and After Death Only.
41. A switch controlling block drops when players mine a creature.
42. Automatic cleanup of ordinary detached limbs, with a configurable delay.
43. Cleanup of ownership, loading records and queued work when an external system permanently deletes a structure.
44. Administrator commands for scanning and cleaning up identifiable world remnants.
45. A Blueprint Spawner module with core validation.
46. Fixed-world-point and follow-mark blueprint spawning modes.
47. Blueprint placement origin, start distance, XYZ offsets and rotation controls.
48. Blueprint selection retained across deactivation.
49. Actual blueprint model projection previews.
50. A server-configurable size limit for blueprint projections.
51. A natural-spawning management tool with per-blueprint rules.
52. Optional core activation during natural spawning, including support for ordinary structures without a core.
53. A searchable two-panel biome selector and an Overworld biome group that excludes ocean types; oceans can be added separately.
54. Surface placement and ground clearance for naturally spawned blueprints.
55. Open-sky requirements, blueprint-bounds clearance checks and optional obstacle removal, later expanded to cover obstacles throughout the full bounds.
56. Faction selection for natural spawning and a hidden Wilds faction.
57. Copying natural-spawning rules between blueprints.
58. Multiple tracked objects per rule, population limits, and per-object lifetime and no-player cleanup records.
59. The current tracked population shown beside each blueprint in the natural-spawning list.
60. Clearing all currently tracked objects for a blueprint, backed by a persistent cleanup queue.
61. Release After Spawning, which removes new objects from rule counts and cleanup management.
62. Public and private factions.
63. UUID-based invitations, acceptance and member management; players may join multiple factions.
64. Multiple mutual alliances, without automatic alliance inheritance; allied friendly fire requires agreement from both sides.
65. Automatic natural spawning around Creative players, while still excluding Spectators.
66. Obstacle and raised-terrain removal within the full blueprint bounds, while protecting unbreakable blocks, containers and other protected blocks.
67. Separate server limits for naturally spawned blueprint blocks, parts, data size, footprint dimensions, placement searches and obstacle removal.
68. A per-blueprint Spawn Density panel controlling successful-spawn cooldown, failed-search retry, candidate positions per search and automatic spawn distances. Settings are saved with the world rules and applied at runtime.
69. Per-blueprint server-wide spawn announcements, sent after successful spawning. Empty text disables them. Test spawns and released objects are supported, and announcements survive world restarts.
70. A radial blur pattern in Visual Effects, centered on the actual emitter's screen projection, with strength, duration and a clear center radius. The existing ring effect remains the default.
71. Optional actual spawn coordinates appended to announcements. This is saved per rule and disabled and deselected when the announcement is empty.
72. Local X/Y/Z model rotation for custom Arrow Launcher, Gun and Mortar projectiles, following flight orientation and retained through synchronization and saving.
73. A marked-point Health Bar module that follows its part and faces the viewer, with a soft-edged red health fill, adjustable width, height and start distance, preview support and lifecycle cleanup.
74. Rectangle and rounded-end Health Bar styles with a thin gray-purple inventory-colored border.
75. Health Bar visibility set to Always or After Taking Damage, with an adjustable hide delay measured from the last actual health loss.
76. An independent visible distance for each Health Bar module: 64 blocks by default, adjustable from 1 to 256, with immediate hiding and restoration based on distance from the bar's center.
77. Workbench protection for natural spawning: a default horizontal radius of 64 blocks, checked against the entire blueprint footprint at all heights. A persistent chunk index is built in batches; block changes update the cache directly, unknown areas wait, and administrators can change or disable the radius.
78. Independent horizontal and vertical laser sweep speeds in degrees per second. Each speed appears when its corresponding angle is nonzero. Auto retains the old timing behavior, and continuous beams interpolate smoothly between frames.
79. Adjustable spacing for selected extra particles along a laser beam, with bounded sampling and a shared visual budget.
80. A server-configurable faction creation limit per player: default 1, with 0 meaning unlimited and permission level 2+ exempt. This is separate from joining multiple factions. Existing factions are retained, and rejected actions show specific reasons.
81. Spawn announcement formatting with & color codes, bold, italic, other standard styles and hex colors. Raw codes are saved and converted into styled broadcast text; the tooltip lists the syntax and 256-character limit.
82. Creature names above marked-point Health Bars, preserving name colors and formatting, with independent name size, spacing and visibility controls. Names follow the bar's trigger, visibility timing, distance and cleanup.
83. Six world-space Visual Effects patterns and configurable symbols, with color, size, lifetime, animation speed and fixed or part-following placement. Click the spatial effect pattern to pick an effect from a two-column list.
84. Custom module support through Java addons and JSON datapacks with `/reload`, including the Marker Chime and Alarm examples.
85. A searchable mob type whitelist for excluding vanilla or modded types from automatic targeting, including the All target category.
86. Part Break can remove one block or a two-point area on the same Sable part. It can follow a module trigger or react to accumulated part damage. Moves that depend on an invalid attack mark automatically leave the Move Set draw. New modules default to the sound of a zombie breaking a wooden door. The mix can be replaced or cleared and plays once at the center of the marked selection when blocks break.
87. Damage Accumulation can track the whole creature or a marked Sable part. Existing configurations continue to track the whole creature by default.
88. Gun, Arrow Launcher, Mortar and Hovering Homing Salvo support tinted tracers with adjustable length and width.
89. Entity Hitbox modules can let individual whitelisted mobs that deal damage become eligible targets for 15 seconds. Existing target locks and selection rules still apply.
90. Heart Cores and Survival Heart Cores can customize hit particle types, count and spread.
91. Persistent Area Damage can detonate once after a delay using the configured area shape, with optional terrain destruction, particles and sound.
92. The rebindable Core Remote has a custom red and purple texture and opens loaded cores in the same dimension. Craft it with a lever surrounded by four redstone dust in a cross. Ordinary Heart Cores require Creative mode for binding and remote access. The server checks the current player's permissions and closes the remote panel when the core unloads.
93. Passive Mobs and Neutral Mobs appear first in the mob whitelist. The presets use entity tags that server datapacks can extend. The damage-immunity notice is highlighted.
94. Sneak and right-click in the air with a Core Remote to activate the bound Heart Core or Survival Heart Core. The server checks permissions, assembly and the usual Survival Energy cost. Sneak and right-click a core to bind it.
95. Right-click a group heading to edit its members in the sidebar. Members start checked. Uncheck a member to remove it, check another module to add it, then click Confirm next to the group name. Ctrl-click selects individual modules, Shift-click selects a range, and right-clicking a grouped module removes it from its group.
96. Linear Movement can take the core to a marked world position. Gravity uses the horizontal coordinates. The editor shows the settings that apply to the current movement and destination modes.
97. The Command Wand has a custom red-and-purple texture, binds to one core and sets a temporary creature target or world destination for Auto Facing, Target Alignment and Linear Movement. Each module still follows its configured trigger. Tracked creatures and loaded terrain can be selected up to 128 blocks away. Tracked creatures under the crosshair get a spectral outline even beyond vanilla entity render distance. Terrain gets a thin green outline that hugs the block and is hidden where obstructed. Command feedback uses colors for the result, target and duration. Left-click can also select a block of another active Life. Explicit orders bypass module search ranges while respecting triggers and line of sight. Target Alignment now supports a search range of up to 256 blocks, matching Auto Facing and Linear Movement. The manual covers temporary targeting, module priority and troubleshooting. Craft it with redstone dust, an amethyst shard and a stick, placed diagonally from the top-right to the bottom-left of a crafting table.
98. Mortar gains a Line of sight toggle in Target position mode. It filters obstructed targets for firing and preview, and defaults to Off for existing modules. The Move set sight condition applies when selecting a move.
99. Arrow Launcher, Gun, Slash, Laser Beam, Ground Strike, Earthquake Wave, Sphere Blast, Movement Freeze, Shockwave, Grab / Restraint, and Summoned Weapon gain Line of sight settings for targeting. Line of sight defaults to On for newly added modules, including Mortar and Hovering Homing Salvo. Existing settings and targeting behavior in older saves are preserved. With the setting enabled, a laser that has already fired continues in its last direction if the tracked target moves behind cover.
100. Use move's target lets directly scheduled aimed attacks use the target chosen when their move starts. Multi-target attacks put that target first and fill the remaining slots as usual. If it fails the module's own target, range or sight checks, that cast is skipped and the timeline continues. The setting defaults to On for new moves and Off for older moves without a saved value. It is unavailable when conditions are ignored.
101. Sneak-right-click the air with a Command Wand to choose whether Target Alignment, Auto Facing and Linear Movement follow your next order. All three are enabled by default, including on existing wands. Hover over a toggle to see how its module runs. Scrolling the duration field adjusts it by five seconds. You can type any whole number from 1 to 120.
102. Weapons follow the left-click target by default on new Command Wands. Existing wands keep their settings. When enabled, supported weapons prioritize the wand target, then the Move Set target, then their own targeting. Multi-target weapons fill remaining slots as usual. Weapon triggers, target rules, range and line of sight still apply. A valid right-click destination order can replace the target order. The item tooltip and manual explain the setting. Manual revision 216.
103. Arena Boundary has a separate Player death countdown, shown when player death is enabled. It defaults to 5 seconds on new modules and inherits the previous countdown on existing modules. Nearby Survival and Adventure players each get a full countdown while the creature is outside the arena. Leaving range or the creature returning cancels it. Immediate full-HP return takes priority. Scrolling adjusts the player death countdown by 5 seconds and the arena radius and nearby player range by 8 blocks. Manual revision 214.
104. Message Display sends up to eight messages per trigger. The first goes out immediately. Each message can appear in Chat, as a Title or in the Action Bar. Chat uses `[Creature Name] Message`. The editor supports text formatting, title duration and optional subtitles. Message Display is under Functions. Each message has its own wait before the next message, defaulting to one second and preserving existing intervals. The mouse wheel adjusts recipient radius by eight blocks and title duration by one second. The default recipient radius is 64 blocks. On ordinary Heart Cores, Creative-mode operators can edit messages and enable server-wide broadcast. The editor keeps its controls visually stable while saving and marks the selected message with ▶.
105. The particle picker adds seven animated particles: an exclamation mark, a question mark, an ellipsis, a cross, a lightning bolt, metal chips and fault sparks. Each has a default tint and supports custom RGB, size and lifetime.
106. Hoppers and compatible item pipes can fill a Survival Heart Core's Refuel slots. Convert fuel manually or enable Auto Refuel. The slots move with the core, and mining and placing it again in the same world restores the stored fuel.
107. Arena Boundary and Blueprint Generation support two-stage boss fights. The first stage can spawn the second through its Own death signal. The arena waits for the fight to finish before starting its respawn countdown. Both stages can spawn arena summons, which are cleared when the arena resets.
108. Arena Boundary can send separate respawn and defeat announcements to all online players. Both support colors and formatting. Leave either field blank to disable it. In a two-stage fight, the defeat announcement goes out after the final stage is defeated.
109. Arenas can use a battle timer with a five-minute default. It begins on the first player hit that reduces HP and spans all boss stages. On timeout, the arena clears the fight and starts restoring the first form. Blueprint Generation settings group blueprint selection and role, placement, and timing.
110. Arena battle timers can show nearby players customizable titles at battle start and at 10 minutes, 5 minutes, 1 minute, and 10 seconds remaining. The edit fields come prefilled with examples.
111. Optional Let it Walk! 0.1.5 compatibility routes hits on attached legs to the walker’s Heart Core. A projectile or explosion counts once per core across leg segments, the hull, and overlapping Hybrid hitboxes.
112. Each phase rule in Part damage modifier can set general, melee and direct projectile modifiers separately. Melee and projectile hits inherit the general value by default. Explosions use the general value. This works on the structure, Entity Hitboxes and Hybrid. Survival Heart Cores retain the 90% cap and pay for the strongest active reduction in each module. Old rules and enabled module-wide projectile filters retain their behavior. Manual revision 227.
    - Fire Arrow from Iron’s Spells ’n Spellbooks applies its direct-hit damage to the walker core once. TaCZ Tactical Breaching also preserves bullet damage when it cancels the original hit on a glass leg segment.

113. Wireless Redstone supports multiple faces sharing one module's settings, with individual marking, previews and removal. The current default is 16 faces per channel/module, configurable from 1 to 64, while older saved faces are retained. Wireless Channels can also bind output faces directly.
114. Signal Turning supports random horizontal turns, choosing an angle within a configurable range on each activation or Move Set action.
115. Signal Turning can optionally run alongside Gyroscope correction in directional and random modes; off by default.
116. A world/server setting can allow the Core Remote and remote inspection tools with unsupported claim APIs. Since0.1.448, new configurations default On; existing values are retained. Supported permission checks remain effective.
117. Independent Propulsion module: marked-point impulses or continuous thrust, optional directional speed control and retained physical inertia.
118. Independent Motion Damping module: six world/local directions with separate strengths and speed thresholds, controlled by signals or timed activation.
119. Propulsion supports fixed world directions with six axes and angle offsets, retaining marked-face mode and existing settings.
120. Survival crafting access to the Inspection Tool: one spyglass and one redstone dust, shapeless, with recipe-book unlocking.

Command Wand target and destination orders share a four-tick cooldown per player. The first order runs immediately. Repeated orders during the cooldown are dropped before raycasting.

Command Wands without saved module toggles default to Weapons follow left-click target enabled. Saved toggles retain their values. See item 102.

Message Display can use the same internal channel number as an Own death output. The first message goes out at death and the rest can play after the body is removed. Local delivery uses the death location. Pending rows last for the current server session. See item 104 and manual revision 219.

The two-column Visual Effects picker shows the current page and total pages in the footer, with left and right buttons for browsing. Both buttons are disabled when there is only one page.

The Shield Fracture effect now starts with a curved shield face. Cracks spread from the impact point, and individual shards tumble, scatter, and fade. The speed setting adjusts when the shield breaks and how far the shards scatter.

Part Break's Required health loss field adjusts by 5 per scroll step.

The Damage Accumulation Trigger's Damage threshold adjusts by 5 per scroll step.

## Current behavior and important adjustments

### Cores, factions and Energy

- The three core types are Heart Core, Redstone Core and Survival Heart Core. The unpublished Survival core item ID is now `sablelife:survival_heart_core`; migration aliases for its earlier item IDs were intentionally omitted.
- The ordinary Heart Core's Survival editing switch is `allowEditHeartCoreUnderSurvivalMode`, default false. The Survival Heart Core is independently available in Survival mode and does not depend on this switch.
- Module configuration tables are `[modules.heartCore]`, `[modules.redstoneCore]` and `[modules.survivalHeartCore]`. Configuration comments use blank lines between settings, while module switch lists remain compact.
- The player whitelist excludes automatic targets; it does not grant general immunity to stray attacks. Owner and faction relationships do not grant editing, mining or interaction permissions.
- The faction list shows Public/Private status, creator and joined status. Players can create one faction by default, with administrator exemption, and can join multiple factions. Each creature belongs to one faction. Alliances require mutual acceptance and are not transitive.
- UI wording has changed from Token/Top Up to Energy/Refuel. Some internal configuration and save keys still use Token names.
- The Survival Heart Core uses the Redstone Core recipe with redstone dust replacing the central amethyst. The Survival Release Tool uses a shapeless recipe with shears and redstone dust.
- Inapplicable Survival Core settings are hidden, including experience, Loot, adaptive damage reduction, ordinary death-delay/removal behavior, void-death height, detached-limb cleanup and forced chunk loading. Survival interaction and receiving damage from other creatures are always enabled; faction damage rules still apply.
- At zero health, the health-depletion effect plays and the creature deactivates, leaving its structure. Manual deactivation retains remaining health and Energy. Mining the core can transfer a single-use Energy record to its item; this does not yet provide full item-based transport of settings and health.
- Refuel fixes cover Shift-click transfers blocking later manual placement, missing value tooltips and missing item balance display. Material values and actual conversion use the same server settings. Copper is included in `depositValues`, with migration preserving customized legacy settings.
- The accepted-material list, current value and two-step confirmation use the mod's UI style. The balance, estimated module cost and health costs have distinct colors and formula tooltips.

Default material values:

| Material | Energy per item | Energy per storage block |
| --- | ---: | ---: |
| Copper Ingot | 10 | 90 |
| Iron Ingot | 30 | 270 |
| Gold Ingot | 60 | 540 |
| Emerald | 120 | 1,080 |
| Diamond | 300 | 2,700 |
| Netherite Ingot | 3,000 | 27,000 |

### Attack costs and Survival restrictions

- Server rates determine costs, and estimates use the same formulas as charging. Melee charges for hits that successfully deal damage; Arrow Launcher charges for arrows successfully fired; Summoned Weapon charges for deployment and subsequent attacks.
- Cost calculations account for Homing Salvo damage and flight range, Gun range, Slash and Earthquake Wave speed, and related parameters. Faster travel, longer reach, more projectiles and more impact points affect the corresponding estimates.
- Impact explosions include radius × damage. Sphere Blast, Ground Strike and Shockwave use a consistent radius scale, correcting disproportionate prices caused by mixing sphere-volume and radius calculations.
- Ground Strike accounts for extended segments, rays and random impact points, charging for valid scheduled points. Shockwave includes knockback; Movement Freeze includes horizontal range, height and duration.
- Persistent damage areas created on impact have a separate charge. Extending an area pays only for the added duration. Insufficient Energy prevents new paid attacks; attacks already paid for and launched may complete their normal lifecycles.
- Part damage reduction is capped at 90%. By default, each percentage point of reduction costs 1 Energy per active second: 50% costs 50/s and 90% costs 90/s. Charging does not require an incoming hit. An active module trigger alone does not mean its internal phase rule matches; an unmet internal-channel condition gives neither reduction nor a charge.
- On the Survival Heart Core, Arrow Launcher, Gun, Mortar and Slash can aim at one or multiple targets from the muzzle. Saving, importing and activation preserve those aim settings. Survival restrictions still apply to releases at the target position for Sphere Blast, Attraction, Movement Freeze, Shockwave, Earthquake Wave and Ground Strike.

### Redstone Cores and movement

- The Redstone Core enables its 17 supported abilities by default while preserving existing administrator settings. It does not gain the full combat feature set of a Heart Core.
- Redstone Core Move Sets always ignore target and health conditions. Priority, weight, cooldown, move duration, rest and repeat behavior remain active. Heart Cores can enable Ignore Conditions themselves; skipped conditions become unavailable for editing.
- Safe Linear Movement supports Travel, gravity and step assistance. Redstone Cores do not offer inapplicable options such as teleporting or forced movement through obstacles.
- Linear Movement previews outline actual block shapes, green when clear and red when blocked, with bounded scanning and drawing. Large previews may temporarily fall back to an overall box while processing is incomplete.
- The interval, charge time, stop distance and movement distance use the requested integer scroll steps; target search range uses steps of 8. New Linear Movement modules default to an internal wireless trigger and a 0.3-second step cooldown.
- The minimum Interval is now 0 seconds; the default remains 5 seconds. Zero adds no cooldown, while game ticks and action occupancy still determine execution order. It does not create an unlimited loop within one tick.
- Target Alignment uses thick solid lines for all six directions, with an arrow on the yellow forward direction.
- Rotation and movement no longer treat empty portions of distant Sable structures' bounding boxes as solid obstacles. Candidate overlaps are checked against nearby actual collision shapes. Real obstacles and scanning budgets remain enforced; the moving creature's own conservative bounds have not been replaced with fully precise per-block collision.
- Gyroscope's tilt threshold and righting speed are also relevant in Fully Level mode, so they remain visible with corrected explanations.

### Module visuals, interaction and damage compatibility

- Fixed missed contacts at the edges of maximum-size entity hitboxes spanning section boundaries. The query coverage is tracked per section storage and resets when large hitboxes are removed. All 397 related native checks passed. See the hitbox stress report.
- Block Interaction supports World and Marked Structure modes, single and repeated interaction, start distance and offsets. Each axis of the box can be 1–30 blocks and defaults to one block. It interacts only with the nearest supported block and skips UI interactions such as chests and crafting tables. The creature's own interaction protection allows internal module interactions.
- Continuous laser beams follow moving parts and support colors. Particle visuals remain available; the old default visual and untranslated style labels were fixed. The two sweep axes have separate speeds, extra-particle spacing is adjustable, and continuous beams interpolate between compatible frames.
- Flamethrower supports Cone/Fan patterns, fan angle and end thickness. Attraction supports a directional funnel and stable intake. Screen shake still works when facing away from its source and has an adjustable frequency.
- Radial blur has adjustable strength, duration, and clear-center radius. It centers on the emitter while visible and on the screen when the emitter is behind the camera.
- Custom projectile items for Arrow Launcher, Gun and Mortar support local XYZ rotation. Arrow projectiles can also be set to always face the camera.
- Entity Hitbox defaults to Hybrid and supports dimensions and offsets. Hitboxes are normally invisible; their previews are white. The default simultaneous limit is 8 per core, configurable by administrators from 1 to 32.
- Entity Hitboxes cannot catch fire. Flaming arrow impacts and direct fire damage can still reduce core health.
- Fire Breath from Iron’s Spells ’n Spellbooks 3.16.3 can hit Entity Hitboxes again on later damage pulses. Overlapping hitboxes take one hit per pulse.
- Mob retaliation selects the nearest valid hitbox. Attracting hostile mobs and mobs with retaliation AI is optional; passive cows and chickens do not acquire attack AI from this feature.
- The structure damage bridge for ordinary Artifice bullets supports `resolveDamage()`, reading damage that varies with bullet speed and pellet count. Part reduction, cancelled damage events and identifiable repeated-hit checks remain in place. The native entity-hitbox damage path already worked; this does not establish compatibility with every external damage source.
- SlashBlade currently has a diagnosis of its target-filtering behavior. It is not listed as an implemented and tested compatibility fix.

### Blueprint spawning, natural spawning and cleanup

- Arena respawn displays show the creature's name above the countdown with its colors and formatting. The name is saved when death starts and remains available after core cleanup and reload. All 21 related native checks passed. See the change record.
- The Blueprint Spawner displays “Server Blueprint: name” and retains its selection across deactivation. It supports fixed world points and following marks, with placement origin, start distance, XYZ offsets and rotation controls.
- The Blueprint Spawner's Server Blueprint screen uses a three-column grid and fits the number of rows to the available height. Status and help text use a smaller size and align with nearby controls. The Activate core? toggle is green when On and defaults to On for new modules. Existing modules keep their saved setting. Automatic activation requires exactly one ordinary Heart Core and no Redstone Core. Loading a blueprint that fails this check switches the option Off. Manual revision 215.
- The standard Trigger controls spawning; the separate spawn-event selector was removed. Delay, cooldown and the module's maximum spawn count are independent settings. Arena record and clear controls share a row, with a reminder to record the latest structure.
- The mod renders blueprint model projections; blueprint reading and actual placement still use the Photomancy interface. The projection limit defaults to 8,192 and is administrator-configurable. Large templates can fall back to bounds. The old yellow blueprint direction arrow was removed.
- Natural-spawning management uses two columns of template cards, a centered title and a top-right Close button. Each card has a green Current count, Conditions, Enable, Clear All Current, and a red X that changes to ? for confirmation. Deleting a rule does not delete the server blueprint file.
- Loading a blueprint offers Activate Core: Yes/No, with Yes shown in green. No allows plain structures. The biome panels, search, transfer arrows, faction selection and return-to-page behavior after preview were adjusted.
- Automatic spawning includes Creative players and excludes Spectators. Density controls cooldown after each spawn, retry after a failed search, candidate positions per search, and minimum/maximum spawn distance. There is no separate percentage-probability setting.
- Rules share a scheduler. By default, all rules and dimensions together may track 64 objects, with 4 within a nearby 128-block area; both caps are configurable. A per-rule cap does not override these shared limits.
- Only One Spawn per Dimension was removed. Lifetime 0 only disables lifetime cleanup. Release After Spawning is a separate option affecting new objects; released objects leave rule counts, lifetime/no-player cleanup and Clear All Current management.
- Both creatures and coreless structures retain tracking records. Unloading is not treated as deletion, and tracking continues after a restart. Expired or manually cleared objects wait for the data needed for cleanup to load. Coreless structures no longer lose their records merely because they unload.
- Obstacle removal can clear terrain inside the blueprint bounds, while still respecting permissions, protected/unbreakable blocks, containers and work budgets. Blueprint blocks, parts, dimensions, data size, search and obstacle-removal capacities have separate settings. Natural blueprints currently allow 262,144 blocks and 128 parts by default.
- Workbench protection defaults to a horizontal radius of 64 blocks, measured from the whole blueprint footprint and covering all heights. Test spawns and obstacle removal also respect it. Only stationary vanilla crafting tables in the world count; crafting tables carried inside Sable structures do not create moving protection areas.
- The workbench index is built and saved through batched scans, then maintained from actual block changes rather than periodic rescanning. Unknown regions wait instead of being forcibly loaded.
- Spawn announcements support custom text, colors, bold, italic, standard styles and hex colors, with optional actual spawn coordinates. Empty text disables announcements. Successful test spawns and released objects also announce.
- `enableWildEncounters=false` disables automatic and test spawning and pauses this rule system's lifetime cleanup. Rules remain saved; disabling the feature does not automatically delete existing objects.
- External self-death pulses may outlive the original body. There is no forced activation that keeps the dead body attacking.
- Ordinary Heart Cores have Prohibited/Always Allowed/After Death Only mining modes. Mining drops and explosion destruction are separate settings, with additional protection for the core itself. Newly placed Heart Cores enable detached limb cleanup with a 3-second delay. Existing cores keep their saved setting. Deactivation cancels pending limb cleanup.
- Permanent structure deletion revokes related ownership, queued work and loading records. Administrator remnant-scan and cleanup commands can handle identifiable leftovers. The old options/configure commands were removed; inspect, damage, cleanup and respawn cancel remain.

### Health Bars, the manual and UI

- Marked-point Health Bars support width, height, start distance, rectangle/rounded ends, soft edges, a gray-purple border, Always/After Taking Damage visibility, a no-damage hide delay, and visible distance (64 by default, range 1–256).
- Creature names can appear above the bar with independent size and spacing, preserving name colors and formatting. Names share the bar's visibility timing and distance.
- The Fabulous-mode water-edge depth-compositing issue was fixed. Rounded-end defaults, dimensions and border thickness were adjusted while retaining occlusion.
- Loot template Shift-click now copies a sample only once per explicit click, fixing repeated insertion of ghost samples. Source items are not consumed.
- Alignment fixes cover all three cores' top-right X buttons, main-screen margins, Boss Bar controls, status lines and natural-spawning controls. Fixes also cover E closing focused input fields, corrupted English text and several unresolved dashboard translation keys.
- Target Sensor Radius supports up to 256. Front End Radius appears only for Forward Cone and uses scroll steps of 1. Detection still uses loaded targets and does not load distant chunks.
- Manual pages use Usage/Example/Troubleshooting. Getting Started retains its six illustrated steps; “Diagram · not clickable” was removed, diagram text and plus signs were centered, and the activation diagram shows the empty-hand right-click instruction once.
- The first seven chapters follow the requested order. The All view organizes chapters into Guides/Signals/Attacks/Functions, with Server Resource Limits last in Guides. The standalone Hurt Counter, Death Delay, Sound Combinations and Combat Compatibility guides were removed; the Hit Counter module chapter remains.
- All 58 non-introduction chapters have brief English and Chinese Usage sections. Attack and Function chapters also include simple setup Examples and Troubleshooting. Property tooltips are split by field. Titles remain white, while body terms use colors for cores, signals, attacks and functions.

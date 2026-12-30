# Target selection

[简体中文](TARGETING_ZH.md) · [Documentation](README.md)

## Why did the boss choose that target?

1. **Eligibility.** Check the module’s target type, range, faction rules and any visibility or list restrictions. A player preference cannot admit a player excluded by the type filter. Search range and attack reach are separate. New Target Sensors and Target Alignment modules start at 64 blocks. Existing ranges are retained.
2. **Core priority.** When inheriting the core order, recent damage priority (if active) and the priority list can outrank the preferred type. Type preference ranks eligible targets before the selected sort. Distance breaks ties.
3. **Local settings.** Target Sensor can inherit type preference and sorting independently. An explicit local sort skips the core’s damage and list ranking bonuses. A list-only filter still restricts eligibility. Check the source before changing a weapon’s sort. A module following a shared target uses the supplied target.

## Health example

Assume the same priority tier and three targets with current/max HP of **A 60/200**, **B 50/50**, **C 80/100**. Their health percentages are 30%, 100% and 80%.

| Sort | Highest | Lowest |
| --- | --- | --- |
| Current HP | C | B |
| HP percentage | B | A |
| Max HP | A | B |

## Random and sequences

The core and Target Sensor offer **Random**. Set both intervals to 5 seconds for a fixed cadence or use 5 and 10 for a variable delay. The default is 5 seconds (100 ticks). Each bound supports 1–12,000 ticks. On a reroll, Target Sensor favors a different eligible target in the same tier. A lone target can stay selected.

Only Target Sensor has a priority sequence, with up to eight rows. **Time** runs the rows in order, loops and restarts from the first row after the sensor stops. **Signal Override** uses the first powered row from the top. Each row has its own channel. When all are off the sensor returns to its base priority. Set a Random row’s interval on that row.

For example, use Random as the sensor’s base sort. Configure Health Phase Signal to hold channel 7 high below 50% HP. Give one override row on channel 7 **Lowest HP**. Healing out of the phase restores Random. Choose Target Sensor as the source on compatible aiming and movement modules to share that decision.

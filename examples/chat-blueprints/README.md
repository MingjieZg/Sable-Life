# Wolf and squad chat examples

These four examples require a Sable Life development build with Chat Sensor and Change Ownership. Use the same mod builds on the server and clients, including Sable and Photomancy. Start in Creative in a disposable flat world. Wolf bites.

## Setup

Place the four lowercase `.nbt` files directly in `Sable-Schematics` under your single-player instance or server directory. Use the blueprint tool or run these operator commands, changing position for each spawn. Leave 15 blocks around Wolf and at least 6 blocks between scouts. Leave 10 blocks clear in front and behind.

```
/sablelife blueprint spawn sl-chat-wolf false
/sablelife blueprint spawn sl-chat-alpha false
/sablelife blueprint spawn sl-chat-bravo false
/sablelife blueprint spawn sl-chat-charlie false
```

The final `false` keeps each core inactive while you set it up. Before activation, open the core dashboard as a Creative operator. Review both Message Display modules named `Reply …` on each machine, then press `✓` next to the text of the first row in each one. Imported messages are locked until reviewed. If needed, edit the text and save it again. Leave Wolf unowned. Set each scout’s owner under Core Settings. Activate the configured machines.

Send the phrases below in ordinary chat. Other players can see them. Wait at least a second before repeating the same phrase.

## Recruit Wolf

1. The core sits on Wolf’s back. Wolf starts with 100 HP. A Move Set controls its bite. Keep clear of the muzzle. To check faction removal, give Wolf a test faction before activation. Imported faction settings depend on server policy.
2. Reduce HP to 1–19. At exactly 20 HP Wolf still guards. Below 20 HP the bite stops. Once prompted, stand within 8 blocks of the core and say `Wolf, join me`. The first qualifying speaker wins even if someone else stands closer.
3. Recruitment clears the old faction, heals Wolf and plays one confirmation note. This example explicitly selects Clear faction. A new Change Ownership module normally preserves the faction. Another player cannot take Wolf by repeating the phrase. Death before recruitment still works normally.
4. Walk a dozen blocks away on level ground. Use `Wolf stay` and `Wolf follow me` to pause and resume following. These commands require the owner and a distance of at most 48 blocks. Physics can carry Wolf a little farther after a stop. Guarding resumes if Wolf loses its owner target.
5. Only place one unowned Wolf in range at a time. Multiple eligible copies with the same name may respond to the same phrase. Rename their cores and update the prompt if you need separate calls.

## Direct a squad

Set A as the owner of Alpha and Bravo, and B as the owner of Charlie. In Alpha’s `Individual + all` Chat Sensor, add B to the allowed players. This only grants access to reports and lights. `Orders` and `Recall` listen to the owner alone. The separate `Squad` sensor has its own list. To try all three machines solo, enter your own Java username as the owner of each one.

| Speaker | Phrase | Expected response |
| --- | --- | --- |
| A | `Alpha attack` | Alpha strikes in front once for 1 base damage. Keep players clear. |
| A | `Bravo follow me` | Bravo follows its owner and stops about 5 blocks away. |
| B | `Charlie follow me` followed by `Charlie stay` | Charlie starts and then stops following. |
| A | `Squad A retreat` | Alpha and Bravo each reverse about 1.5 blocks. |
| A | `全体，撤退` or `All retreat` | Alpha and Bravo reverse. Charlie ignores global calls. |
| A | `Alpha report` | Orange Alpha checks in and sounds a note. |
| A | `Squad A report` | Alpha and blue Bravo respond together. |
| B | `Squad B report` | Green Charlie responds. |
| A | `All report` or `全体，report` | Alpha and Bravo respond. Charlie has global calls disabled. |
| B | `Alpha，REPORT` | Alpha responds after B has been added. |
| B | `Bravo report` | Bravo stays silent. |
| A | `Alpha light on` and `Alpha light off` | Alpha switches its lamp on and off. Try this at night. |
| A | `Alpha2 report` | No response from Alpha. |

Stay in the same dimension within 32 blocks of the cores. Preserve the space in squad names. Following resumes after a retreat. To stay put afterward, issue a stay order such as `Bravo stay` before retreating. If a machine stays silent, check the activation state, server module settings, listener permissions, wireless master switch and message approval. Lighting depends on client rendering support. Check channel 7 directly for the lamp state.

## Wiring

- Wolf uses channel 1 for low HP and 2 for owner detection. Channel 3 opens recruitment and 4 controls the guard Move Set. The recruitment phrase produces an event only. Powering channel 3 alone cannot assign ownership. Change Ownership also needs a match from the bound chat rule.
- Channel 5 triggers the reply, note and heal on success. Channel 6 holds the stay order. Channel 7 drives facing and movement when the owner is detected and stay is off.
- On scouts, channel 1 triggers a strike, 2 latches follow, and 3 clears it. Channel 4 controls retreat. Channel 8 drives following unless retreat is active. Channels 5, 6 and 7 handle individual reports, squad reports and the lamp. Nearby players can see the replies. If you hear the notes without any text, check both `Reply` modules for message approval.

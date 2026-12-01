# Custom Blackout

Blacks out the game screen while you're doing something you chose — fighting certain NPCs, training certain skills, or anything matched by your own custom triggers — and lifts it as soon as you stop.

The blackout is drawn at a fixed opacity of 200/255. You can change its colour, but not its transparency.

## Quick settings (plugin config)

For the two most common cases you don't need any triggers:

**Combat**
- **NPC names** – comma separated, `*` is a wildcard (e.g. `Gemstone crab, *dragon`). Case doesn't matter.
- **Count NPCs attacking me** – also black out when a listed NPC is attacking you.
- **Combat end delay** – ticks to wait after combat stops before lifting (default 2).
- **Show target** – cuts a hole in the blackout around the NPC you're fighting.
- **Lift below HP** – lifts the blackout while your hitpoints are at or below this (0 = off).

**Skilling**
- **Skills** – comma separated skill names (e.g. `Woodcutting, Fishing`). `RC` and `HP` work as shorthands.
- **Linger** – ticks to stay blacked out after each XP drop (default 5). Raise it for slow actions.

**Blackout**
- **Blackout color** – colour only; opacity is fixed at 200.
- **Draw below widgets** – keep inventory, chat and other interfaces visible on top.
- **Show player** – cuts a hole around your own character.
- **Hole padding** – extra pixels around the holes.
- **Pause hotkey** – turns the blackout off until pressed again.

## Custom triggers (side panel)

Open the **Custom Blackout** panel from the sidebar (black square icon) and press **Add**. You can make as many triggers as you like.

Each trigger has an **Effect**:
- **Black out** – turns the blackout on.
- **Lift blackout** – forces it off. A Lift trigger always wins over everything else.

### Event triggers
These fire once when something happens. **Lasts (ticks)** sets how long the effect stays on. With 0, a Black out event stays on until a Lift event fires.

| Trigger | Fires when |
|---|---|
| Chat message | A chat line matches (filter: any chat, game messages, player chat) |
| Notification fired | Any plugin fires a RuneLite notification that matches |
| XP drop | You gain XP in one of the listed skills |
| Spawned / despawned | An NPC, object, ground item or player with a matching name appears or disappears |
| Overhead text | Anyone's overhead text matches |

### Condition triggers
These apply while they're true. **Linger (ticks)** keeps the effect on for a while after they stop being true.

| Trigger | Active while |
|---|---|
| In combat with NPC | You're fighting (or being attacked by) a matching NPC |
| Training skill | You get XP drops in a listed skill (use Linger to bridge the gaps) |
| Stat level | A skill's current level, real level or boost is at most / at least / exactly a value |
| Inventory | Your inventory is full, empty, or holds a number of a named item |
| Location | You're within a radius of a tile (**Use my location** fills it in) |
| Animating | You're doing one of the skilling activities you ticked (Woodcutting, Mining, Fishing, ...), one of your **saved activities**, or, in **Keep doing anything** mode, any activity you keep doing |
| Idle | You haven't animated or moved for a number of ticks |

**Picking activities:** tick the activities in the Animating card. It also shows which activity you're doing right now; do the activity, then press **Tick what I'm doing**. Each activity covers every tool for it (all axes for Woodcutting, all pickaxes for Mining, and so on). With nothing ticked, the trigger never fires.

**Saved activities** (the Match dropdown) works for any activity, even ones not in the list. Start the activity and press **Save current**, or press **Save last** right after doing it. You'll be asked for a name. The plugin remembers the activity itself; you only ever see and edit its name. Save as many as you like, remove one with ✕. The card shows whether what you're doing now matches one of your saved activities.

**Keep doing anything** (also in the Match dropdown) works for every activity, including ones not in the list. It blacks out once you've kept animating for a few ticks in a row (**Keep at it**, default 3), so one-off animations like eating or an emote don't set it off, and lifts when you stop. **Only skills** is optional: enter skill names (e.g. `Runecraft, Agility`) and it only counts while you're getting XP in one of them during that activity.

### Groups
Activities that need several triggers (e.g. black out on an animation, lift on low HP, lift when a boss spawns) can go in one **group** and be switched on or off together.

- **Add group** creates a group. Its **+** button adds a trigger straight into it, or pick a group from a trigger's **Group** dropdown to move it there.
- The group's checkbox switches all of its triggers on or off at once. Each trigger's own checkbox still works inside an enabled group.
- Switching a group off also ends any "until stopped" blackout one of its triggers started, so it doesn't come back when the group is switched on again.
- The group header shows how many triggers it holds and how many are active right now. ▸/▾ collapses it, ▲/▼ reorders groups, ⎘ copies just that group to the clipboard, ✕ deletes it (you choose whether its triggers are deleted or kept ungrouped).
- Triggers that aren't in a group are listed under **Ungrouped**.

### Text matching
Name and message fields use `*` as a wildcard and must match the whole text (e.g. `*you catch a shark*`). Name fields take a comma-separated list. Tick **Regex** for a case-insensitive regular expression instead (matches anywhere in the text); bad regex turns red.

### Managing triggers
- Tick the box on the left to enable or disable a trigger, and rename it in the header.
- ▲ / ▼ reorder, ⧉ duplicates (the copy goes right below it, keeps every setting, and a name ending in a number counts up, e.g. "Obstacle 3" → "Obstacle 4"), − / + collapse, ✕ deletes (asks first).
- A card's left edge turns green while it's blacking out and orange while it's lifting. The top of the panel shows whether the blackout is on.
- **Export** copies all groups and triggers to the clipboard as JSON; **Import** adds them from the clipboard, so setups can be shared. Imported groups are added as new groups. Older trigger-only exports still import.

Triggers and groups are saved in your RuneLite config and survive restarts and reloads.

## Tip: use animations for skilling blackouts

For a specific skilling activity, an **Animating** trigger with that activity ticked is usually the best choice. It works better than a Training skill or XP drop trigger because:

- **It lifts the moment you stop.** XP-based triggers need a Linger to bridge the gaps between drops, so they keep the screen black for those extra ticks after you've stopped. An animation stops when you do.
- **It stays on through slow actions.** Low-level woodcutting or mining can go a long time between XP drops. The animation keeps playing the whole time, so there's no flicker and no need for a long Linger.
- **It only matches that activity.** A skill can gain XP from many things (e.g. Hitpoints XP from any combat). The Woodcutting activity only matches chopping animations, for example.
- **It doesn't need XP at all.** It also works for activities where XP comes late or not at all.

**Setting one up:**
1. Add a trigger, set it to **Animating**.
2. Tick the activity, or do it for a moment and press **Tick what I'm doing**. If your activity isn't in the list, set **Match** to **Saved activities** and save it while you're doing it. **Keep doing anything** is the catch-all when you don't want to save anything.
3. Set **Linger** to 1–3 ticks. Many activities have a brief idle frame between actions (picking up the next item, re-clicking a spot), and a small linger stops the blackout from flickering there.

Use **Training skill** instead when an activity has no steady animation, e.g. Agility, where you're mostly running between obstacles.

## Example setups

- **Agility course:** add a group, then one **Location** trigger with radius 1 on the first obstacle (**Use my location** while standing there). For each next obstacle press ⧉ on the last trigger, walk to the obstacle and press **Use my location** on the copy.

- **AFK woodcutting:** Animating → Woodcutting, Linger 2.
- **Safety lift:** Stat level → Hitpoints, Current level, at most 20 → Lift blackout.
- **Black out until the inventory fills:** Chat message `*you catch a shark*` → Black out, Lasts 0; plus Chat message `*inventory is too full*` → Lift blackout.

Note: a Black out event with Lasts 0 is only switched off by a Lift **event**. A Lift **condition** hides the blackout only while it's true, and the blackout comes back afterwards.

## How the blackout is drawn

Same technique as the Spotlight plugin: an overlay fills the whole game canvas with the blackout colour, minus padded rectangles ("holes") around anything that should stay visible.

# XML machines

An installed mod can declare a machine with optional item, energy and fluid storage in
`src/main/resources/mmdlib/machine/<path>.xml`. Its ID is `<modid>:<path>`.
MMDLib registers the block, item, block-entity type, declared recipe type and
serializer, capabilities, screen and JEI catalyst. By default, the XML block creates a
`DefinedMachineEntity`. A mod can supply a subclass for an individual machine.

Definitions load at startup on both sides. Changing a machine's storage, screen,
appearance or recipe generator configuration requires a restart. Recipe JSON and
tag changes take effect on server `/reload`, including regeneration and client
synchronization. Both sides must have the same mod and startup definitions.
Ordinary world datapacks cannot register new machine blocks.

Menu opening checks a CRC32 of the resolved machine XML together with the screen
fingerprint. Inherited machine settings are included, so changing the base's energy
configuration or a slot's role/limit is detected even if the screen looks identical.
XML attribute order, comments, whitespace and local source paths do not affect the CRC.
Different definitions are rejected before constructing the client menu.

## Porting an existing block entity

Keep the machine XML at the existing block and block-entity registry ID when
those IDs match. Let MMDLib own the registrations. In your mod constructor on
both sides, register the entity constructor under the concrete XML machine ID:

```java
MachineContent.registerEntityFactory(ResourceLocation.parse("example:boiler"),
    BoilerEntity::new);
```

Extend `DefinedMachineEntity` and forward its five constructor arguments
(`BlockEntityType<?>`, `BlockPos`, `BlockState`, `MachineDefinition`, and the
primary `MachineRecipeType`, which can be null) to `super`. Both placement and
world loading use this constructor. The XML definition still supplies the
machine's storage, processors, capabilities and screen.

For legacy save keys, override `migrateMachineData`. It receives the persistent
root tag before storage and processors restore their state. For example, a mod
whose old boiler stored FE in a numeric `BoilerFE` field could use:

```java
@Override
protected CompoundTag migrateMachineData(CompoundTag tag, HolderLookup.Provider registries) {
    if (tag.contains("energy") || !tag.contains("BoilerFE", Tag.TAG_ANY_NUMERIC))
        return tag;
    var converted = tag.copy();
    converted.putLong("energy", tag.getLong("BoilerFE"));
    converted.remove("BoilerFE");
    return converted;
}
```

The next save writes the current format. Client update tags bypass migration.
If an old save uses a different block or block-entity registry ID, the mod must
also arrange for that ID to resolve before Minecraft can load the entity.

## SimpleCrusher

The playable example is
[`simple_crusher.xml`](../src/companion/resources/mmdlib/machine/simple_crusher.xml):

```xml
<machine xmlns="https://moddev.zone/mmdlib/machine" version="1"
         extends="mmdlib:base_powered_machine" name="Simple Crusher">
  <appearance preset="cube-front" front="minecraft:block/furnace_front"
              side="minecraft:block/iron_block" top="minecraft:block/smooth_stone"/>
  <storage>
    <items id="items">
      <slots id="input" count="1" role="input"/>
      <slots id="output" count="2" role="output"/>
    </items>
  </storage>
  <recipe-type id="mmdlib_companion:simple_crushing" declare="true" name="Simple Crushing">
    <generator class="zone.moddev.mc.lib.machine.recipe.generation.OreToIngotGenerator"
               hardness-level-ratio=".10"/>
  </recipe-type>
  <processor id="crusher" recipe-type="mmdlib_companion:simple_crushing"
             filter-inputs="input"/>
</machine>
```

It accepts ores with matching `c:ores/<metal>` and `c:ingots/<metal>` tags and
produces two ingots. Its `.10` hardness ratio scales the defaults of 100 processing
ticks and 2,000 FE total: regular iron ore costs 130 ticks and 2,600 FE.
Omitting that option uses the unscaled defaults. Recipe admission
filters reject unrelated input items. Output slots refuse insertion by players
and automation, and the processor reserves inputs and output space using the
normal machine recipe lifecycle. One initial tick selects/reserves the recipe
before processing begins.

The example reuses vanilla textures; your own textures can use names such as
`example:block/crusher_front`, backed by
`assets/example/textures/block/crusher_front.png`. The cube preset generates
blockstates, block/item models, English labels, mining tags and a self-drop loot
table in a low-priority resource pack. Authored resources can override these
defaults. Crafting recipes remain ordinary files under `data/<modid>/recipe/`.
The companion's SimpleCrusher is in the companion mod's own creative tab.

## Shared gearbox upgrades

`mmdlib:base_powered_machine` enables shared upgrades and supplies their drawer.
Derived machines automatically receive a capacitor socket and, when they declare
a processor, a gearbox socket. Their machine XML needs no `<upgrades>` or screen
declaration unless adding machine-specific extra slots or replacing the layout.

MMDLib owns `mmdlib:gearbox_upgrade`, a permanent item with a maximum stack of
eight. Each adds 12.5% processor speed and FE consumption **per game tick**:
one gives 1.125×, four give 1.5×, and eight give 2×. The clock schedules extra
ordinary work ticks, so normal energy checks still apply and total FE per
recipe or action does not increase. Energy-producing processors likewise run
more work ticks; external automation and transfer rates are not accelerated.

Enable capability-based component storage with
`<feature id="upgrades" type="mmdlib:upgrades"/>`. MMDLib adds a gearbox socket for a
processor and a capacitor socket for eligible energy storage. Set `gearbox="false"`
or `capacitor="false"` to omit the corresponding socket. The inventories
`mmdlib_gearbox` and `mmdlib_capacitor` each have one manual, non-automated slot of capacity
eight. `<machine-upgrades/>` displays the enabled sockets. Its optional `storage`
attribute adds a machine-owned extra grid. Existing `<upgrades>` declarations are
also supported.

Existing machines may still bind a manual socket by its stable storage slot ID:

```xml
<feature id="upgrades" type="mmdlib:upgrades" gearbox-slot="upgrades/4"/>
```

For `<slots id="upgrades" count="11" role="manual" limit="1" automation="false"/>`,
this changes only `upgrades/4` to an eight-item limit. The socket admits
`GearboxUpgradeItem` instances and affects **every processor** on the machine,
including custom `StoredProcessor` implementations and recipe processors.
Missing slots, non-manual slots and automation-exposed sockets are rejected.
Use `item-tag="mmdlib:gearbox_upgrades"` on the matching screen `upgrade-slot`.
Other mods can subclass the shared item and add it to their socket's admission tag.
Keep any such slot's `item-tag` storage filter consistent with its screen tag.

Java-defined hosts can call `features.gearboxes(() -> installedCount)` before
binding visual variables. The shared clock clamps counts to 0–8, saves each
processor's fractional tick, and retains it across pauses, item changes and reloads.
Disabled hosts do no work. Unpowered or blocked processors still obey their
normal gates, and paused processors do not accumulate bonus work.
Custom processors with per-game-tick aggregation can override
`Processor.tick(FeatureHost, int steps)`; the default invokes their ordinary tick
once or twice. Non-processor features continue to tick once per game tick.

## Shared capacitor upgrades

`mmdlib:capacitor_upgrade` stacks to eight and never wears out. Each installed
capacitor adds 12.5% to the machine's **base** energy capacity, input rate and
output rate, reaching 2× at eight. Values round down to whole FE; a zero rate
stays zero. The calculation never compounds and saturates at the buffer's long
integer limit rather than overflowing. Processor energy costs are unaffected.

Bind the second socket independently or alongside the gearbox:

```xml
<feature id="upgrades" type="mmdlib:upgrades"
         gearbox-slot="upgrades/4" capacitor-slot="upgrades/5"/>
```

The capacitor socket must be a different manual slot without automation, and
the machine must declare energy storage. Its capacity becomes eight and it
admits `CapacitorUpgradeItem` instances. Use `item-tag="mmdlib:capacitor_upgrades"`
on its screen slot. Limits update immediately on inventory changes, even while
paused. Installing capacitors creates no energy; removing them clamps stored
energy to the smaller capacity. Item storage loads before energy so a fresh
machine preserves saved energy above its base capacity.

Java-defined machines can use `CapacitorUpgrades(buffer, baseCapacity,
baseInput, baseOutput, installedCount)` and subscribe `refresh` to their socket's
change signal. Refresh after loading items and before loading energy. The shared
`MachineInventoryLifecycle` follows that load order.

## Shared range upgrades and working areas

`mmdlib:range_upgrade` is permanent. Each occupied range socket adds **one to
the horizontal radius**, up to nine sockets. Socket capacity is one, even though
the items stack normally in a player's inventory. Existing component sockets
remain independent. Declare nine extra slots with `role="manual"`, `limit="1"`, `automation="false"`, and `item-tag="mmdlib:range_upgrades"`. Bind the entire group in XML:

```xml
<upgrades range-storage="upgrades"/>
```

Component sockets are inferred from capabilities. `range-storage` and explicit `range-slots` are mutually exclusive. Range sockets must be
distinct manual slots with automation disabled, must not overlap the gearbox or
capacitor, and are forced to a one-item limit. Use `mmdlib:range_upgrades` as the
screen admission tag, or a mod tag that includes it. Each `RangeUpgradeItem`
subclass in a configured socket counts once, regardless of stack size.

Any area-providing processor can use the effect. Implement
`WorkingArea.Provider.baseWorkingArea()` with its unmodified local offsets.
The default `workingArea()` applies the shared range policy. `StoredProcessor`
automatically supplies `rangeUpgrades()` from its `ProcessorMachine`; other
providers can override `rangeUpgrades()` to return their host's count. Java hosts
can implement `ProcessorMachine.rangeUpgrades()` using `RangeUpgrades.count` over
their selected sockets. There is no farming-specific item or coordinate policy.

Expansion adds two blocks to width and depth per upgrade, leaving height alone.
On an axis entirely to one side of the machine, it keeps the near edge fixed and
grows outward; an axis spanning zero grows equally in both directions. Growth
stops at WorkingArea's existing ±128 local-coordinate bounds. For example,
`(-1, 0, -3)` through `(1, 0, -1)` grows from a rear 3×3 field to 21×21 with nine.

`WorkingArea` supplies these coordinate helpers:

- `width()`, `depth()`, `height()` and `size()` use inclusive block dimensions.
- `blockAt(origin, facing, index)` returns an immutable world position.
- `snakeBlockAt(origin, facing, index)` alternates left-to-right and right-to-left rows;
  each layer starts left-to-right. `row(index)` keeps the same meaning.
- `blocks(origin, facing)` lazily enumerates positions without accessing a world
  or loading chunks. Retaining returned positions is safe.
- `row(index)` gives the row within a layer, for row-based processing modes.
- `bounds(origin, facing)` supplies the enclosing AABB for displays and future
  world/entity queries.

Traversal goes left to right, row by row, bottom layer first. Rear areas begin
at their near row and move backward. Other areas begin at `minForward`.
For example, a planter can scan in a snake pattern and still use the same
row numbers to select seeds. Check loaded chunks, world limits and
permissions before acting.

### Migrating development upgrade inventories

`legacy-layout="upgrades"` is an opt-in migration for development saves made with
this work's earlier combined upgrade inventory. It is not a migration selected by
MMDLib release version, and must not be enabled merely because a mod used eleven
slots. The source must be the named `upgrades` inventory with saved `Size=11`,
gearbox at local index 4, capacitor at 5, and extra upgrades at
0, 1, 2, 3, 6, 7, 8, 9, 10. Entries must have the corresponding `upgrades/<index>`
stable IDs or no stable ID.

On the new definition, declare nine extra slots and use
`<upgrades range-storage="upgrades" legacy-layout="upgrades"/>`. Both component
sockets must be automatic. The migration moves indexes 4 and 5 into
`mmdlib_gearbox/0` and `mmdlib_capacitor/0`, then maps the nine extras to local
indexes 0-8 in their original order. New saves contain the separate component
inventories and nine-slot extras, so loading them again does not remap them.
Unknown IDs and displaced contents remain available through normal recovery.
New machines, other layouts, and saves without that old named inventory should
omit this option. It can remain enabled while old worlds are still supported.

## Ghost inventory inputs

Declare a sample-only inventory alongside ordinary item storage:

```xml
<items id="items">
  <slots id="input" count="1" role="input" type="ghost"
         default-item="minecraft:cobblestone"/>
  <slots id="output" count="4" role="output"/>
</items>
```

`<slot id="input" count="1" role="input" type="ghost"/>` also works; `count`
is optional on the singular form. Ghost inventories require `role="input"`, have
one-item samples rather than stack limits, and are included in the 54-slot limit.
`default-item` is optional; without it the initial sample is empty. Unknown items and `minecraft:air` are rejected during startup after item registration, with the machine and ghost group identified. Ordinary slots
retain their default `type="item"` behavior.

Recipes use normal item ingredients; the storage type supplies the non-consuming
semantics:

```json
"inputs": {
  "input": [{"items": {"item": "minecraft:stone"}, "count": 1}],
  "water": [{"fluids": "minecraft:water", "amount": 100}],
  "energy": [{"energy": 640}]
}
```

The input resource-group generator emits ordinary `<ghost-slot>` elements under
`<inventory storage="input">`. Existing ghost clicks and JEI drops edit the sample.
When a machine has one ghost item ingredient and no real item inputs, JEI's **+**
button selects that recipe's sample through the same server-validated slot action.
Open the machine before viewing its recipes. Selection needs neither a sample in
the player's inventory nor the recipe's fluids or energy; it only changes the ghost.
An explicit screen can use `<inventory storage="input"><ghost-slot index="0"/></inventory>`.
No picker, recipe ID selection or special output rule is required. `filter-inputs`
continues to list physical admission-filter groups, excluding ghost inventories.

Ghost samples are persisted under `mmdlib_machine.mmdlib_ghost_items` and synchronized separately from real items. Existing item/fluid storage names remain available; earlier flat ghost saves migrate when that key is not a real storage ID. They do
not allocate physical capability slots or automation groups, and never enter drops
or recovery capsules. Recipes may match them but cannot produce into them. Samples
are checked when starting a cycle and excluded from its reservations and consumption.
Changing or clearing a sample affects the next cycle, including when the old cycle
is paused and later resumes. Counts and tags use the usual item ingredient matcher. Total requested item counts in a ghost group cannot exceed its number of sample slots; impossible counts fail recipe loading. Several matching samples can jointly satisfy a count greater than one.
As with other input recipes, overlapping matches follow normal recipe lookup rules.

## Explicit recipe selection

For machines that specifically need a saved recipe ID, the separate optional
selector below remains available. Ghost inventory inputs do not use it.

Processors normally choose a matching recipe automatically. Opt into a saved,
explicit selection with `selectable="true"`:

```xml
<processor id="stew" recipe-type="example:stew" selectable="true"
           default-recipe="example:stew/cobblestone"/>
```

Place `<recipe-selector processor-key="stew"/>` inside the machine's screen fill.
It occupies one 18 × 18 ghost item slot. Clicking opens a compact strip of recipe icons for
that processor's type, including unavailable recipes with requirements and costs.
Clicking with a carried item or dropping a JEI item selects recipes producing that
item without moving the item. Multiple matches open a filtered chooser; the exact
recipe ID is saved. Right-click clears the selection; Escape or clicking outside closes
the icon strip. Extra recipes use page arrows or scrolling. Costs, missing requirements,
and queued-work details are in the tooltip, with no permanent panel or caption.
The selector uses the existing element-action authorization and bounded synchronization transport.

`default-recipe` is optional and requires `selectable="true"`. Without a default,
the processor starts with no selection. Old saves use the configured default;
explicitly cleared selections stay cleared after reload. Existing automatic
processors remain automatic. Java processors opt in through
`processor.selectable(defaultRecipe)` before loading state and change selection
with `processor.selectRecipe(level, id)` (null clears it).

Changes affect the next cycle, including when a cycle is paused or power-starved.
The old cycle keeps its original output, fluid costs and paid energy progress.
The selector displays the chosen output and any previous recipe still finishing.
The processor does not fall back to another recipe when resources are missing.
Only IDs belonging to its recipe type are accepted. If `/reload` removes the
selection, no new cycle starts; a reserved cycle can finish from its saved plan.
Recipe catalogs are indexed once per recipe-manager snapshot. Only visible page
entries and selected/active details are matched for the open menu, normally once
per second or after a selection/status change; there is no per-tick catalog scan.

Costs remain ordinary recipe JSON: energy inputs are total FE per cycle, `time`
is processing ticks, and fluid inputs are required amounts. Returning the same
fluid amount to the same tank makes it reusable; omitting that return consumes it.
The selector summarizes required and consumed amounts separately for single-fluid
inputs with deterministic returns. Selection changes invalidate failed-search
backoff immediately.

## Item-tag admission filters

Real `<slots>` and `<slot>` storage declarations accept `item-tag="minecraft:hoes"`
(or another namespaced item tag). For example:

```xml
<slots id="hoe" name="Hoe" count="1" role="input" limit="1" item-tag="minecraft:hoes"/>
```

The filter belongs to storage and applies to manual insertion and automation,
in addition to existing recipe filters. Named tags remain reloadable. Loading
saved stacks and extracting items are unaffected. Ghost slots do not support this
attribute. Slot declarations without `item-tag` retain their existing admission rules.

## Work and range visualizers

Configure world-display colors on the machine, independently of its screen:

```xml
<visualizers range-color="#59FF59" work-color="#FFB74D"/>
```

Both attributes accept `#RRGGBB` or the standard machine palette names. Omitted
attributes inherit from the parent machine, then fall back to green range outlines
and amber work particles. A child can override either color independently.
The range toggle and outline use `range-color`; active work uses `work-color`.
Java hosts can implement `VisualizerStyle.Provider` instead.

A custom processor opts into work particles by implementing
`machine.feature.WorkTargets.Provider`:

```java
@Override
public List<BlockPos> workingBlocks() {
    return currentTargets; // Absolute world block positions, not local offsets.
}
```

XML machines automatically attach a shared `WorkTargets` feature. After the
processor ticks, it copies the current list while `processing()` is true. An
empty list, idle/paused processor or suspended host stops emission. Targets are
deduplicated, copied to immutable positions and limited to the first 256 unique
blocks. They are transient and never restored from a disk save. The processor
owns target selection and should return an empty list when it has no active work.

The feature uses normal tracking-client updates, including initial chunk tracking,
without an open GUI or a custom packet. Updates share the host's ten-tick sync
interval. The client emits two rotating dust helices in a column 1.5 blocks tall,
starting above the target's outline shape (or at block height for air). It visits
at most four targets per machine every two ticks within 64 blocks of the camera.
Particle settings reduce each column from nine to five or three samples per strand.
Dust lasts six ticks to keep the rotating trails distinct. Unloading
or removing the machine stops further emission. Work particles are automatic and
independent of the player's range-outline toggle.

For a Java host, add `new WorkTargets(key, provider::workingBlocks,
processor::processing)` after its processor in the `FeatureHost`, use the existing
feature sync/update-tag lifecycle, and call `MachineWorkDisplay.tick(entity,
targets.targets(), style.workColor())` from its client ticker. No Minecraft client
classes should be loaded from common initialization.

## Appearance presets

`preset="cube-front"` generates an orientable cube from `front`, `side` and `top`
textures. The optional `bottom` texture defaults to `side`. It supports both `part`
and `face-texture` children, including emissive masks on switched textures.

`preset="model"` uses an authored block model as the always-visible base and supports
only `part` children:

```xml
<appearance preset="model" model="example:block/mixer_casing">
  <part id="running_attachment" model="example:block/mixer_running_attachment"
        when="$processors.mixer.running"/>
  <part id="idle_attachment" model="example:block/mixer_idle_attachment"
        when="!$processors.mixer.running"/>
</appearance>
```

Here `example:block/mixer_casing` refers to
`assets/example/models/block/mixer_casing.json`. Its geometry, textures and display
transforms come from that JSON. Parts are optional; a self-closing appearance with
just `preset="model"` and `model="..."` also works. This preset rejects `face-texture`
children and the cube texture attributes (`front`, `side`, `top`, `bottom`). Author
the parts' materials in their own model JSON. Both presets use the same variable
conditions and change notifications. Model geometry does not change collision bounds.

When an inherited appearance changes preset, the old base attributes are discarded;
child rules are retained and validated against the new preset. Inherited face-texture
rules therefore prevent switching to `model`. Within the same preset, attributes and
parts continue to merge normally by ID. The authored base must have a different resource
ID from the machine's generated `block/<machine>` and `block/<machine>_base` models.

## Conditional appearance

Machine components expose typed presentation variables. An appearance may contain up to 64
conditional parts and face-texture rules in total. Each part is an ordinary block model resource:

```xml
<appearance preset="cube-front" front="example:block/mixer_front"
            side="example:block/casing" top="example:block/mixer_top">
  <part id="running_indicator" model="example:block/mixer_indicator"
        when="$processors.mixer.running"/>
  <part id="output_full" model="example:block/output_full"
        when="$inventories.output.fill &gt;= 0.9"/>
</appearance>
```

### Face texture switching

Use `face-texture` to replace a base-model face's texture without adding geometry:

```xml
<appearance preset="cube-front" front="example:block/mixer_front"
            side="example:block/casing" top="example:block/mixer_top">
  <face-texture id="blocked_front" face="front" texture="example:block/mixer_blocked"
                when="$processors.mixer.status == 'blocked'"/>
  <face-texture id="running_front" face="front" texture="example:block/mixer_running"
                when="$processors.mixer.running"/>
  <face-texture id="full_top" face="top" texture="example:block/full_top"
                when="$inventories.output.full"/>
</appearance>
```

Faces are `front`, `back`, `left`, `right`, `top`, and `bottom`, relative to the machine.
Left and right are as seen by someone looking at its front, matching side configuration.
Rules are evaluated in declaration order; the first matching rule **per face** wins.
If none matches, the existing base texture remains. Stable rule IDs allow inherited
definitions to override a rule in place without changing its priority.

Textures are block-atlas resources, normally `assets/<namespace>/textures/block/*.png`.
Without a mask, the switch preserves geometry, UV layout, tint, shading, emissive values
and render layer. Use the same material type as the base; a texture swap does not change
a solid material into a transparent one. For authored multi-element base models, all quads pointing in
the selected local direction receive the replacement texture. Conditional child parts are
unaffected, so an emissive indicator can coexist with a switched front texture.
Selections are computed from immutable snapshots, and retextured quads use a bounded cache.
World facing rotations apply to both the geometry and texture rules. Item models retain
the base appearance.

### Emissive masks

An optional `emissive-mask` on a face-texture rule selects the glowing pixels:

```xml
<face-texture id="running_front" face="front"
              texture="example:block/mixer_running"
              emissive-mask="example:block/mixer_emissive"
              when="$processors.mixer.running"/>
```

Use a static black-and-white PNG aligned with the switched texture. White pixels use that
texture's color at full brightness, without directional shading or ambient occlusion. Black
or transparent pixels keep the base face's normal lighting. The mask is binary: alpha and
brightness must both be at least 128 to select a pixel; gray is not a brightness gradient.
The mask and switched texture are selected together by the rule's `when` condition. To vary
only the glow, use the same color texture in masked and unmasked rules with different conditions.

Masks are read and partitioned once during model baking. The renderer caches the resulting
lit/unlit geometry; the regions share edges rather than overlaying a second face. There is no
per-tick pixel scan, and no additional overlay model is necessary. The mask must be a single
frame, at most 256 by 256 pixels and at most 4096 merged regions. Source faces need rectangular,
non-degenerate UVs within the texture; ordinary cube-front models and their facing rotations
meet this requirement. Masked faces keep the base render layer and do not emit world light.

### Variables and conditions

Use the actual processor, item-group, tank and energy IDs from the machine definition:

| Component prefix | Variables | Meaning |
| --- | --- | --- |
| `processors.<id>` | `running`, `paused` | Boolean activity/manual pause; completion ticks remain running. |
| `processors.<id>` | `status` | Text: `idle`, `running`, `stalled`, `blocked`, `held`, `paused`. |
| `processors.<id>` | `progress` | Fraction 0–1; retained during a pause, 1 on completion, 0 without a cycle. |
| `inventories.<group>` | `count`, `fill`, `empty`, `full` | Total item count, mean slot fullness, and booleans. Fullness respects slot and item stack limits. |
| `tanks.<tank>` | `amount`, `capacity`, `fill`, `empty` | Fluid amounts in mB, fraction 0–1, and boolean emptiness. |
| `energy.<id>` | `stored`, `capacity`, `fill` | FE amounts and fraction 0–1. |

Conditions support booleans, numbers, quoted text, parentheses, `!`, `&&`, `||`,
`==`, `!=`, `<`, `<=`, `>`, `>=`, and arithmetic `+ - * /`. Escape `&` and `<` in XML.
Use `${tanks.input/0.fill}` for IDs containing slashes, hyphens or colons. Division by
zero produces zero. Conditions must return a boolean; unknown variables and type
mismatches fail at startup with the XML source location. Numbers use double precision,
so use fill ratios rather than exact comparisons of very large FE totals.

Parts inherit the block's facing rotation and are additive. Use complementary conditions
to swap geometry. The part's model owns its textures, render type and emissive face data;
an illuminated strip can use NeoForge `neoforge_data` with `block_light: 15`,
`sky_light: 15`, `ambient_occlusion: false`, and `shade: false` on its element.
Keep overlay faces slightly offset to avoid z-fighting. Emissive faces do not emit world light.

With parts or face-texture rules present, the generated `block/<machine>` model uses the
`mmdlib:conditional_machine` loader and references `block/<machine>_base` plus each part.
For `cube-front`, the generated base is a cube; for `model`, it inherits the authored
model named in XML. Override the **base** model to customize the casing; overriding the root model bypasses
the generated composition. `base` is a reserved part ID. Items display only the base.
Machines without conditional appearance keep their existing generated models and do not sample variables.

Only referenced values are subscribed and sent to tracking players, including their initial
chunk snapshot, independently of menus. Component change notifications invalidate cached values
and schedule one update for the next server tick; multiple notifications coalesce. There is no
repeating appearance tick or getter polling. Reading a clean snapshot, including one for a newly
tracking player, reuses cached values without consuming any pending broadcast. Client snapshots
are immutable; identical snapshots skip condition evaluation, and chunk geometry is invalidated
only when an appearance condition changes result. Processor activity and progress have separate
signals: a running-only indicator does no appearance work for progress increments or energy use.
Variables that actually change each tick can still produce updates each tick when referenced.
These are static conditions; transforms, interpolation and animations are not implemented.
Keep conditions in the machine XML: changing predicates only in a resource-pack model would
not change the server's subscriptions or the client's invalidation rules.

### Java components

Implement `VisualVariableProvider` or use a component adapter. Declare each local name,
its typed default, and a server-side getter, then compose providers under stable prefixes:

```java
var heaterChanges = new ChangeSignal();
VisualVariableProvider heater = vars -> vars.observedBy(heaterChanges)
    .add("temperature", 0.0, this::temperature)
    .add("ready", false, this::ready);
var variables = new VisualVariables.Builder()
    .component("custom.heater", heater)
    .component("processors.main", processor)
    .build();
var visuals = new MachineVisualState(variables,
    List.of("$custom.heater.ready && $processors.main.running"));
// After a component mutation (not from a polling loop):
heaterChanges.changed();
```

`RecipeProcessor` implements the provider contract. `BuiltinVisualVariables` supplies
item, tank and energy adapters. This is an instance-level composition API, with no global
provider registry and no renderer-specific component type switches. Declarations are fixed
for the instance; duplicate names, non-finite numbers and changes in value type are rejected.
The current bounds are 256 variables, 256 characters per name/text value, and 2048 characters
per condition. Custom providers currently attach through Java; XML assembles the built-ins.

`ChangeSignal` lives in `api.util`; component listeners are separate from storage persistence
callbacks. A getter declaration without `observedBy` must be explicitly invalidated with
`variables.changed("fully.qualified.name")` after changes. Getters are read-only. Component
schemas are stable for the lifetime of an instance; reconnecting a removed owner resamples them.

For a Java machine, call `visuals.start(scheduleOnce)` when the server-side owner loads. The
scheduler must defer a callback that calls `visuals.flush(this)` until mutations have settled;
XML machines use a scheduled block tick with a one-tick delay. Call `visuals.stop()` when the
owner is removed/unloaded to detach subscriptions. No repeating tick hook is needed. Write
`visuals.write()` into `saveClientData`, apply it with `visuals.read(tag, this)` in
`loadClientData`, and expose `visuals.modelData()` from `getModelData`. Do not persist these
snapshots as inventory data. A hand-authored `mmdlib:conditional_machine` model supplies
`base` (a model object), `variables` (name-to-default values), and optional `parts` (objects with
`id`, `when`, and `model`). Optional `face_textures` entries contain `face`, `when` and
`texture`, and optionally `emissive_mask`; the texture and mask names refer to variables in
the root model's `textures` object, without `#`.
Its declarations and conditions must match the Java subscriptions.
Getters are never invoked on the rendering thread.

## Machine features and drawers

Use `<feature id="…" type="namespace:path"/>` to install a feature. An abstract
machine can declare a mod's common features and let its children override individual
settings by ID. An override can omit `type`. Use `enabled="false"` on the feature
to disable it, or on its nested `<drawer>` to hide its drawer while retaining the
feature's behavior. The drawer also accepts `edge="left|right"`,
`anchor="top|bottom"`, and an integer `order`. Lower order values sit closer to
the anchor. Drawer attributes inherit individually.

```xml
<machine xmlns="https://moddev.zone/mmdlib/machine" version="1"
         abstract="true" extends="mmdlib:base_powered_machine">
  <feature id="backpack" enabled="false"/>
  <feature id="redstone" default-mode="pause-while-powered">
    <drawer enabled="false"/>
  </feature>
  <feature id="upgrades" gearbox="false">
    <drawer edge="right" order="5"/>
  </feature>
</machine>
```

This base removes Backpack, keeps a capacitor socket and its drawer, and pauses
processing when a signal of 1–15 reaches any face. The redstone drawer can be
re-enabled by a child. The default redstone mode is `ignore`. A saved face
configuration takes precedence over the default.

| Feature type | ID in MMDLib's bases | Drawer or behavior |
| --- | --- | --- |
| `mmdlib:info` | `info` | Screen popouts with `kind="info"` |
| `mmdlib:stats` | `statistics` | Machine statistics |
| `mmdlib:curios` | `curios` | A player's available Curios equipment |
| `mmdlib:backpack` | `backpack` | A player's available equipped containers |
| `mmdlib:side_config` | `automation` | Side configuration for machines with configurable resources |
| `mmdlib:redstone` | `redstone` | Redstone input, output and comparator configuration |
| `mmdlib:upgrades` | `upgrades` | Upgrade sockets and their screen layout |
| `mmdlib:popout` | | Warning and error popouts declared in the screen |
| `mmdlib:side_tab` | | Side tabs declared in the screen |

The common machine base declares Info, Statistics, Curios, Backpack, and Redstone.
Redstone defaults to ignoring input and uses any saved face settings on load.
The powered preset adds Side Configuration and Upgrades. A machine without an inherited
Redstone feature can still opt in through the version-1 `<redstone enabled="true"/>` shorthand.

Mods can register a feature type, its allowed XML attributes, and a per-machine
factory using `MachineFeatureTypes.register` on both sides. The factory returns a
`MachineFeature` whose key is the XML feature ID. To contribute drawers, also
implement `MachineFeatureDrawers` and return common-side drawer definitions. The
usual client drawer factory and menu component registrations handle rendering and
server interactions.

### Upgrading existing XML machines

Side Configuration, Statistics, Curios, and Backpack now require a matching
feature, declared on the machine or inherited from a base. For an existing machine
with configurable resources that inherits only `mmdlib:base_machine`, add this
line inside `<machine>` or in a shared base to retain its Side Configuration drawer:

```xml
<feature id="automation" type="mmdlib:side_config"/>
```

`mmdlib:base_powered_machine` already declares this feature.

For standalone XML definitions, also add the declarations for the other drawers
you want to retain. Both MMDLib machine bases already supply these features:

```xml
<feature id="statistics" type="mmdlib:stats"/>
<feature id="curios" type="mmdlib:curios"/>
<feature id="backpack" type="mmdlib:backpack"/>
```

## Base machine and storage

The generic [`base_machine.xml`](../src/main/resources/mmdlib/machine/base_machine.xml)
provides block settings, the shared drawer features, recovery and the common screen
with generated tank fills. It declares no storage. The powered base extends it:

```xml
<machine xmlns="https://moddev.zone/mmdlib/machine" version="1" abstract="true"
         extends="mmdlib:base_machine">
  <feature id="automation" type="mmdlib:side_config"/>
  <feature id="upgrades" type="mmdlib:upgrades"/>
  <storage>
    <energy id="energy" capacity="100000" input-rate="1000" output-rate="0" color="energy"/>
  </storage>
  <groups>
    <group id="energy" storage="energy" mode="input"/>
  </groups>
  <screen xmlns="https://moddev.zone/mmdlib/screen" extends="mmdlib:base_powered_machine"/>
</machine>
```

The Java runtime follows the same split: `BaseMachine` owns the common lifecycle;
`BasePoweredMachine` adds an FE buffer for existing Java machines. XML machines use
`DefinedMachineEntity`, allocating an FE buffer only when `<energy>` is declared.

Machine and screen definitions have separate namespaces of IDs, so these two
`mmdlib:base_powered_machine` resources serve different purposes. The machine
inherits common configuration; its screen inherits the reusable visual template.
Abstract machines register nothing. Single-valued sections (`items`, `fluids`, `energy`,
`recipe-type`, `processor`, and the other machine sections) merge by element name,
so a child may change their IDs. Repeated slots/groups merge by element name and
`id`; fills merge by `name`. A child can override just the energy capacity while
retaining the base rates. Generator and fill elements replace their inherited
counterparts completely. Unnamed screen siblings remain in order: inherited
content first, followed by child content. Duplicated single-valued sections in
one file are errors, even if they have different IDs.

Numbers use locale-independent syntax with a dot decimal separator, such as
`hardness="3.5"`. Invalid hardness values and resource locations report the source
file, line, attribute and value, including when authored in an inherited base.

Each item resource group has its own physical `ItemStorage`. Generated screen fills use an
`InventoryElement` named after that group, with local `ItemSlotElement` indexes starting at zero.
The machine retains a combined capability view for external automation and legacy callers;
recipe groups operate on the independent handlers.

`<slots id="input" count="2" role="input"/>` creates stable member IDs `input/0`
and `input/1`, plus a recipe/automation group named `input`. Growing the count
retains those identities. `<slot id="catalyst" role="input"/>` creates one member
with exactly that ID; add it to an explicit group:

```xml
<groups>
  <group id="catalysts" storage="items" members="catalyst" mode="input" color="#568bd8"/>
</groups>
```

Both forms can coexist. Each item member belongs to exactly one group. Explicit
groups can configure the mode/color of an automatic group without changing its
membership. Roles are `input`, `output`, `storage`, and `manual`; automatic group
modes are respectively `input`, `output`, `both`, and `disabled`. A group cannot
grant automation permissions that its members' roles prohibit. Slot `limit`
defaults to 64. When `<items>` is present it must contain 1–54 slots overall.
Omit `<items>` entirely for fluid-only machines; no dummy inventory is created.
Enabled upgrades may add manual component sockets for the GUI, but a machine
with only manual slots does not advertise an item capability. Machines with
automatable item slots expose their full stable slot numbering.

For manual component storage that must not appear as a coloured automation
group, use `<slots id="upgrades" count="11" role="manual" limit="1"
automation="false"/>`. This flag defaults to `true` and requires `role="manual"`.
It removes the side-configuration entry, colour selectors and automation addons,
while preserving the named inventory, stable slot IDs, saved items and internal
recipe group. Generated screens render that inventory without a coloured wrapper;
custom screens can place its slots normally. Explicit group overrides retain the
flag. Ghost inventories do not accept this attribute.

The runtime supports an optional item storage, an optional fluid storage, an optional energy
buffer named `energy`, and zero or more processors. Recipe processors reference a
`<recipe-type>`; custom processors supply a Java class. Declare several processors
for parallel lanes (see [Several processors per machine](#several-processors-per-machine)),
or omit `<recipe-type>` and `<processor>` for a plain tank or storage block. Storage-only machines do not apply recipe admission filters,
register JEI catalysts, or generate processor progress/buttons in the base screen.
Without a processor, item and tank roles must be `storage` or `manual`; `input`
and `output` require a processor to consume or produce their contents.
Java consumers can query `MachineDefinition.hasProcessor()`, use
`processingType()` for an optional recipe type, or call `processes(typeId)` for
a null-safe type match. The existing nullable `recipeType()` accessor and
constructor signatures remain available for compatibility; every constructor
rejects a mismatched recipe type/processor pair immediately. Custom XML machine
screen loaders should pass `MachineScreenGenerators.forMachines(definitions)`
to `ScreenLoader.load` to provide both generators and contextual default filters.

For example, this tank needs neither item slots nor a recipe:

```xml
<machine xmlns="https://moddev.zone/mmdlib/machine" version="1"
         extends="mmdlib:base_machine" name="Fluid Tank">
  <appearance preset="cube-front" front="minecraft:block/iron_block"
              side="minecraft:block/iron_block" top="minecraft:block/iron_block"/>
  <storage>
    <fluids id="fluids">
      <tank id="contents" role="storage" capacity="4000"/>
    </fluids>
  </storage>
</machine>
```

Energy automation
uses the `energy/input` group. Item storage IDs `energy`, `features`, `automation`,
`redstone_control`, `redstone_mode`, `id`, `components`, `mmdlib_features`, and
`mmdlib_machine` are reserved. Input-mode item and fluid groups are automatically linked to
the processor's recipes; an explicit `filter-inputs` list must name those groups.
Processor `name` optionally overrides the displayed machine name.

A processor can also have sounds, given as sound event IDs:

* `running-sound` loops at the machine for every player nearby while a cycle runs,
  and stops when the cycle finishes, stalls or pauses, or the machine is removed.
* `finish-sound` plays once at the machine each time a cycle completes.

```xml
<processor id="crusher" recipe-type="example:crushing"
           running-sound="example:machine/crusher_run"
           finish-sound="example:machine/crusher_done"/>
```

Sounds and the cycle handlers below belong to recipe processors. A
[stored custom processor](#stored-custom-processors) (`class`) has no recipe
cycles, so loading fails if it names any of `running-sound`, `finish-sound`,
`on-start` or `on-finish`.

Any sound in a `sounds.json` works; to declare your own sound events, see
[sound events](definition-loading.md#sound-events). A looping sound's `.ogg` should
loop cleanly.

A processor can also run handlers, named by callback ID:

* `on-start` runs when the processor starts a new cycle: a `machine-cycle-start`
  handler. Resuming a paused or saved cycle does not count.
* `on-finish` runs when a cycle has finished and placed its outputs: a
  `machine-cycle-finish` handler.

```xml
<processor id="crusher" recipe-type="example:crushing"
           on-start="example:crusher_started" on-finish="example:crusher_done"/>
```

Both run on the server and receive a `MaterialEventContexts.MachineCycle`: the
machine's block entity, its level and position, the machine definition's ID, and
the cycle's recipe ID and length in ticks. Register a handler in code with
`MaterialExtensions.GLOBAL.events().registerCallback(id,
MaterialEventTypes.MACHINE_CYCLE_FINISH, cycle -> ...)`, in an extension file
(`"type": "machine-cycle-finish"`, a `public static void method(MachineCycle)`), or
from a [CraftTweaker script](crafttweaker.md#machine-handlers). Machines load after
extension files, code and scripts have registered their handlers; a machine naming
an ID nobody registered, or a handler of the other event, fails loading with the
machine's ID.

Stable storage IDs, processing reservations and side settings survive saves.
Displaced resources use `mmdlib:machine_recovery_capsule`; use a capsule on an XML
machine to restore compatible items, fluids and energy. Overflow and unknown resource
entries remain in the capsule.

### Inline colors and the default palette

Automatic groups accept `color` directly on `<slots>`, `<tank>`, `<tanks>` and
`<energy>`. Use a palette name or a six-digit `#RRGGBB` color; both resolve to the
same RGB value used by automation controls, resource highlights and generated
inventory outlines. Colors are presentation only: a name never changes IO rules
or fluid filters. These names apply to **machine XML**; handwritten screen XML
keeps its existing color syntax.

```xml
<storage>
  <energy capacity="32000" input-rate="128"/>
  <items id="items">
    <slots id="output" count="4" role="output" color="output.primary"/>
  </items>
  <fluids id="fluids">
    <tank id="water" capacity="1000" role="input"
          fluid="minecraft:water" color="fluid.primary"/>
    <tank id="lava" capacity="1000" role="input"
          fluid="minecraft:lava" color="fluid.secondary"/>
  </fluids>
</storage>
```

This example inherits the energy ID and zero output rate from
`mmdlib:base_powered_machine`. No `<groups>` section is needed: each declaration
already supplies its group's ID, membership, role and color.

The default palette uses blue/violet/rose for item inputs, cyan/green/gold for
item outputs, blue/amber/violet for fluids, and coral for power:

| Name | RGB | Intended use |
| --- | --- | --- |
| `input.primary` | `#568BD8` | Main item input |
| `input.secondary` | `#A184CE` | Additional item input |
| `input.tertiary` | `#CF84AA` | Third item input |
| `output.primary` | `#4DC6D8` | Main product |
| `output.secondary` | `#83B967` | Secondary product |
| `output.tertiary` | `#D9BB62` | Further output/byproduct |
| `fluid.primary` | `#508EE0` | First fluid group; useful for water/coolant |
| `fluid.secondary` | `#EE963C` | Second fluid group; useful for lava/fuel |
| `fluid.tertiary` | `#9C83CF` | Third fluid/reagent group |
| `energy` | `#D85B5B` | Power |
| `storage` | `#8C9EAC` | Bidirectional item buffer |
| `manual` | `#AAA0B7` | Manual-only items |

Names are case-sensitive. Any name may be used on any group, and hex digits may
be upper- or lowercase. Unknown names and malformed hex fail at startup with the
authored file, line and value, including errors in inherited definitions.

With `color` omitted, input and output item groups advance independently through
their three variants in resolved declaration order and repeat after the third.
Fluid groups use their own sequence, irrespective of input/output role. Explicitly
colored groups still occupy their position in that sequence. A `<slots count="4">`
or `<tanks count="2">` is one group and receives one color, not one per member.
Bidirectional and manual item groups use `storage` and `manual` respectively.
Explicit names pin a color even when group order changes. Fluid identity does not
select colors automatically.

An explicit `<group color="...">` accepts the same names and overrides an inline
color; omitting its color preserves the inline/default choice. Inheritance merges
inline attributes normally. Explicit groups remain useful for grouping standalone
`<slot>` entries or overriding automation mode. A standalone `<slot>` has no
automatic group, so its color belongs on that explicit group.

### Group display names and localization

Set `name` on `<slots>`, `<tank>`, `<tanks>`, or `<energy>` to supply an English
display name independently of its stable `id`:

```xml
<tank id="water" name="Water Catalyst" capacity="1000" role="manual"
      fluid="minecraft:water" automation="false"/>
<slots id="input" name="Material Selection" count="1" role="input" type="ghost"/>
<slots id="output" name="Products" count="4" role="output"/>
```

Each group gets the translation key `<namespace>:<machine-path>.group.<group-id>`.
For example, `example:mixer.group.water` defaults to
`Water Catalyst`. The generated low-priority `assets/<namespace>/lang/en_us.json`
contains these defaults. Language files in a mod or resource pack can override them.
For example, add this entry to `assets/example/lang/ro_ro.json` for Romanian.

```json
{"example:mixer.group.water": "Catalizator de apă"}
```

Names remain translatable components, so the viewer's language selects the text.
Without `name`, the default is the group ID (`Energy` for power). A `<tanks>` group
shares its name across its tanks. Manual tanks retain their names even with
`automation="false"`; naming does not enable automation. Ghost names appear in
generated slot tooltips. A standalone ghost `<slot>` also accepts `name`; for a
standalone real `<slot>`, put the name on its explicit `<group>` instead.

Names inherit normally. An explicit `<group name="...">` overrides an inline
name; omitting it preserves the inline/default name. Blank names are rejected.
Inheritance generates translation keys for the concrete child machine. IDs,
recipe references, storage keys and automation behavior are unaffected.

### Manual tanks

For a tank that players fill through its screen gauge but automation must not
access or configure, use `role="manual" automation="false"`:

```xml
<tank id="water" capacity="1000" role="manual"
      fluid="minecraft:water" automation="false"/>
```

`automation` defaults to `true` on `<tank>` and `<tanks>`. Setting it to `false`
requires `role="manual"`, removes the automation group and side-configuration
highlight, and keeps a recipe group with the declared ID. Screen gauges, saved
contents, fluid filters and recipe reservations still work. Use `"consumed": false`
on that recipe input when the fluid must remain in place. Manual filling uses the
screen gauge; pipes and bucket interactions on the block cannot access these tanks.

The library base declares its energy color inline, so a child can override it with
`<energy color="#FF8844"/>`. It retains the uncolored energy group declaration for
compatibility with existing partial group overrides. Existing explicit group hex colors remain supported.
Uncolored machines adopt this palette; storage identities and capacities do not
change. Java consumers can use `MachineColors.parse(...)` and the immutable
`MachineColors.palette()` map from `zone.moddev.mc.lib.machine.definition`.

## Simple Lava Furnace

[`simple_lava_furnace.xml`](../src/companion/resources/mmdlib/machine/simple_lava_furnace.xml)
extends `mmdlib:base_machine`, with one input slot, one output slot and this storage:

```xml
<fluids id="fluids">
  <tank id="fuel" capacity="8000" role="input" fluid="minecraft:lava"/>
</fluids>
```

There is no base fluid machine. The furnace owns its tank definition and has no FE
buffer or FE capability. Right-click it with a lava bucket or fill it through its
fluid capability. The generated gauge and side controls use the `fuel` group.
Wrong fluids are rejected; a failed bucket interaction does not spill fluid into the world.

Generated gauges also support cursor containers: left-click pours into the selected tank;
right-click fills the container from that tank. Players can drain input tanks, while reserved
fluid and output space remain protected. The shared gauge behavior also applies to handwritten
screens using `<fluid-tank tank="0" length="3s"/>`. Both create `FluidTankElement`, which owns
its snapshots, tooltips and transfers; machine classes only expose storage through `screenFluids()`.

Generated tank tooltips show the resource group name, current amount/fluid (or
`Empty`), and accepted fluid names. Carry a filled fluid container on the cursor
to see a blue `Accepts Lava in Bucket` or red `Doesn't accept Water in Tank` line.
Modded containers use their display name; empty containers add no compatibility
line. The server evaluates each viewer's carried stack against the tank's role,
recipe filter and current fluid, using simulation only. Acceptance describes
fluid compatibility, not free capacity. These lines update when recipes reload.

Both `<tank>` and `<tanks count="2">` create automatic groups. The latter expands
stable tank IDs to `fuel/0`, `fuel/1`, etc. Capacity is per tank, in mB, and must be
positive. Declare 1–16 tanks per fluid storage. The optional `fluid` attribute names
one registered fluid; omit it to allow any fluid accepted by the recipe filter.
Roles are `input`, `output`, `storage` or `manual`, as for slots. Explicit fluid
`<group>` entries may override an automatic group's mode/color, but cannot regroup
its members. Item, fluid and energy group IDs must be distinct. Storage IDs must be
distinct and cannot use the lifecycle's reserved keys. An explicit `filter-inputs`
list includes fluid input groups: the furnace uses `filter-inputs="input fuel"`.
Fluid products, reservations, stable IDs, save/load, recovery and side automation
use the same machinery as Java machines. Paid automation requires an FE buffer;
free automation also works on machines without one.

The generic base includes `<fill name="tanks" generator="mmdlib:tanks"/>`.
An explicit `<fill name="tanks">…</fill>` replaces it (including an empty fill).
Generated gauges bind `#getTankFluid(0)` and `#getTankCapacity(0)`, then index 1,
and so on. Indexed references call a public instance getter with one fixed
nonnegative `int` argument on the server; its result is synchronized like an
ordinary getter. Invalid tank indexes fail startup screen validation.

### Smelting and energy-to-fluid recipe adapters

The furnace selects its mod-owned generator:

```xml
<generator class="zone.moddev.mc.companion.recipe.LavaSmeltingRecipes"/>
```

MMDLib's `SmeltingRecipeGenerator` adapts all existing `SmeltingRecipe` entries,
including recipes added by mods/datapacks. It preserves the input ingredient,
output stack (including count/components), and cooking duration. This includes
non-ore smelting, such as sand to glass. Furnace experience rewards are not copied.
The optional `input-group`, `output-group`, and `energy-group` default to `input`,
`output`, and `energy`; `energy-per-tick` defaults to 20.

The companion's [`LavaSmeltingRecipes`](../src/companion/java/zone/moddev/mc/companion/recipe/LavaSmeltingRecipes.java)
subclasses this generator and wraps its output. It replaces FE with lava before
emitting recipes for validation and publication. Optional `fluid-group` defaults
to `fuel` and `energy-per-mb` defaults to 40. Thus a 200-tick vanilla recipe costs
100 mB lava and yields the original one ingot. Generated IDs have the form
`<machine-type-namespace>:generated/<machine-type-path>/smelting/<source-namespace>/<source-path>`.
Authored recipes can override these IDs; `/reload` rebuilds them from current recipes.

The same pattern works with `OreToIngotGenerator` directly:

```java
public final class LavaOres extends OreToIngotGenerator {
  @Override
  public void generate(RecipeGenerationContext ctx, MachineRecipeOutput output) {
    long rate = ctx.properties().longValue("energy-per-mb", 40, 1, Long.MAX_VALUE);
    var lava = ctx.registries().lookupOrThrow(Registries.FLUID)
        .getOrThrow(Fluids.LAVA.builtInRegistryHolder().key());
    super.generate(ctx.withProperties(ctx.properties().without("energy-per-mb")),
        (id, recipe) -> output.accept(id, RecipeTransforms.energyToFluid(
            recipe, "fuel", HolderSet.direct(lava), rate)));
  }
}
```

Use holders from the context's registry lookup: reload candidates may have a
different holder owner from the globally registered fluid.
`GeneratorProperties.without(...)` removes only the subclass's custom options so
its parent still rejects misspelled options. `RecipeTransforms.energyToFluid`
sums all energy inputs with overflow checks, removes them, and adds one fluid
input using `ceil(total FE / FE per mB)`. It preserves other inputs, outputs and
duration. Recipes with no FE inputs remain unchanged. This ore subclass retains
the ore generator's default 1 → 2 yield and hardness/tool scaling; the furnace's
smelting adapter preserves the existing smelting yield instead.

## Generated screen fills

The generic base screen supplies player inventory, a processor button,
side/redstone controls, Info and Statistics. The powered screen adds the power gauge. Its machine-specific region is:

```xml
<placeholder name="machine" generator="mmdlib:processing"/>
```

`mmdlib:processing` places input groups on the left, a progress arrow in the
middle, output groups on the right, and storage/manual groups below. Groups and
their members retain definition order within each category. Slot IDs and group
highlights are derived automatically. The processing cluster is centered in the
area before the base template's energy gauge. Generated processor arrows open
their recipe type in JEI when clicked. SimpleCrusher needs no `<screen>` or
`<fill>` of its own.

Generated arrows show a warning badge and a red **Output blocked** tooltip
when a ready recipe cannot place its products. Set `processor-key` on an authored
`<progress>` element to link it to the same warning.

Use machine-level `<parts>` to declare resources and processors in the order they
should appear in the generated screen.

```xml
<parts>
  <tank id="raw_input" name="Input" role="input" capacity="4000"/>
  <processor id="filter" recipe-type="example:filtering"/>
  <inventory id="solids" name="Solid Output" count="9" role="output"/>
  <tank id="filtered_output" name="Liquid Output" role="output" capacity="4000"/>
  <energy/>
</parts>
```

An inventory takes the same storage attributes as `<slots>`. It defaults to one
slot and three display columns. Set `columns` to change its width. A tank takes
the usual storage attributes and an optional `tooltip` translation key. Use
`<tanks count="…">` to show a group of tanks together. A processor uses the same
attributes as a top-level processor. An empty `<energy/>` places the inherited
energy gauge. Supply the usual energy attributes on it to define energy storage
there as well.

The loader reuses the inherited item and fluid storage IDs, with `items` and
`fluids` as defaults. Keep part IDs stable for save data and recipe bindings.
A child that declares its own `<parts>` supplies a new row while inheriting
storage and processors under the usual machine inheritance rules.

Use a machine-level `<layout>` when the controls should reference declarations
that already live elsewhere. Declare one row per machine XML using either
`<parts>` or `<layout>`.

```xml
<layout>
  <tank ref="raw_input"/>
  <processor ref="filter"/>
  <inventory ref="solids" columns="3"/>
  <tank ref="filtered_output"/>
  <energy/>
</layout>
```

Entries appear from left to right. `tank`, `processor`, and `inventory`
reference their existing machine IDs. An inventory can reference an item group
or ghost inventory and defaults to three columns. A tank accepts an optional
`tooltip` translation key. `energy` shows the machine's energy gauge.

The layout supplies the machine, tank, and energy regions of the standard
screen. Only the controls listed in the layout appear in that row. A derived
machine inherits the layout or replaces it as a whole. Use `<layout/>` to
restore the screen's usual fills.

A machine can replace that region:

```xml
<screen xmlns="https://moddev.zone/mmdlib/screen">
  <fill name="machine">
    <hbox spacing="6">
      <slot id="ore" index="0"/>
      <progress value="#getProgress" max="#getTime"/>
      <slot id="ingot_a" index="1"/>
      <slot id="ingot_b" index="2"/>
    </hbox>
  </fill>
</screen>
```

This screen inherits `extends` from the machine base. To replace the generator
instead, use `<fill name="machine" generator="example:custom"/>`. An explicit
fill always replaces the template's default, including an empty fill. The nearest
fill in the inheritance chain wins. Extra attributes are allowed only when a
generator is present, and that generator validates its own options. Literal fills
and placeholders reject unknown attributes even when later overridden.
A generator cannot have literal children,
and required placeholders cannot also have defaults.

Custom screen templates can use these fragment generators on their placeholders:

| Generator | Options | Content |
| --- | --- | --- |
| `mmdlib:processing` | None | Complete processor region, excluding inherited frame/controls |
| `mmdlib:resource-groups` | `role="input\|output\|storage"`, optional `columns="1..9"` (default 3) | Slots for matching groups; storage includes manual groups |
| `mmdlib:processors` | None | The processor's progress arrow, or nothing without a processor |
| `mmdlib:tanks` | None | One indexed fluid gauge per tank, in declaration order |

Register custom namespaced builders with `MachineScreenGenerators.register`
before definitions load. A builder receives the resolved `MachineDefinition`
and the chosen placeholder/fill `ScreenReader.Node`, including custom attributes.
It returns ordinary screen nodes. The normal schema, layout and getter checks
run after expansion, followed by validation of slot indices and processor keys
against the machine. Literal fills use the existing screen XML syntax; a
`<slots ref="..."/>` screen shorthand is not part of this implementation.

## Recipe generators and authored recipes

`<generator class="..."/>` names a public, concrete class implementing
`MachineRecipeGenerator`, with a public no-argument constructor. All other
attributes become immutable custom properties. The generator validates and
interprets its own options; there is no global list of recipe generator options.

```java
public void generate(RecipeGenerationContext context, MachineRecipeOutput output) {
  var p = context.properties();
  p.requireOnly("input-group", "output-group", "energy-group", "time", "energy");
  output.accept(
      ResourceLocation.fromNamespaceAndPath(context.recipeType().id().getNamespace(),
          "generated/my_recipe"),
      MachineRecipeBuilder.recipe(context.recipeType())
          .inputItems(p.requiredString("input-group"), Ingredient.of(Items.COBBLESTONE), 1)
          .inputEnergy(p.requiredString("energy-group"), p.requiredLong("energy", 1, Long.MAX_VALUE))
          .outputItem(p.requiredString("output-group"), new ItemStack(Items.GRAVEL))
          .time(p.requiredInt("time", 1, Integer.MAX_VALUE))
          .build());
}
```

The context supplies the declared `recipeType()`, registry lookup `registries()`,
staged item/block `tags()` for the current reload, authored `recipes()`, and `properties()`.
Use `tags().ingredient(tagId)` to build an ingredient from that reload's item tag
members rather than consulting previously bound tags. It has no live block entity
or inventory. The resulting recipe names logical input, energy and output groups;
the shared processor handles selection, reservations, progress and completion.

Generation runs once per declared recipe type on initial server load and every
reload, after vanilla recipes and staged tags are ready. A fresh generator
instance builds a fresh recipe set. Emitted IDs must use the recipe type's
namespace. Outputs are codec-validated and copied, and group resource kinds are
checked against every XML machine using the type. Duplicate generated IDs fail
the reload. An authored recipe with the same ID replaces the generated one.
Generator failure prevents publishing the candidate recipe manager; a successful
reload synchronizes ordinary machine recipes to clients.

CraftTweaker recipe scripts can add and remove a declared type's recipes too, with
CraftTweaker's own `<recipetype:...>` manager or the typed
`mods.mmdlib.MachineRecipeBuilder`; see [CraftTweaker machine recipes](crafttweaker.md#machine-recipes).
A `#loader mmdlib` script can also be the generator itself, named through
`zone.moddev.mc.lib.compat.CraftTweaker.ScriptRecipeGenerator` with a `script`
attribute; see [CraftTweaker recipe generators](crafttweaker.md#recipe-generators).

`OreToIngotGenerator` matches `c:ores/<metal>` with `c:ingots/<metal>`, including
metals from other installed mods. Empty/unmatched tags are skipped. It consumes
one ore and produces two ingots; these are generator defaults, independent of
inventory size. There are no `input-count` or `output-count` properties.

All properties are optional; the declaration needs only `class`. Code defaults are:

| Property | Default | Meaning |
| --- | --- | --- |
| `input-group` | `input` | Item group consumed by the recipe |
| `output-group` | `output` | Item group receiving the ingots |
| `energy-group` | `energy` | Energy group supplying the recipe cost |
| `time` | `100` | Base processing ticks, positive integer |
| `energy` | `2000` | Base total FE cost, positive integer |
| `preferred-mods` | `minecraft;mmdlib` | Ordered, semicolon-separated output namespaces |
| `tool-level-ratio` | `0.0` | Additional cost multiplier per required tool level |
| `hardness-level-ratio` | `0.0` | Additional cost multiplier per block hardness unit |

For multiple ingot choices, the first available preferred namespace wins, then
registry ID order breaks ties. Unlisted namespaces follow all preferred ones.
For example, `preferred-mods="my_metals;minecraft;mmdlib"` prefers your mod's ingot.
Empty entries, duplicate namespaces, invalid numbers and overflowing costs fail
with the definition's source location.

Both time and energy use the same multiplier, rounding each final amount up:

```text
multiplier = 1 + toolLevel * tool-level-ratio + hardness * hardness-level-ratio
ticks = ceil(time * multiplier)
total FE = ceil(energy * multiplier)
```

`.10` means an additional 10% of the base cost per level/unit, without compounding.
Set these options on `<generator>`, not `<processor>`:

```xml
<generator class="zone.moddev.mc.lib.machine.recipe.generation.OreToIngotGenerator"
           hardness-level-ratio=".10"/>
```

For example, tool level 2 with `tool-level-ratio=".10"` and no hardness scaling
costs 120 ticks and 2,400 FE using the defaults. Both ratios at `0.0` leave costs unchanged.
Calculations use `double`. Values within four floating-point steps of an integer
are snapped to that integer before rounding up, so `100 * 1.1` costs 110 rather
than 111 ticks. Non-finite or out-of-range results are rejected; unchanged costs
retain their exact integer value.

Ratios must be finite and nonnegative. Tool levels use the current reload's block
tags: wood/no tier requirement = 0, stone = 1, iron = 2, diamond = 3, netherite = 4,
and blocks rejecting netherite = 5. The generator reads `needs_*_tool` and
`incorrect_for_*_tool` tags, rather than stale globally bound tags. These are vanilla
tier bands; custom tool tiers need to express their requirements in those tags.
Hardness is the block's default destruction time, without a world position or
state-specific overrides. Non-block items use level/hardness zero; when scaling
is enabled, unbreakable blocks are skipped.

With both ratios zero, recipe IDs are
`<type namespace>:generated/<type path>/ores/<metal>`; for example,
`mmdlib_companion:generated/simple_crushing/ores/iron`. Removing a tag on reload
removes its generated recipe. Enabling either ratio creates one recipe per ore
item, appending `/<ore namespace>/<ore path>` to the ID. Regular and deepslate ores
can then have different costs, and an authored override can target either variant.

You may omit `<generator>` and use only JSON, or combine both. An authored recipe
uses the declared type's normal codec:

```json
{
  "type": "mmdlib_companion:simple_crushing",
  "inputs": {
    "input": [{"items": {"item": "minecraft:cobblestone"}}],
    "energy": [{"energy": 2000}]
  },
  "outputs": {"output": [{"item": {"id": "minecraft:gravel", "count": 1}}]},
  "time": 100
}
```

### Reusable recipe inputs

Item and fluid inputs accept `"consumed": false`; omitted means `true`:

```json
"inputs": {
  "water": [{"fluids": "minecraft:water", "amount": 1000, "consumed": false}],
  "catalyst": [{"items": {"item": "minecraft:diamond"}, "count": 1, "consumed": false}]
}
```

These are real resources: the full amount must be present and is reserved while
the cycle runs, preventing extraction or use by another cycle. Completion releases
the reservation without extracting the reusable amount. Do not duplicate it in
`outputs`. It still occupies storage space, including when products share the
same group. Consumed and reusable inputs in one group require separate amounts.
Reservations survive save/load and are released on pause as usual. JEI labels
these inputs **Not consumed**. Energy is spent per tick and rejects `consumed: false`.

Ghost storage remains different: its sample only matches the recipe and represents
no real resource to reserve or consume, regardless of this flag.
JEI also labels ghost item inputs **Not consumed**, using the storage declarations.
For a recipe type shared by several XML machines, this automatic label applies only
to groups that are ghost inputs on every machine using that type.
Ghost samples and reusable items/fluids appear faded in a separate group before
the consumed ingredients in the default layout: `[ghosts] : [inputs] → [outputs]`.
The colon is omitted when there are no consumed ingredients. Custom XML grids retain
their own slot positions and sprites, with the same fading, fluid scale and tooltips.
When a fluid tag contains both source and flowing variants, the grid shows the sources.
Samples are display-only in JEI, while
real reusable resources are catalysts and remain available in usage lookups.
Fluid icons use a capacity rounded up to the next 1,000 mB: 250 mB fills one
quarter of a bucket, 100 mB one tenth, and 1,250 mB uses a 2,000 mB scale. This
applies to consumed inputs, reusable fluids and outputs; tooltips keep the exact amount.
Reusable-fluid tooltips explicitly say **Requires N mB** alongside **Not consumed**;
the ghost appearance does not remove or reduce that requirement.

### Several recipes in one JSON file

Use `mmdlib:machine_recipes` with a named `recipes` object in the usual recipe
directory. Each entry contains a complete machine recipe, including its `type`:

```json
{
  "type": "mmdlib:machine_recipes",
  "recipes": {
    "cobblestone": {
      "type": "mmdlib_companion:simple_crushing",
      "inputs": {
        "input": [{"items": {"item": "minecraft:cobblestone"}}],
        "energy": [{"energy": 2000}]
      },
      "outputs": {"output": [{"item": {"id": "minecraft:gravel"}}]},
      "time": 100
    },
    "gravel": {
      "type": "mmdlib_companion:simple_crushing",
      "inputs": {
        "input": [{"items": {"item": "minecraft:gravel"}}],
        "energy": [{"energy": 2000}]
      },
      "outputs": {"output": [{"item": {"id": "minecraft:sand"}}]},
      "time": 100
    }
  }
}
```

The companion ships this as `data/mmdlib_companion/recipe/simple_crushing/stone.json`.
Its recipe IDs are `mmdlib_companion:simple_crushing/stone/cobblestone` and
`mmdlib_companion:simple_crushing/stone/gravel`. Entry names are resource paths
(lowercase letters, digits, `_`, `-`, `.`, `/`), not array positions; reordering
entries preserves IDs. Renaming an entry changes its ID.

Entries may use different machine recipe types, including types registered in Java.
Nested bundles and vanilla crafting/smelting recipes are not supported inside a bundle.
NeoForge `neoforge:conditions` work on both the whole file and individual entries.
Only the resulting individual recipes are published, synchronized and shown in JEI.

Datapack priority replaces the entire file. An empty `recipes` object removes its
entries. Two authored definitions producing the same final ID are an error; this
includes a bundle entry colliding with a standalone file. Authored entries continue
to override generated recipes with the same ID. Bundles are expanded before recipe
generators run, so generators see the individual authored recipes.

Both standalone and bundled recipes are checked against every XML machine using
their type. Unknown groups and wrong resource kinds fail the candidate reload with
the recipe ID and machine ID. This validation also runs for types without a recipe
generator. A rejected reload leaves the previously active recipes intact.

Multiple machines can use a type declared by one XML definition. Repeated
declarations must agree on name, generator class and properties. A definition
referencing it with `declare="false"` must not supply a generator. Types registered
only by Java are not currently resolved by this XML loader.

The format supports recipe processors and mod-owned world-interaction processors,
optional FE/fluids and cube or authored-model appearances. Multiple processors per
XML definition and standalone loose content packs remain outside its scope.

## Stored custom processors

A machine can replace its recipe processor with a public, no-argument subclass of
`StoredProcessor`. Declare the class in the owning mod; omit `<recipe-type>` and
recipe-selection attributes. An empty `<storage/>` is valid.

```xml
<processor id="courier" class="example.CourierProcessor"/>
```

The constructor declares typed state keys and actions without accessing the world.
The loader constructs prototypes for validation as well as one instance per host.
`ProcessorMachine` supplies the level, position, block state and item/removal hooks.
Implement `canStart(ProcessorState, ProcessorMachine)` and
`ProcessState process(ProcessorState, ProcessorMachine, int deltaTicks)`.
The host currently supplies one simulation tick per call. It checks `canStart`
while idle; active, stalled or blocked work resumes without checking it again.
Returning `IDLE` completes the operation. `idle(...)` supports cooldown bookkeeping
even when starting is unavailable. Pause/host suspension stop both processing and
idle bookkeeping; declared actions remain available subject to their own guards.

Declare a key with `variables.define("occupied", Codec.BOOL, false)` and use
`state.get(key)` / `state.set(key, value)`. Simple keys must contain immutable
Boolean, numeric or short text values. The full overload accepts a defensive copier
and separate visual/client-sync flags for payloads such as NBT. All declared keys
persist; client snapshots omit keys whose sync flag is false.
Use `variables.update(...)` for placement or other lifecycle operations outside
processing/actions. Mutation outside an update operation is rejected. Updates batch
notifications and compare values; unchanged values do not invalidate bindings.
Batching does not roll back changes to the world or inventory if an operation fails.

Visual keys appear as `$processors.<id>.<key>` in existing model conditions and
button/shape conditions. `paused`, `held` and `status` are built in; `status` is the
stored uppercase process status, with pause/hold represented separately.
Bindings subscribe to their referenced keys, including UI-only keys. They reevaluate
after dependency changes rather than polling state getters each tick. Server-only
state changes still mark persistence dirty without scheduling client synchronization.
Feature networking sends a current client snapshot, not individual variable deltas.

Override `actions()` with stable namespaced IDs mapped to `ProcessorAction` values.
Each has a side-effect-free availability predicate and a handler receiving state,
machine and initiating player. Actions currently have no arguments. Return a
`ProcessorAction.Result`; an optional message is displayed to the player. The server
rechecks availability at invocation and batches the handler's state changes.
Unknown action IDs cannot invoke arbitrary methods.

```xml
<button id="release" processor="courier" on-click="example:release"
        enabled-when="$processors.courier.occupied &amp;&amp; !$processors.courier.paused"
        text="Release"/>
```

Custom processor actions and Boolean conditions are validated when loading the
screen. Disabled buttons stay visible with tooltips and reject activation on both
client and server. Omitting `enabled-when` leaves action availability in control.
Buttons without a processor target continue to use ordinary callback routing.

## Controller-owned extension blocks

Use `<extensions>` for extra blocks that belong to one machine. MMDLib registers
each block and generates its blockstate, model wrapper and mining tag. Inventory,
processors and saved data stay on the controller. An extension has no block
entity, standalone item or loot table.

For example, a cabinet with an `exhibit/0` slot can display the contents one
block above its controller. Put this section alongside the machine's own
`<appearance>` and `<storage>`.

```xml
<extensions>
  <extension id="case" offset="0 1 0" sound="glass">
    <appearance model="example:block/glass_case">
      <item-display mode="pedestal" slot="exhibit/0"/>
    </appearance>
    <shapes>
      <shape bounds="1 0 1 15 14 15"/>
    </shapes>
  </extension>
  <extension id="clearance" offset="0 2 0" collision="false"
             required-for-processing="true">
    <appearance invisible="true"/>
  </extension>
</extensions>
```

For `example:cabinet` the first block becomes `example:cabinet_case`. To keep
the ID of an existing block, supply `block="example:old_case"` and remove its
previous registration. Use the machine's namespace. Each local ID and registered
block ID must be unique within its respective scope.

Offsets are integer block coordinates relative to the north-facing controller.
Positive X points right, positive Y up and positive Z toward the back.
The offset, shapes, model and displays rotate together. Set `rotate="false"`
for a fixed world offset and orientation. MMDLib rejects a zero offset or
overlaps in any allowed facing.

| Attribute | Default | Effect |
|---|---|---|
| `collision` | `true` | Set to `false` to keep the selection outline while allowing passage. |
| `interaction` | `controller` | Forward right-clicks and wrench actions. Use `none` to disable forwarding. |
| `break` | `controller` | Player mining breaks the controller through its ordinary break path. Use `extension` to break only this part. |
| `pick-block` | `controller` | Pick the machine item. Use `none` to return no item. |
| `required-for-placement` | `true` | Block placement when the cell is unavailable. An optional part can be skipped. |
| `required-for-processing` | `false` | Set to `true` to pause processing whenever this part is absent. |
| `auto-repair` | `true` | Restore a missing part when its cell is free, including after loading an older save. |
| `hardness` | Controller hardness | Override the extension's breaking strength. |
| `sound` | `stone` | Choose `stone`, `metal`, `wood`, `glass` or `wool`. |

Use the same appearance declarations as on the controller. The extension
defaults to the `model` preset. It also supports `cube-front`, conditional
`<part>` and `<face-overlay>` elements, and `<face-texture>` on a cube.
These conditions use the controller's synchronized values even across distant
render sections. If the client stops tracking the controller, the extension
uses the default values until tracking resumes.
An invisible base can still carry displays. Shapes use 0–16 coordinates,
default to a full block and accept processor conditions. An unconditional
extension shape may omit `id` and `when`.

Each appearance can have one `<item-display>` and one `<entity-display>`.
Their origins are local to the extension. Slot references and synchronized
processor variables resolve on the controller. Extension entity displays
default to `item="false"` and only render in the world. The controller's
own appearance controls its item model.

The MMD Wrench resolves pickup, rotation and settings through the controller.
Unpacking checks the saved orientation. Repair only fills empty, loaded cells.
Operations never force adjacent chunks to load. A cross-chunk part checks
for an orphaned block when its controller's chunk is available again.

On a `DefinedMachineEntity`, call `hasExtension("case")` for presence or
`extensionStatus("case")` for the detailed state described below.
An unknown ID raises an error. `extensionsReady()` checks only parts marked
`required-for-processing="true"`. By default only the controller exposes automation.

### Automation ports on a controller or extension

Put an `<automation>` element directly inside the machine or any extension,
including members of atomic groups. Each port references a controller resource
group. No storage or block entity is created in the extension.

For a machine with item groups `cargo` and `extra`, a tank group `water` and
energy storage, these declarations give the controller an output and the
hopper two item inputs, a conditional water inlet and a power connection.

```xml
<automation>
  <port group="cargo" sides="front" mode="output"/>
</automation>
<extensions>
  <extension id="hopper" offset="0 1 0">
    <appearance model="minecraft:block/iron_block"/>
    <automation>
      <port group="cargo" sides="top left" mode="input"/>
      <port group="extra" sides="top" mode="input"
            configurable="false" addons="false"/>
      <port group="water" sides="top" mode="input"
            when="$energy.energy.stored &gt; 0"/>
      <port group="energy" sides="back" unsided="true"/>
    </automation>
  </extension>
</extensions>
```

Omit the controller's automation section to keep its existing built-in
groups. An explicit section exposes only the listed groups. Use
`<automation/>` to close the controller completely. Extensions start closed.

| Port attribute | Meaning |
| --- | --- |
| `group` | Required automation group ID. Use `energy` for the power buffer. Declare a group once per block. Manual slots and ghost groups stay private. |
| `sides` | Space-separated `front back left right top bottom`, `horizontal` or `all` (default). Faces follow the part's orientation. A non-rotating part faces north. |
| `mode` | Defaults to the group's permissions. `input`, `output` and `both` can only narrow those permissions. |
| `configurable` | Defaults to true. False fixes all face modes to the XML values. |
| `addons` | Defaults to true. False disables the add-on and filter slots for this port. |
| `unsided` | Defaults to false. True permits queries without a direction using the declared mode, independently of player face settings. |
| `when` | Boolean visual expression, true by default. The part must also be present. |

When several groups share a face, item slots and fluid tanks appear in port
declaration order, then member order. Handlers expose only the selected
members. Their storage admission rules still apply. Closing a port disables
access through cached views. Consumers should re-query on capability
invalidation.

The side drawer selects the clicked block when possible. Use its top arrows
to change blocks, then select a group by colour. Each block and group keeps
its own side settings, add-ons and filters. A direct filter covers the entire
port, including passive access. A module filter covers just its pusher or
puller. Modules target neighbours of their own block. Inactive ports remain
selectable for add-on recovery.

Keep extension and group IDs stable across updates. Settings, add-ons and
pending transfers belong to the controller and survive packaging. Wrench
copy and paste carry settings only and validate the target's face policy.

#### Adding a resource type

Register a `ResourceType<T>` and a `MachinePortAdapters.Adapter<T>` through
`MachinePortAdapters.register` on both sides before machine XML loads.
The adapter supplies its sided NeoForge block capability. Its `groups`
method returns deterministic resource group descriptions for supported
machines and an empty list for others. Give each custom group a unique ID.
Expose it explicitly, for example `<port group="gas" sides="back"/>`.

The mod owns the storage. In `view`, resolve it using `group.sourceId()` and
expose only `group.members()`. Read the supplied live mode on every operation,
including simulation, and apply the supplied filter in both directions.
Treat a disabled view as inaccessible. In `combine`, keep member addresses
stable if an earlier child becomes unavailable. Register an
`AutomationTransfers.Transport<T>` separately for pushers and pullers.
Pipe routing and rendering remain the transport mod's responsibility.

### Conditional extensions and atomic groups

Use `when` on an extension to reserve a physical cell only while a machine
input requests it. For example, a powered vent can share a machine with
a two-block mast requested by a separate processor flag.

```xml
<extensions>
  <extension id="vent" offset="0 1 0"
             when="$energy.energy.stored &gt; 0"
             required-for-processing="true">
    <appearance model="example:block/vent"/>
  </extension>
  <group id="mast" atomic="true" when="$processors.control.mast_installed">
    <extension id="shaft" offset="1 0 0">
      <appearance model="example:block/shaft"/>
    </extension>
    <extension id="cap" offset="1 1 0">
      <appearance model="example:block/cap"/>
    </extension>
  </group>
</extensions>
```

The example assumes energy storage named `energy` and a visual boolean
`mast_installed` on the `control` processor. Use the same typed inputs as
appearance conditions. Activation cannot read `$extensions.*`. For a required
part, use a request flag or a resource level instead of processor `running`
or `status`, which would make processing depend on its own output.

A group is atomic by default. Give the group one shared `when`. Every cell
must be available before installation, and a failed placement rolls back the
group. A broken group retracts its remaining owned blocks if it cannot be
repaired. With `atomic="false"`, each part can be placed independently and
its optional `when` must hold together with the group's condition.
Members inherit `required-for-placement`, `required-for-processing` and
`auto-repair` from the group. One placement-required member makes the entire
atomic group mandatory at placement. Use each part's ID for status queries.

Input changes schedule a server update. Retraction removes only matching
owned blocks. Activation waits for empty cells and checks entity collision.
Neighbor changes trigger another attempt, with a periodic retry for blocked
cells and unloaded chunks. Unrelated blocks, fluids and replaceable plants
are left intact. An upgrade can remain installed while its extension waits.
With `auto-repair="false"`, an initial activation still waits for space, but
a broken part stays missing until the condition turns off and on again.
An intact sibling retracted by the controller can return with the group
when an obstruction clears, even if that sibling disables auto-repair.

Fresh placement checks the new controller's inputs. Rotation uses the current
requests. Unpacking checks the saved inputs and facing before exposing any
inventory to the world. Obstruction of a required cell leaves the package
intact. An inactive part imposes no placement or processing requirement.

| Status | Meaning |
|---|---|
| `INACTIVE` | The condition is false. |
| `PRESENT` | The requested block is installed with the expected orientation. |
| `MISSING` | The cell is clear. A sibling in the same group may still be blocked. |
| `BLOCKED` | Another block occupies the cell or the position is outside world limits. |
| `OBSTRUCTED` | An entity prevents placement. |
| `UNLOADED` | The target chunk is unavailable. |

Appearance conditions and screen button `enabled-when` expressions can read
`$extensions.vent.status` (uppercase text), `.active`, `.present`,
`.blocked` and `.ready`. Blocked includes both `BLOCKED` and `OBSTRUCTED`.
A part is ready when inactive or present. The aggregate `$extensions.ready`
checks all processing-required parts. For a warning light on the controller,
put this inside its appearance.

```xml
<part id="warning" model="example:block/warning"
      when="$extensions.vent.blocked"/>
```

## Physical shapes and portable machines

`<block>` also accepts `stack-size="1"`, `no-occlusion="true"`,
`immovable="true"`, `drawers="false"` and `portable="true"`.
The legacy `drawers="false"` shorthand suppresses Statistics and Side Configuration
together. [Machine features](#machine-features-and-drawers) can control each drawer
individually.

```xml
<shapes>
  <shape id="plate" bounds="0 0 0 16 3 16" when="!$processors.courier.occupied"/>
  <shape id="cage" bounds="0 0 0 16 16 16" when="$processors.courier.occupied"/>
</shapes>
```

Shape bounds are block-local 0..16 boxes, rotated with horizontal facing. Active
boxes are unioned; no active box falls back to a full cube so the machine remains
targetable. Shapes are sampled on the owning thread and published as immutable
geometry for chunk rendering. Omit `<shapes>` for the
normal full cube. Conditions use processor variables and authoritative server
state; model visibility alone never changes collision. Shape-bearing machines
send synchronized state immediately when the selected shape changes; unrelated
synchronized variables retain normal packet batching. Appearance, shape and
button conditions share one lazily constructed visual-variable graph per machine.
They also disable face occlusion automatically: blockstate-based occlusion caches
cannot represent different shapes for machines with the same blockstate.

A portable machine's processor must also implement `PortableProcessor`: transfer
its payload through `take()` and `placed(ItemStack)`, with optional interaction,
tooltip and creative-destruction hooks. `take()` must consume ownership exactly
once. Ordinary breaking and explosions use normal empty-machine loot, including
tool requirements and explosion survival, plus the existing inventory-content
drops. They do not preserve portable processor variables. Preserve those values
through the UI's `mmdlib:pickup` action or sneak-right-click with an item in
`mmdlib:machine_pickup_tools`. The library ships this item tag empty; consumers
add their wrench or other pickup tool in
`data/mmdlib/tags/item/machine_pickup_tools.json`. Empty-hand secondary use cannot
invoke `mmdlib:pickup`. Creative breaking deliberately discards the portable
payload and creates no machine item, whether occupied or empty; ordinary
inventory contents still drop. Occupied creative placement consumes the carried
item. Custom loot overrides must preserve the single-owner rule. Portable item
payloads do not automatically run the saved-world migration hooks described below.
Pickup retains block-entity components such as custom names and honors player
build permissions, world interaction protection, and cancellable block-break
events. Custom `ProcessorMachine` hosts must implement `authorizePickup` with
their platform's permission checks; the default denies pickup.
Malformed portable fields use their declared defaults when placed, matching
item-side reads; valid fields in the same payload are still restored.
Consumer client code can register a renderer for `MachineContent.entityType(id)`
to draw live previews on the generic block entity.

`ProcessorDeclaration.schema(key)` reuses a read-only schema for definition/screen
validation and display metadata. Its action declarations cannot execute gameplay.
Live machines and item interaction hooks still receive independent processor
instances through `create`, so metadata reuse cannot share mutable gameplay state.

For automatic item transport, extend `PortableStoredProcessor` and mark only the
carried variables with `variables.portable(key)`. The library implements `take`,
`placed`, `hasContent` and no-op creative destruction. Payloads live in the item's
`mmdlib:processors` custom-data compound, scoped by processor key. `PortableData`
offers codec-based reads/writes for tooltips and other integrations. Variables not
marked portable (including the reserved `taken` guard) never travel. Taking a
machine serializes first, marks ownership transferred, then clears its portable
variables; repeated calls return an empty stack. Item-side content checks compare
against declared defaults without mutating the shared processor prototype.

`PortableVariable<T>` shares one item identity, processor/variable address, codec,
default and copy policy between machine state and external item consumers. The item
supplier is resolved lazily. For an entity payload:

```java
static final PortableVariable<EntitySnapshot> OCCUPANT = PortableVariable.entity(
    () -> MachineContent.item(ID), "courier", "occupant");
private final ProcessorState.Key<EntitySnapshot> occupant =
    OCCUPANT.declare(variables).synced().define();
// Other machines and renderers need no processor instance:
EntitySnapshot carried = OCCUPANT.read(stack);
OCCUPANT.write(stack, updatedSnapshot);
ItemStack newCarrier = OCCUPANT.stack(updatedSnapshot);
```

`declare` creates independent state for each processor and always opts into portable
storage. Use the same processor ID in XML. `matches` checks item identity;
`hasContent` compares the decoded value to its declared default. Reads of wrong
items or malformed/missing values return a copied default. Writes reject wrong
items and preserve unrelated variables/components. Custom value types use the
constructor with a codec, default and defensive copy function.

For repeated reads, keep an owner-local `var reader = OCCUPANT.reader()` and call
`reader.read(stack)`. It decodes only when the immutable custom-data component
changes, handles item replacement/removal, and returns defensive copies according
to the variable's copy policy. `reader.clear()` discards cached values. The default
reader retains one component; rendering owners displaying several stacks can use
`OCCUPANT.reader(64)` to retain up to 64 component identities without repeated NBT
decoding. Capacity must be 1..256. XML item displays use this bounded form.

The overload `PortableVariable.entity(itemSupplier, processor, name, policy)`
also attaches an `EntitySnapshotPolicy` to the declaration. The standard portrait
and XML entity displays discover it through `Processor.portableVariable(name)`;
they apply the same restoration hooks as gameplay without custom registrations.
Policies must be safe for detached entities on both logical sides. Declarations
without a policy keep vanilla snapshot restoration.

`api.entity.EntitySnapshot` is the common immutable entity payload used by the
standard portrait and available to gameplay code. It offers a codec, detached
NBT copies, `capture(entity)`, optional capture customization, type/UUID access,
and `createDetached(level, expectedClass)`. Reconstruction never spawns or ticks
entities and returns empty for unknown types, malformed data or passenger trees.
Capture/release eligibility and extra mod-specific state remain consumer policy.
`customName()` decodes the saved name as an optional `Component`, preserving
translation and styling without reconstructing an entity. Missing or malformed
names return empty, so tooltips can fall back to the species description.

Portrait synchronization retains the encoded bytes while its immutable snapshot
is unchanged. A snapshot exceeding the 64 KiB field limit displays the empty
portrait/`emptyText` without modifying the owned entity payload. Failed samples
and samples that exceed the combined screen budget use their initial values and
warn once per machine and field; later valid values recover normally.
Custom `ElementSync` declarations can use `sample(source -> value)` when they
do not need the previous value, and opt into `immutable()` only when values have
stable equality and cannot be mutated. This caches encoded samples and decoded
reads. Incoming network data is still decoded and validated.

`EntitySnapshotPolicy<T>` pairs a typed eligibility predicate with capture and
restore hooks. Capture hooks edit the serialized copy; restore hooks apply extra
state after vanilla loading. `capture(entity)` returns an immutable snapshot;
`createDetached(snapshot, level)` applies both restoration and eligibility without
spawning. Unknown/malformed payloads, rejected entities and failed restore hooks
return an empty optional. Hook code must not spawn entities or mutate inventories.

Use `new EntityPreviewCache<>(policy, capacity)` for the same restoration in
renderers. `policy.updateDetached(preview, snapshot)` refreshes an existing preview
only when its type and UUID match and it has no passenger tree. This preserves
renderer identity while reapplying extra pose state. It is only for detached
entities; discard the preview if it returns false, since a failed load or hook may
have partially changed it. Portable ownership and world placement stay with the
caller, who must retain the snapshot until placement succeeds.

### Front item displays

Bind a synchronized processor variable to an item preview on the front of a machine:

```xml
<appearance preset="model" model="example:block/factory">
  <item-display variable="$processors.factory.product"
                x="0.5" y="0.5" width="0.5" height="0.5"/>
</appearance>
```

The variable must be a synchronized `ItemStack` or a string containing an item ID
such as `minecraft:stone`. An empty stack or empty string displays nothing. Invalid
or unregistered live item IDs also display nothing; the loader validates the
binding and default value without looking up the item registry during schema loading.
Use `.synced()` when declaring the processor variable so tracking players receive
updates without opening a menu. The processor owns when that value changes.

`x` and `y` position the center on the front face in block units (0..1), with x
increasing toward the viewer's right and y upward. Width and height are in (0, 1].
All four default to 0.5. The display follows horizontal machine facing and uses
the lighting outside that face. It renders one native item GUI model flattened
just outside the face, over the normal/conditional texture, without a count label.

Use `mode="overlay"` for this front-face display. It is the default. Set
`emissive="true"` for a fully illuminated item, for example behind a lit grate.

To display an inventory item directly, replace `variable` with `slot`. Use the
exact ID of a real `<slot>` or a zero-based member ID such as `exhibit/0` for a
`<slots>` declaration. Either source works with either mode. A slot display
requires no processor. Tracking clients receive a one-item copy with components.
Emptying the slot clears the preview. Only use this for public display items.

For a pedestal, the following machine fragments place the model above the block.

```xml
<appearance preset="model" model="example:block/pedestal">
  <item-display mode="pedestal" slot="exhibit/0"
                x="0.5" y="1.25" z="0.5" width="0.38" height="0.38"
                bob="0.08" bob-ticks="80" spin-ticks="160"/>
</appearance>
<storage>
  <items id="items">
    <slots id="exhibit" count="1" role="storage" limit="1"/>
  </items>
</storage>
```

Pedestal mode draws the native fixed model, centered at (0.5, 1.25, 0.5) by
default. `x` runs to the viewer's right and `z` runs from front to back, both
in 0..1. `y` is measured from the base in 0..2. The model stays upright.
`bob` is the maximum vertical offset in blocks (0..0.5). `bob-ticks` sets
the period, defaulting to 80. `spin-ticks` sets the duration of a full turn.
Both animations are off by default. Rendering never moves or consumes items.

One `<item-display>` is supported inside `<appearance>`. It follows normal machine
XML inheritance: children override supplied attributes and inherit the rest. It can
coexist with an `<entity-display>`; MMDLib registers a combined
block-entity renderer. No consumer renderer registration or portable-machine policy
is needed. This displays an item on a placed block; it does not alter the machine's
inventory item model.

### Entity displays on blocks and items

Declare a detached living-entity overlay inside the machine's `<appearance>`:

```xml
<appearance preset="model" model="example:block/courier">
  <entity-display variable="$processors.courier.occupant"
                  offset="0.5 0.2 0.5" width="0.62" height="0.45"
                  item-yaw="180" item-property="example:occupied"/>
</appearance>
```

One `<entity-display>` is supported per `<appearance>`, with the same attribute
inheritance as `<item-display>`. Neither display is accepted at the machine root.
They coexist with parts and face overlays and do not count toward the 64 conditional
appearance-rule limit. Changing the appearance preset preserves inherited displays.

MMDLib registers the block renderer, item renderer and model wrapper. The variable
must be a synchronized `EntitySnapshot`. Item displays additionally require a
portable machine and a `PortableVariable.entity(...)` declaration using the same
processor ID. The optional `item-property` is a model predicate: 0 for an empty
snapshot, 1 for a nonempty snapshot. Existing JSON overrides, transforms and foil
rendering are retained. Block/item overlays use the declaration's snapshot policy.

`block` and `item` default to `true`; at least one must be enabled. A block-only
display may use an ordinary synchronized entity variable. `item-property` requires
`item="true"`. `offset` defaults to `0.5 0 0.5` in block units, rotated around the
block center from north to its horizontal facing. Item offsets are unrotated.
`width` and `height` default to 1 and fit the entity without enlarging it. `yaw`
defaults to 0 relative to the block facing; `item-yaw` defaults to 180 degrees.
Offsets must be finite within -16 to 16, dimensions greater than 0 and at most 16,
and angles finite within -360 to 360. Invalid bindings and values fail loading.

Previews do not spawn or tick entities. Empty, invalid or non-living snapshots
leave just the machine geometry. Bounded caches reset across levels, resource
reloads and logout. Nested carried entity displays are suppressed to prevent
recursive rendering.

`ProcessorState.derive` declares a cached, read-only value with an explicit list
of existing dependencies and a computation. Existing-only dependencies prevent
cycles. Computations may read only declared dependencies and may not mutate state.
Changes recompute affected values at the end of a batch (or when read within it),
before publishing notifications. Derived variables are reconstructed on server
load rather than persisted or transported. Synchronized derived values are sent
to clients, which accept the server result even when dependencies are private.
XML hosts refresh them again on load once their level is available; other hosts
should call `StoredProcessor.refreshDerived()` at that lifecycle boundary.

`PortableStoredProcessor` always declares `mmdlib:pickup`. Override `customActions()`
for additional commands; this declaration is cached on first use, so put changing
availability in each action's predicate. The standard action transfers the machine item once,
removes the block, returns the item to the player (dropping overflow through vanilla
inventory handling), and closes the screen. A refused removal restores ownership.
Bind a button with `on-click="mmdlib:pickup"`; tagged pickup tools automatically use
the same action on sneak-right-click. Other declared actions can use
`<block ... on-secondary-use="yourmod:action"/>` with the same server-side
availability checks as buttons. The reserved pickup action requires a tagged tool
outside the UI, even if named by `on-secondary-use`.

`EntityPlacement.place(entity, serverLevel, candidates)` validates a detached entity,
checks loaded UUIDs across dimensions, loaded chunks, the world border and collision,
then attempts spawning. Its result distinguishes invalid data, duplicate identity,
no space and rejected spawning. Failed attempts restore position and velocity.
`around(entity, origin, orderedSides)` provides size-aware adjacent candidates.
The caller retains its snapshot until `SUCCESS`; the helper never clears owned data.
UUID checks cover loaded entities, not entities stored in unloaded chunks.

Named variable declarations default to private, nonvisual state:

```java
var occupant = variables.entity("occupant").synced().portable().define();
var occupied = variables.bool("occupied", false).visual()
    .derived(List.of(occupant), state -> !state.get(occupant).isEmpty());
var cooldown = variables.integer("cooldown", 0, 40, 0).define();
```

`visual()` also enables synchronization. `components(name, initialLines)` supplies
the component-list codec and defensive copies; `string`, `bool`, `integer` and
`entity` supply their corresponding codecs. `value` accepts a custom codec and
copy function. Finish with `define()` or `derived(dependencies, computation)`.

Use `features.findProcessor(key, ExpectedProcessor.class)` for typed lookup, or
`Processors.find(host, key, ExpectedProcessor.class)` when the host is a block
entity or another object. The latter accepts `FeatureHost` and `ScreenHost` and
returns an empty optional for missing, incompatible or unsupported hosts.

`variables.timer("cooldown", 40, ProcessorTimer.Policy.IDLE)` creates a private,
persisted countdown. Use `start(ticks)`, `ready()`, `remaining()` and `clear()`;
the `StoredProcessor` lifecycle decrements it automatically before processing.
`start` rejects values outside `0..maximum` with an `IllegalArgumentException`
that names the timer and bounds, before changing state.
Policies are `IDLE`, `ACTIVE` (including stalled/blocked active work), `UNPAUSED`
(idle or active, excluding holds), and `ALWAYS` (including paused/held loaded ticks).
Timers clamp at zero, never advance while unloaded, and are not portable unless
their key is explicitly opted in. `key()` can be a dependency of a derived value.

### Saved-state upgrades

`StoredProcessor.state()` records `mmdlib:data_version` alongside its variables.
Override `dataVersion()` with a non-negative schema version and
`migrateState(int fromVersion, CompoundTag data)` to translate older world saves
before decoding. Unversioned saves are version zero. The hook receives a detached
copy and must handle all versions older than the current one, including renamed
fields and changed integer/timer bounds. For example:

```java
@Override
protected int dataVersion() { return 1; }

@Override
protected CompoundTag migrateState(int fromVersion, CompoundTag data) {
    if (fromVersion < 1 && data.contains("cooldown"))
        data.putInt("cooldown", Math.clamp(data.getInt("cooldown"), 0, 20));
    return data;
}
```

The next save records the current version. A migration that throws is logged and
falls back to the original, unmodified fields; newer-version saves are decoded
without running a downgrade. Each field rejected by its codec uses its initial
value, preserving other variables and machine storage. The default
`invalidState(ProcessorState.DecodeFailure failure, boolean client)` callback
logs the machine ID/position, processor ID, variable, raw tag and decode error.
Override it for mod-specific reporting. Direct `ProcessorState.load` callers can
also supply a failure consumer; the default logs the variable and rejected data.

Client snapshots receive the same per-field validation and reporting, but never
run disk migrations. Private fields stay private during client restoration.
Portable item payloads continue to use their separate portable schema/defaults.

## Right-click item receivers

Implement `machine.feature.ItemReceiver` on a machine block entity or its XML
processor to accept items without teaching those items about the destination.
`accepts(offered)` is a pure recognition check used on both sides; recognize the
item even when the destination is full. `receive(offered, context)` runs only on
the server with a detached copy, defaulting to one item. Override
`offerLimit(held)` to return `held.getCount()` for whole-stack deposits (the router
clamps the limit to the held count and at least one). Return `Exchange.reject()`
without mutating anything, or commit full or partial acceptance and return
`Exchange.accept(remainder)` with all unaccepted items or the resulting container.
The receiver must not edit the player's hand. Validate all conditions before
committing; the library cannot roll back arbitrary consumer side effects.

`DefinedMachineBlock` and `MultiblockBlock` route right-clicks automatically;
`DefinedMachineItem` also routes direct item use. Other blocks can delegate to
`MachineItemInteractions.useOnBlock(context)`. Linked parts resolve to their
validated controller without loading chunks; stale links are not forwarded.
Unready structures reject recognized exchanges. XML processor receivers follow
block-entity receivers, and the fluid adapter is the final fallback.

On success the router removes the offered count from the hand and returns the
remainder, merging matching items back into the hand first. Whole-stack deposits
leave any unaccepted items in that hand. Different returned containers use the
hand or inventory, with overflow dropped rather than deleted. Portable
contents are consumed even in creative. `Exchange.reusable(remainder)` instead
keeps the original item in creative, as ordinary fluid containers do. Client
prediction recognizes the interaction without changing storage or inventory.
Recognized rejections consume the block interaction to prevent bucket spilling
or placing a carried machine beside a full receiver. Sneaking uses the same path
on library machine blocks, while respecting explicit interaction denials.

`FluidItemReceiver` adapts NeoForge's item fluid capability, supporting buckets
and compatible modded containers in either direction. It uses normal fill-first,
then empty-container semantics and preserves the returned container/components.
XML machines retain manual access to all their tanks, including static tanks with
no automation group. Other machines use the clicked face's fluid capability, so
multiblock port and side rules remain effective. GUI tank clicks keep their own
per-tank selection and interaction behavior.

MMDLib automatically registers each concrete machine's block, item and block entity
type from its XML definition. Java integrations can access them through
`MachineContent.block(id)`, `MachineContent.item(id)` and
`MachineContent.entityType(id)`; no per-machine registration or supplier class is
needed. Call these after the corresponding registry event (for example, in creative
tab contents or client setup), not while initializing a mod's static fields. Unknown
or not-yet-registered IDs fail explicitly instead of returning air.

### Rectangular face overlays

Use independent `<face-overlay>` children of `<appearance>` for lamps, status
indicators and other dynamic surface regions. Multiple overlays coexist on the
same face; the base face and `<item-display>` are retained.

```xml
<face-overlay id="lights" face="front" x="5" y="13.5" width="6" height="1"
              texture="example:block/lights" frames="4"
              variable="$processors.main.light_frame" emissive="true"/>
```

Coordinates use a 16 by 16 face, measured from its top-left as seen from outside.
For top and bottom, the north-facing machine's model UV orientation applies;
overlays rotate with the block. Bounds must fit on the face. `face` accepts front,
back, left, right, top and bottom. Each overlay is a cutout plane just outside the
face, so transparent pixels expose the casing. Keep independent rectangles or
opaque pixels disjoint to avoid overlapping coplanar surfaces.

A static overlay needs only its rectangle and texture. `frames` defaults to 1;
for multiple frames (maximum 32), supply a numeric visual processor `variable`.
The texture is a vertical strip of equally sized frames, without animation
`.mcmeta`. The value selects a zero-based frame, rounded down and clamped to the
strip's range. Optional `when` uses the normal visual conditions; it defaults to
true. `emissive="true"` makes opaque pixels full-bright without making the block
emit world light. Default is false. Use transparency around glowing pixels.

MMDLib expands the declaration into conditional model parts, reusing tracking
snapshots and model invalidation when the selected frame changes. No per-machine
renderer or full-face variants are needed. Inventory models keep the base casing.

## Allowed facing and placement

`<block facing="horizontal" placement-facing="toward-player"/>` is the default.
`facing="all"` allows all six directions. A space-separated list allows any
nonempty subset, such as `up`, `down`, `up down`, or `north east up`.
`placement-facing="away-from-player"` reverses the placement preference.
Placement picks the nearest allowed look direction (opposite the look direction
for toward-player); a fixed direction always wins. Rotation/mirroring retains
its old direction when the transformed front is forbidden. Loaded states outside
the declared set normalize to north if allowed, otherwise the first allowed
Minecraft direction (down, up, north, south, west, east).

Vertical fronts use north as local top. Shapes, models, displays and working
areas share that orientation. Range upgrades expand the area's local plane.
The companion's Facing Demo machines illustrate all, away, up-only, down-only,
vertical and asymmetric sets; the existing crushers show horizontal defaults.

## Dynamic storage admission

Real slots accept `filter-class="your.ModAdmission"` or
`filter-processor="processor_id"`, alongside existing `item-tag` restrictions.
Tanks accept the same hooks and `fluid-tag="namespace:tag"` alongside exact `fluid`.
All applicable rules must pass. Recipe admission still accepts the union of linked
recipe inputs. Rules do not delete contents when tags, recipes or configuration change.

Implement `StorageAdmission` with `acceptsItem(ProcessorMachine, memberId, ItemStack)`
and/or `acceptsFluid(ProcessorMachine, memberId, FluidAmount)`. Unimplemented kinds
refuse insertion. A class needs a public no-argument constructor and is instantiated
per machine; a processor binding names a custom processor implementing that interface.
The member ID is the stable storage slot/tank ID, such as `fuel/0`. Values are detached;
the host can have a null level during construction/loading. Queries must not mutate
storage and must handle simulated operations. Read live config/recipes or invalidate
any private caches on reload. These hooks govern external admission; machine-product
transactions retain their existing internal insertion semantics.

The companion Admission Demo shows furnace fuel, vanilla smelting, item/fluid tags,
a mod-config-selected fluid tag and recipe-based fluid admission. Its custom processor
supplies rules without a recipe processor. `AdmissionDemo.fuelTag` illustrates the
mod-owned configuration value; the fixture itself is an inspection/storage machine.

## Typed processor storage

`ProcessorMachine.resources()` exposes the host's existing `MachineInventory`.
Use `items("group")`, `fluids("group")` and `energy("group")` for typed access;
missing or wrong-kind names fail explicitly. Indexes are local to that group.
Use `try (var tx = resources.begin())` and commit only when every operation succeeds.
Closing without commit rolls all changes back. These are internal processing
operations: they honor reservations but bypass external roles and item admission.
Use copied `peek` values for inspection. Declaration prototypes have no live host.

The companion Porting Workshop converts one cobblestone and 25 mB water into stone
using one transaction. A blocked output leaves both inputs unchanged. Its processor
uses only the common host API, with no cast to the XML block entity.

## Placement callbacks

Custom processors can override `placementFacing(BlockPlaceContext, Direction)`.
This pure preference hook runs on the declaration prototype (no live host), on
both sides. Its result must be allowed by the machine's `facing` declaration.
`placed(MachinePlacement)` runs on live processors once after successful server
item placement and portable payload restoration. `StoredProcessor` subclasses override
`onPlaced(MachinePlacement)` inside the supplied state-update scope. It receives the final state,
position, nullable placer, level and a copied placing stack. It does not run when
loading a chunk or when a placement event cancels. Direct world `setBlock` calls
are not item placement and do not initialize ownership.

The Porting Workshop records the placing player's UUID/team in processor state.
Sneak placement chooses the clicked face; ordinary placement faces the player.

## Comparator readout

`<feature id="redstone" type="mmdlib:redstone" comparator-source="workshop/output"/>`
selects one existing
`IRedstoneOutput` descriptor by its stable ID. The source is sampled together
with per-face outputs, once per selected source per tick. Comparator readout is
block-wide and independent of Emit faces and their inversion. Unknown source
IDs fail during definition loading with the source file and line. Custom processors
contribute descriptors through `redstoneOutputs()`; their IDs must be available
on the host-free schema prototype. Loading reads the IDs without sampling their
live value suppliers. No second provider is needed.
The Porting Workshop exposes output fullness to both the redstone drawer and
comparators, including comparators reading through an adjacent solid block.

## Several processors per machine

Declare repeated `<processor id="...">` elements with unique stable IDs. They tick
in declaration order and persist separately. Recipe and custom processors can run
together. Repeated `<recipe-type>` declarations provide the types used by recipe
lanes. The first processor is the default primary unless one declares `primary="true"`;
portable or secondary-use machines with several processors require an explicit primary.
Primary selection controls item/placement behavior, keyless processor controls,
and the no-argument progress/time/pause getters. It does not change tick order or
explicitly indexed lane bindings.

Recipe lanes can declare `bindings="input=left_input output=left_output"` to map
recipe group names to the machine's physical groups. A binding list defines the
lane's view; `energy=energy` is included automatically when available. Without a
list, all resource groups retain their names. Custom processors use named host
resources directly. Shared targets retain common reservation/transaction identity.
Recipe admission unions participating lanes by physical slot/tank, then intersects
that union with authored admission rules. `filter-inputs` names recipe-side aliases;
omitting it filters all bound input groups.

Generated progress displays and default processor buttons address each lane.
Per-lane sounds, visuals, statistics and persistence use the same stable IDs.
JEI registers every used recipe type and routes transfer to its bound inputs.
Default selection by legacy keyless runtime APIs remains first-in-registration-order;
use explicit processor keys when choosing a particular lane.

Inheritance merges repeated processors/types by ID. For compatibility, when both
parent and child declare exactly one processor (or one recipe type), that child
still overrides the parent singleton even when renaming it. To append to such a
parent, repeat its existing ID alongside the new declaration.

The companion Parallel Workshop runs two crushing lanes plus a custom water-powered
Charge Pump (one mB supplies 100 FE). The Shared Workshop rebinds the second lane
to the first lane's input to demonstrate contention without duplicate products.


### Java recipe cycle callbacks

`on-start` and `on-finish` use the ordinary `MaterialExtensions.GLOBAL.events()`
registry. Mods can register Java callbacks with `MaterialEventTypes.MACHINE_CYCLE_START`
and `MACHINE_CYCLE_FINISH`; CraftTweaker is optional. `MachineCycle.processor()`
identifies the lane. Callbacks fire for every actual transition, including multiple
transitions in one accelerated tick. Loading or resuming a cycle does not replay
its start, and interruption/failed output does not report a finish. A finish sees
the committed recipe resources. Java-created recipe processors can use
`RecipeProcessor.cycleCallbacks(start, finish)` directly.

The companion Parallel Workshop registers both Java callbacks in `CompanionMod`
and records their counts and lane identity in its charge pump's saved state.


### Processor-owned energy

An energy declaration uses the built-in buffer by default (`provider="builtin"`).
To give ownership to a custom processor, set `provider` to its stable processor ID:

```xml
<storage>
  <energy id="energy" provider="battery" capacitors="true"
          capacity="200000" input-rate="2000" output-rate="2000"/>
</storage>
<processor id="battery" class="example.BatteryBank"/>
```

The processor implements `ProcessorEnergy.createEnergyStorage(capacity, inputRate,
outputRate)` and returns its authoritative `EnergyBuffer` (or subclass). This runs
once during construction, before host resources are available. The same store
backs recipe transactions, energy gauges, statistics, visual values, saving and
the library's single NeoForge capability registration. Do not separately register
another energy capability or save a second copy. A subclass backed by another
storage must implement the buffer's transactional checkpoint, consumption,
telemetry and serialization contracts consistently.

Paid transfers call `holdTransferCost` and settle the returned charge once.
The default implementation uses the store's `stored()`, `capacity()`, `reserve`
and `refund` methods. During a hold, `balance()` includes the reserved FE so
conditions see the committed balance. An adapter with its own reservation
system can override `holdTransferCost` and `balance`. Return null on refusal.
Settlement returns any unused FE the store could not take back.

`energyMode(side)` adds live restrictions to ordinary side configuration; null
means unsided access. Cached views query it on every transfer, so temporary
unavailability can return `IoMode.DISABLED` without swapping storage or invalidating
capabilities. The source itself stays stable for the machine's lifetime.

Custom sources default to `capacitors="false"`; their automatic capacitor socket
is omitted and explicit incompatible sockets are rejected. Opt in only when the
source supports the standard capacity/rate upgrades. Built-in buffers retain the
existing capacitor behavior. Machines without an energy declaration expose no
energy capability. The companion Battery Workshop reuses the two recipe lanes
and supplies their energy through its BatteryBank processor, including live side
restrictions and capacitor support.


### Per-processor operating energy

`<processor energy-per-tick="5" .../>` adds a nonnegative FE cost per successful
work step. It defaults to zero and requires the machine's `energy` resource.
Recipe lanes add it to the recipe's scheduled energy; different machines or lanes
can reuse the same recipe with different operating costs. Gearbox-accelerated
steps each pay their cost. Starting, idle, paused, held, stalled and blocked steps
do not charge. Recipe and operating charges commit together: insufficient power
leaves both energy and progress unchanged. For a costed recipe, a blocked final
step also rolls back that step's charges and progress until completion succeeds.

Custom `StoredProcessor` implementations use the same option. The cost is reserved
before `process` runs and retained only when `performedWork(result)` returns true
(default: `RUNNING`). Override that hook if a successful completion reports `IDLE`.
Use resource transactions for custom work; return a failure status without committing
partial resource mutations. On failure, the reserved energy and its telemetry roll
back. The custom processor sees the remaining energy after its operating reservation.
Java machines can configure `operatingCost(amount)` directly on either processor type.

The companion Paid Workshop runs the Parallel Workshop's unchanged recipes at 5
and 9 FE/step overhead, alongside a custom charge pump costing 3 FE/step. Its focused
tests cover combined-cost starvation, accelerated work, pause/idle, failed final
output, successful completion and custom-processor refunds.

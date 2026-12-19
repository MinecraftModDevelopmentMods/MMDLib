# Shared machine services in MMDLib 2.1

Use these examples with NeoForge 1.21.1 and Java 21. Start with the
[dependency setup](mod-author-guide.md) and [XML machine guide](xml-machines.md).
The snippets show individual calls inside a consuming mod. Names such as
`host`, `level`, `output` and `recipe` refer to your own machine and data.
MMDLib packages below are relative to `zone.moddev.mc.lib`.

| When | What belongs here |
| --- | --- |
| Mod construction | Define fluids, data maps and custom machine ports before XML loads. |
| Capability registration | Attach item and block providers to registered objects. |
| Server tick | Run production, plan world changes and register active area effects. |
| Save, load and removal | Persist active work and settle outstanding reservations. |
| Client setup and rendering | Register tooltips, projections and render helpers in client-only code. |

## Register content and capabilities

### Fluids and reloadable data

Keep `FluidFamilies` and `MachineDataMaps` from `machine.neoforge` on your mod
instance. Register the families once during construction. Resolve their deferred
holders after registration.

```java
var fluids = new FluidFamilies("example");
var brine = fluids.add("brine", 0xff80bacc);
fluids.register(modBus);

var maps = new MachineDataMaps();
var heat = maps.define(ResourceLocation.parse("example:heat"),
    Registries.ITEM, Codec.INT, MachineDataMaps.Sync.SERVER_ONLY);
modBus.addListener(maps::register);
```

Read `stack.getItemHolder().getData(heat)` when you need the current value.
Handle a missing entry. For a derived lookup, keep a `MachineDataMaps.Index`
and register `index::reload` on the NeoForge game bus. Use `index.get()`
at the point of use so reloads take effect.

On the client, call `client.FluidFamilyClient.extensions(event, brine, still, flowing)`
with the two texture IDs during `RegisterClientExtensionsEvent`. Call
`FluidFamilyClient.bucketColors(event, fluids)` during item colour registration.
Use `FluidFamilyClient.translucent(fluids)` in client setup work if needed.
Supply the textures, models, translations and recipes in your mod.

### Transfer modules and custom ports

A top-row module needs an installation provider. A transfer specification
also tells integrations its direction, batch size and interval. Register both
in `RegisterCapabilitiesEvent`. This example pulls four items every 20 ticks.

```java
var spec = new AddonSpec(ResourceLocation.parse("example:loader"),
    ResourceType.ITEMS, IoMode.INPUT, 4, 20, 0, true);
InventoryAddon addon = stack -> spec.resource();
event.registerItem(AddonCapabilities.ADDON, (stack, ctx) -> addon, loaderItem);
event.registerItem(AddonCapabilities.TRANSFER, (stack, ctx) -> spec, loaderItem);
```

For a standalone filter, expose the same `InventoryFilter` through `ADDON`
and `FILTER`. Energy relays use `filters=false`. See
[installation and editor rules](inventory-automation.md#addon-item-capabilities).
When merging old groups, return the result of
`AutomationGroupMigration.merge(data, "input", "seeds", "soil")` from the
host's save migration hook. It preserves paired filters and pending transfers.

For a new resource, register the type and adapter during mod construction
before MMDLib loads definitions. Register a transport if modules should move it.

```java
var gas = ResourceType.register("example:gas", GasHandler.class);
MachinePortAdapters.register(new GasPorts(gas));
AutomationTransfers.register(gas, new GasTransport());
```

Here `GasHandler`, `GasPorts` and `GasTransport` belong to the consumer.
The adapter supplies stable group descriptions and wraps controller storage.
Check live permissions and filters on every operation, including simulation.
Use `group.sourceId()` to find the backing store. Persist undelivered cargo
and implement `pending`, `deliver` and `recovery` for your transport's format.
See the [XML port reference](xml-machines.md#automation-ports-on-a-controller-or-extension)
and the [working gas adapter](../src/companionTest/java/zone/moddev/mc/companion/test/CustomPortTests.java).

## Run production on the server

### Batches and generator fuel

Extend `machine.feature.BatchProcessor` for a machine with selectable modes.
For example, this constructor declares two batch IDs, an energy group, a cost
of 40 FE per work tick and one mode action.

```java
public PressProcessor() {
    super(2, "energy", 40, ResourceLocation.parse("example:automatic"));
}
```

Implement `chooseBatch`, `hasInputs`, `hasOutputSpace`, `duration` and
`finishBatch`. Return `-1` when no batch is available. Keep batch IDs stable
across saves. Commit the inputs and products together in `finishBatch`.
Returning false retries completion without charging for more work. See
[stored processors](xml-machines.md#stored-custom-processors) for registration.

For a generator, keep one `machine.recipe.GeneratorCycle` per lane.
Construct it once with `new GeneratorCycle(resources, "energy")`. On a
server tick with permission to run, use the machine's ordered fuel recipes.

```java
if (cycle.active().isEmpty()) {
    cycle.ignite(List.of(new GeneratorCycle.Fuel(id, recipe, 8000, 40)));
}
long generated = cycle.tick(level.random);
```

The default pauses when the buffer fills. `Overflow.VENT` spends fuel even
when some output is lost. Mark the host dirty on burn changes, including
ignition. Save `cycle.active()` using `GeneratorCycle.Burn.CODEC` when present.
Restore the burn after loading storage and before allowing transfers. Handle
a false return from `restore`. Call `dismantle` before dropping contents and
check its result. Reserve `reset` for replacing or clearing all storage.

### Tool wear, containers and output capacity

Use `ToolSlot` from `machine.feature` and `FluidContainers` from
`machine.neoforge` inside one transaction when a job both wears a tool and
fills containers. A failed stage leaves rollback to the caller.

```java
var tool = new ToolSlot("tool", 0, () -> enabled, ItemStack::isDamageableItem);
try (var tx = resources.begin()) {
    if (!tool.stage(resources.items("tool"), ToolSlot.damage(1, ItemStack.EMPTY), tx))
        return false;
    if (!FluidContainers.stage(resources, tx, resources.items("empty"), 0,
            "filled", "tank", dose, s -> s.is(Items.BUCKET)))
        return false;
    tx.commit();
    return true;
}
```

Here `dose` is a component-aware `FluidAmount`. A reusable bucket can route
the remainder to the named tank. For a standalone fill, use
`FluidContainers.store`. For item drops across machine-owned `ItemStorage`
destinations, use `api.capabilities.ItemDistribution`.

```java
var plan = ItemDistribution.plan(drops,
    ItemDistribution.Destination.input(seeds, s -> s.is(Items.WHEAT_SEEDS)),
    ItemDistribution.Destination.output(output));
boolean stored = plan.isPresent() && plan.get().commit();
```

Planning checks cumulative space. Commit once on the same server thread.
If a destination changed, commit can fail. The caller still owns the drops.

## Discover and interact with the world

`machine.feature.WorkingArea` uses inclusive right, up and forward offsets.
Retain an `AreaScan` between ticks and budget the number of visited cells.

```java
var area = new WorkingArea(-2, 0, 1, 2, 2, 5);
var scan = new AreaScan<BlockPos>(area, origin, facing);
// On each work tick
AreaScan.blocks(scan, level, 16, pos -> level.getBlockState(pos).is(Blocks.OAK_LOG));
if (scan.complete()) inspect(scan.results());
```

Invalidate a stale scan and rebuild it if the origin or facing changes.
For entities, `AreaScan.snapshot(level, area.bounds(origin, facing), Cow.class,
cow -> cow.isAlive())` returns UUIDs. Resolve them again before acting.

Use `machine.world.BlockDiscovery` for connected trees or veins. Choose
`FACES` for face adjacency or `TOUCHING` for diagonals. Decide explicitly
whether an incomplete result is usable.

```java
var discovery = new BlockDiscovery(BlockDiscovery.FACES, 64, 512);
var region = area.bounds(origin, facing);
var vein = discovery.find(level, seed, pos -> region.contains(Vec3.atCenterOf(pos)),
    (pos, state) -> state.is(Blocks.IRON_ORE));
if (!vein.complete()) return;
```

Use these `machine.neoforge` helpers before changing a block. Keep the
fake player in a short scope and pass a detached tool stack. Supply a stable
profile for your machine. Recheck the target after callbacks.

```java
var cooldowns = PositionCooldowns.in(level, "example_miner", "deadlines");
long now = level.getGameTime();
if (!cooldowns.ready(target, now)) return;
try (var actor = new MachineActor(level, profile, origin, tool.copy())) {
    if (!actor.allowBreak(target, expected)) return;
    if (mineOne(target, expected, actor.player()))
        cooldowns.setUntil(target, now + 100);
}
```

`mineOne` is the consumer's protected harvest operation. A probe grants
no ownership of drops. Register `HarvestHandler.CAPABILITY` for compatible
blocks during capability registration. An inspection callback can return
`HarvestHandler.Harvest.cut(pos)` for ordinary empty-hand loot or `null` to
decline. Keep inspection free of world changes and random rolls. For tools
that respond to actual player clicks, see [machine interactions](machine-interactions.md).

## Route resources and distribute power

The following services live in `api.automation`. Keep server state isolated
per level. A `ResourceNetwork` caches connected components. Provide loaded
neighbours and call `invalidate()` when topology or chunk availability changes.

```java
var network = new ResourceNetwork<BlockPos>(level::hasChunkAt, this::connectedNeighbours);
var path = network.path(source, destination);
var routes = network.routes(source);
```

Keep one `TransferReservations` ledger per set of shared destinations.
Key aliases by the same backing slot or tank and use immutable variants that
include components. Simulation returns the total insertable amount, including
earlier reservations. Hold the ticket until delivery or cancellation.

```java
try (var ticket = ledger.reserve(slotKey, variant, 32, this::simulateTotal)) {
    if (ticket.remaining() > 0)
        ticket.delivered(insertUpTo(ticket.remaining()));
}
```

Closing the ticket releases any unused space. For deliveries over several
ticks, retain the ticket and close it on every termination path.

Use `EnergyDistribution` to split a budget across priorities. Pass simulated
limits and return the actual amount accepted from each execution callback.
The host owns the source debit and any refund.

```java
var port = new EnergyDistribution.Endpoint(10, sink.receiveEnergy(100, true),
    amount -> sink.receiveEnergy(amount, false));
int sent = EnergyDistribution.distribute(List.of(port), budget, level.getGameTime());
```

### Area effects

Share one `AreaEffect<K, V>` instance per effect. The key groups compatible
blocks and the value carries the effect's data. For example, a heater can offer
a temperature increase to nearby incubators. Register each participating block
once in its server tick. Registrations during or after dispatch are ignored
for the rest of that tick. Unfinished work expires when the tick changes.

```java
static final AreaEffect<String, Integer> HEAT = new AreaEffect<>();

// In the heater
HEAT.source(host, "incubation", bounds, 5, this::enabled);

// In each incubator
HEAT.target(host, "incubation", this::enabled, (sources, active) -> {
    int boost = sources.stream().mapToInt(s -> s.value()).max().orElse(0);
    setTemperatureBoost(boost);
});
```

At the end of the level tick each enabled target gets the sources covering
its block position, including an empty list when none match. Bounds include
the minimum and exclude the maximum. Each target decides how to combine
values or select a source. The optional final argument to `source` is a
callback that runs after targets in its group, even when none match.
For deferred work in that callback, recheck both `source.active()` and the
target's `active` supplier. Keep these references only for this dispatch.

### Energy delivery

Use `EnergyTransfers.transfer(from, to, limit, active, overflow)` for a single
delivery between buffers. The return value is the amount accepted. Persist
any rejected FE that no longer fits in the source buffer. For an external
`IEnergyStorage`, supply extraction and refund callbacks instead.

```java
EnergyTransfers.transfer(200, destination, n -> buffer.extractEnergy(n, false),
    rejected -> {
        long restored = buffer.refundExtraction(rejected);
        if (restored < rejected) automation.refund(buffer, rejected - restored);
    }, this::enabled);
```

Keep the refund callback usable even after deactivation. In this example
the sender owns an `AutomationInventory` that persists outstanding refunds.
Its normal transfer tick settles them. Hosts without that lifecycle must
persist and retry any remainder themselves.

## Client presentation

Keep client registrations and renderers in client-only classes. The following
helpers are in `client` unless a different package is given.

- Register a contextual tooltip once during client setup with
  `MachineItemTooltips.register(blockId, (machine, player, stack, lines) ->
  lines.accept(Component.translatable("example.press.hint")))`.
- Keep one loop handle per machine. Update it with
  `loop = MachineLoopSound.play(machine, sound, 24, this::sample, loop)`.
  Return a `MachineLoopSound.Sample` with position, volume and pitch while
  running. Return `null` to stop and call `close()` on a live handle at teardown.
- Keep distance state per rendered object. Create
  `new DistanceBands<>(List.of("full", "simple", "hidden"), 1, 12, 32)`
  and call `bands.select(distanceSquared, previous)` with `null` initially.
- To draw a trail, call `TargetIndicator.trail(new WorldLink(start, end), 2, 64,
  this::particle)`. Supply world coordinates for particles and local coordinates
  for `WorldLink.ribbon` or `tube` geometry.
- Queue supported item meshes with `batch.queue(client, stack, pose.last())`
  and use normal item rendering when it returns false. Call
  `batch.flush(pose, cameraRotation, buffers)` for the frame and `batch.clear()`
  on resource reload. Wrap only the intended draw in
  `EmissiveItemDisplay.buffers(buffers)` for unlit displays.

### Recipe drawers and optional integrations

Use `gui.client.recipe.ProjectedRecipeCatalog` to share the same ordered
entries between a drawer and a recipe viewer.

```java
var catalog = new ProjectedRecipeCatalog<MyRecipe>(this::readRecipes,
    Comparator.comparing(MyRecipe::sortKey), this::buildGroups, this::submitChoice);
var entries = catalog.entries();
```

Read `entries()` after the client level is available. Recipe and tag updates invalidate the projection. Call
`ProjectedRecipeCatalog.invalidate()` after mod-specific data-map updates.
Validate selections on the server. Keep JEI classes inside an optional
integration and feed `entries` to `client.jei.GridRecipeCategory` during
category registration. See [shared recipe grids](gui-screens.md#shared-recipe-grids)
for XML layouts and sprites. Jade discovers the XML machine provider when
installed. Keep optional Jade API references inside the integration as well.

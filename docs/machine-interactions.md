# Machine item interactions

The MMD Wrench (`mmdlib:mmd_wrench`) is available in Tools & Utilities. Craft it with iron ingots in the top corners and bottom centre and a copper ingot in the centre.

Shift + right-click in the air or on a block cycles Pickup → Rotate → Copy → Paste. Right-click a machine to apply the selected mode.

* Pickup returns one non-stackable machine package. Place it in a clear location to restore the saved facing, inventory, tanks, energy, add-ons, settings and processor progress. A denied placement leaves the package intact. A package is consumed even in creative mode. Assembled multiblocks, operator-only data and oversized saves are excluded. Ordinary breaking and dedicated portable-item actions are unchanged.
* Rotate advances to the next supported facing. Pickup and rotation skip assembled multiblocks.
* Copy records relative side modes and redstone settings on this wrench, then selects Paste. Inventory contents, upgrades and stored resources stay in the machine.
* Paste accepts a matching machine and group layout. You can apply the settings repeatedly.

## Adding another tool

Register a stateless `BlockItemInteraction` with NeoForge's `RegisterCapabilitiesEvent` on the mod bus.

```java
event.registerItem(BlockItemInteraction.CAPABILITY,
    (stack, ignored) -> myInteraction, myItem.get());
```

Use `matches(context)` for side-effect-free recognition on both sides. Returning false keeps the normal block and held-item interactions available. A match consumes the click before menus or placement. The server calls `perform(player, context)` after checking interaction permissions. Check ownership and operation-specific restrictions again before changing a target. Resolve loaded machine controllers with `MachineItemInteractions.owner(context)`. Providers own any stack consumption or return items.

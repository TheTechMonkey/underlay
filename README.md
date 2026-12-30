**Underlay** is a Minecraft mod that lets you place carpets (and more) under any block with space beneath it (e.g. chests, beds, signs, torches, etc.)!

Just right click a block face with a block to place it, (for example, under an upside-down stair), and you're done! Right click again with another item to replace it quickly, or Shift + right click with an empty hand to remove it. Works in **Survival** too!

![Preview](https://i.postimg.cc/50nR26v0/ezgif-1478728b20dbf1.gif)

By default, you can place the following blocks as overlays: carpets, trapdoors, buttons, rails, slabs and pressure plates. To expand this to other blocks, see "For Developers - Through Datapacks" (for players).

---

### How does this work?
Underlay adds these things called "overlays" ~~but they're really more like underlays xd~~, essentially they are fake versions of the item you place - which lets you place two things in the same block space!

### For Developers
This mod adds an API that lets you mark your blocks as "yes you can behave like this too", either in code or via datapacks.

**In Code**

- Just add my mod as a dependency, either from JitPack or Modrinth's maven, import `com.dooji.underlay.UnderlayApi`, and register the blocks you want to be able to placed under stairs/doors etc. with `registerOverlayBlock`.
- You can also just add the `underlay:overlay` tag to the blocks you want to have this behavior instead of the method above.

**Through Datapacks**

- This was mostly added for players too! Create `data/underlay/tags/blocks/overlay.json` in your datapack, then list the blocks you want, such as:
```
{
  "replace": false,
  "values": [
    "minecraft:stone",
    "minecraft:oak_planks",
    "mymod:shiny_block"
  ]
}
```

---

## Unofficial Fabric 26.4 port

This branch (`26.4-fabric`) is TechMonkey's unofficial port of Dooji's Underlay to Minecraft 26.4, Fabric only. Same GPL-3.0 license.

Added in the port:
- **Every carpet works:** all wool colors, moss carpet, pale moss carpet, and modded carpets or rugs that lie flat.
- **Carpet under existing furniture:** right-click a bed, table, chest or any block with room under it while holding a carpet, and the carpet slides underneath instead of the block reacting (no sleeping or opening). Sneak to get the normal behavior.
- **Furniture onto carpet:** place a bed, table, chest, Decocraft furniture or other non-full block onto a carpet and it takes the carpet's space, keeping the carpet underneath. Full blocks still stack on top, and sneaking always stacks on top.
- **Dye overlays:** right-click a carpet or wool overlay with a dye to recolor it. The block on top (a bed, for example) is left alone. Works with any mod's carpet or wool that has the same `<color>_carpet` or `<color>_wool` naming, and fits alongside Wool Tweaks, which recolors normally placed wool and carpet.

Fixed in the port (tm2):
- **No more vanishing slabs:** when a block's normal placement is refused (for example because you are standing in the spot, which happens all the time while building out a slab platform), Underlay no longer hides the item inside the block you clicked. An overlay is only placed where it would actually show beside the block that is already there.

Fixed in the port (tm3):
- **No crash near Decocraft mirrors:** mirrors use the game's own chunk builder, which Sodium normally replaces, and Underlay still hooked into it the 26.3 way. Overlays now show up in reflections (and without Sodium) too.

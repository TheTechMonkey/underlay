package com.dooji.underlay;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Recoloring overlays with a dye (26.4 port addition). Works on any block named
 * "&lt;color&gt;_carpet" or "&lt;color&gt;_wool", from vanilla or another mod, as long as the
 * same mod has that block in the new color. Matches how Wool Tweaks recolors placed wool and carpet.
 */
public final class UnderlayDyeing {
    private static final String[] SUFFIXES = {"_carpet", "_wool"};

    private UnderlayDyeing() {
    }

    public static DyeColor dyeColor(ItemStack stack) {
        return stack.isEmpty() ? null : stack.get(DataComponents.DYE);
    }

    /** The overlay in the dye's color, or null if it can't take that color or already has it. */
    public static BlockState recolored(BlockState overlay, DyeColor color) {
        if (overlay == null || color == null) {
            return null;
        }
        Identifier id = BuiltInRegistries.BLOCK.getKey(overlay.getBlock());
        String path = id.getPath();
        for (String suffix : SUFFIXES) {
            if (!path.endsWith(suffix)) {
                continue;
            }
            String colorPart = path.substring(0, path.length() - suffix.length());
            if (DyeColor.byName(colorPart, null) == null) {
                return null;
            }
            String newPath = color.getSerializedName() + suffix;
            if (newPath.equals(path)) {
                return null;
            }
            Identifier newId = Identifier.fromNamespaceAndPath(id.getNamespace(), newPath);
            if (!BuiltInRegistries.BLOCK.containsKey(newId)) {
                return null;
            }
            Block newBlock = BuiltInRegistries.BLOCK.getValue(newId);
            return newBlock.withPropertiesOf(overlay);
        }
        return null;
    }
}

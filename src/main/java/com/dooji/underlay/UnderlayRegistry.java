package com.dooji.underlay;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.PressurePlateBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.TrapDoorBlock;

public final class UnderlayRegistry {
	private static final Set<Block> CUSTOM_BLOCKS = ConcurrentHashMap.newKeySet();
	private static final Set<Block> CUSTOM_BLOCKS_DP = ConcurrentHashMap.newKeySet();
	private static final Set<Block> CUSTOM_BLOCKS_EXCLUDE = ConcurrentHashMap.newKeySet();
	private static final Set<Block> CUSTOM_BLOCKS_EXCLUDE_DP = ConcurrentHashMap.newKeySet();
	private static final Set<Block> CUSTOM_TARGET_BLOCKS_EXCLUDE = ConcurrentHashMap.newKeySet();

	private UnderlayRegistry() {
	}

	static void registerOverlayBlock(Block block) {
		if (block == null) {
			return;
		}

		CUSTOM_BLOCKS.add(block);
	}

	static void registerDatapackOverlayBlock(Block block) {
		if (block == null) {
			return;
		}

		CUSTOM_BLOCKS_DP.add(block);
	}

	static void clearLoadedBlocks() {
		CUSTOM_BLOCKS.clear();
		CUSTOM_BLOCKS_DP.clear();
		CUSTOM_BLOCKS_EXCLUDE.clear();
		CUSTOM_BLOCKS_EXCLUDE_DP.clear();
		CUSTOM_TARGET_BLOCKS_EXCLUDE.clear();
	}

	static void registerExcludedBlock(Block block) {
		if (block == null) {
			return;
		}

		CUSTOM_BLOCKS_EXCLUDE.add(block);
	}

	static void registerDatapackExcludedBlock(Block block) {
		if (block == null) {
			return;
		}

		CUSTOM_BLOCKS_EXCLUDE_DP.add(block);
	}

	static void registerTargetExcludedBlock(Block block) {
		if (block == null) {
			return;
		}

		CUSTOM_TARGET_BLOCKS_EXCLUDE.add(block);
	}

	public static boolean canPlaceOverlayOn(ServerLevel world, Block block) {
		if (block == null) {
			return false;
		}

		return !CUSTOM_TARGET_BLOCKS_EXCLUDE.contains(block);
	}

	public static boolean isOverlayBlock(ServerLevel world, Block block) {
		if (block == null) {
			return false;
		}

		if (CUSTOM_BLOCKS_EXCLUDE.contains(block)) {
			return false;
		}

		if (CUSTOM_BLOCKS_EXCLUDE_DP.contains(block)) {
			return false;
		}

		if (CUSTOM_BLOCKS.contains(block)) {
			return true;
		}

		if (CUSTOM_BLOCKS_DP.contains(block)) {
			return true;
		}

		return isDefaultOverlayType(block);
	}

	/** Any carpet: wool and moss carpets (CarpetBlock) and pale moss carpet (MossyCarpetBlock, a separate type). */
	public static boolean isCarpetLike(Block block) {
		if (block instanceof CarpetBlock || block instanceof net.minecraft.world.level.block.MossyCarpetBlock) {
			return true;
		}
		// Modded carpets and rugs that are their own block type: named carpet or rug and lying flat on the floor.
		String path = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block).getPath();
		if (!path.contains("carpet") && !path.contains("rug")) {
			return false;
		}
		try {
			net.minecraft.world.phys.shapes.VoxelShape shape = block.defaultBlockState()
					.getShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, net.minecraft.core.BlockPos.ZERO);
			return !shape.isEmpty() && shape.max(net.minecraft.core.Direction.Axis.Y) <= 0.2;
		} catch (RuntimeException e) {
			return false;
		}
	}

	/** The block types Underlay accepts as overlays out of the box. */
	public static boolean isDefaultOverlayType(Block block) {
		return isCarpetLike(block)
                || block instanceof ButtonBlock
                || block instanceof TrapDoorBlock
                || block instanceof PressurePlateBlock
                || block instanceof SlabBlock
                || block instanceof BaseRailBlock;
	}
}

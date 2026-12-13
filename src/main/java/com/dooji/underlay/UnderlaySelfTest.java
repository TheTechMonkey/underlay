package com.dooji.underlay;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Dev-only placement test. Runs only when underlay-selftest.txt exists in the game folder
 * (the build script creates it in the dev run folder), so it never runs on a real server.
 * Writes PASS/FAIL lines to underlay-selftest-result.txt.
 */
public final class UnderlaySelfTest {
	private UnderlaySelfTest() {
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTED.register(UnderlaySelfTest::run);
	}

	private static void run(MinecraftServer server) {
		Path gameDir = FabricLoader.getInstance().getGameDir();
		if (!Files.exists(gameDir.resolve("underlay-selftest.txt"))) {
			return;
		}
		List<String> out = new ArrayList<>();
		try {
			Object event = net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT;
			for (Class<?> c = event.getClass(); c != null; c = c.getSuperclass()) {
				for (java.lang.reflect.Field field : c.getDeclaredFields()) {
					if (!field.getType().isArray()) {
						continue;
					}
					field.setAccessible(true);
					Object handlers = field.get(event);
					if (handlers == null) {
						continue;
					}
					for (int i = 0; i < java.lang.reflect.Array.getLength(handlers); i++) {
						Object handler = java.lang.reflect.Array.get(handlers, i);
						out.add("INFO use-block listener " + i + ": " + handler.getClass().getName());
					}
				}
			}
		} catch (Throwable t) {
			out.add("INFO could not list use-block listeners: " + t);
		}
		try {
			ServerLevel level = server.overworld();
			int bx = 200, y = 200, bz = 200;
			for (int cx = (bx - 8) >> 4; cx <= (bx + 30) >> 4; cx++) {
				for (int cz = (bz - 8) >> 4; cz <= (bz + 8) >> 4; cz++) {
					level.getChunk(cx, cz);
				}
			}
			for (int x = bx - 2; x <= bx + 24; x++) {
				for (int z = bz - 4; z <= bz + 4; z++) {
					for (int yy = y - 1; yy <= y + 4; yy++) {
						UnderlayManager.removeOverlay(level, new BlockPos(x, yy, z));
						level.setBlock(new BlockPos(x, yy, z), yy == y - 1 ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
					}
				}
			}
			FakePlayer player = FakePlayer.get(level);
			player.setPos(bx + 10, y, bz - 3);
			player.setYRot(0.0F);

			// A: bed first, then carpet into the bed's space
			BlockPos bedA = new BlockPos(bx, y, bz);
			use(player, level, Items.BED.red(), bedA.below(), Direction.UP);
			check(out, "A bed placed", level.getBlockState(bedA).getBlock() instanceof BedBlock && level.getBlockState(bedA.south()).getBlock() instanceof BedBlock);
			InteractionResult carpetResult = use(player, level, Items.CARPET.white(), bedA, Direction.UP);
			check(out, "A carpet slides under bed (" + carpetResult + ")", carpetResult.consumesAction() && UnderlayManager.hasOverlay(level, bedA)
					&& UnderlayManager.getOverlay(level, bedA).is(Blocks.CARPET.white()));
			check(out, "A no carpet on top of bed", level.getBlockState(bedA.above()).isAir());
			use(player, level, Items.CARPET.white(), bedA.south(), Direction.UP);
			check(out, "A carpet under bed head", UnderlayManager.hasOverlay(level, bedA.south()));

			// B: carpet first, then a bed onto it
			BlockPos bedB = new BlockPos(bx + 4, y, bz);
			level.setBlock(bedB, Blocks.CARPET.blue().defaultBlockState(), 3);
			level.setBlock(bedB.south(), Blocks.CARPET.blue().defaultBlockState(), 3);
			use(player, level, Items.BED.red(), bedB, Direction.UP);
			check(out, "B bed takes the carpet space", level.getBlockState(bedB).getBlock() instanceof BedBlock
					&& level.getBlockState(bedB.south()).getBlock() instanceof BedBlock);
			check(out, "B carpets kept under bed", UnderlayManager.hasOverlay(level, bedB) && UnderlayManager.hasOverlay(level, bedB.south())
					&& UnderlayManager.getOverlay(level, bedB).is(Blocks.CARPET.blue()));

			// C: full block onto carpet still stacks on top
			BlockPos stoneC = new BlockPos(bx + 8, y, bz);
			level.setBlock(stoneC, Blocks.CARPET.green().defaultBlockState(), 3);
			use(player, level, Items.OAK_PLANKS, stoneC, Direction.UP);
			check(out, "C planks go on top of carpet", level.getBlockState(stoneC).is(Blocks.CARPET.green()) && level.getBlockState(stoneC.above()).is(Blocks.OAK_PLANKS));

			// D: chest onto carpet
			BlockPos chestD = new BlockPos(bx + 12, y, bz);
			level.setBlock(chestD, Blocks.CARPET.red().defaultBlockState(), 3);
			use(player, level, Items.CHEST, chestD, Direction.UP);
			check(out, "D chest with carpet under it", level.getBlockState(chestD).is(Blocks.CHEST) && UnderlayManager.hasOverlay(level, chestD));

			// E: sneaking keeps vanilla stacking
			BlockPos sneakE = new BlockPos(bx + 16, y, bz);
			level.setBlock(sneakE, Blocks.CARPET.yellow().defaultBlockState(), 3);
			player.setShiftKeyDown(true);
			use(player, level, Items.CHEST, sneakE, Direction.UP);
			player.setShiftKeyDown(false);
			check(out, "E sneak puts chest on top", level.getBlockState(sneakE).is(Blocks.CARPET.yellow()) && level.getBlockState(sneakE.above()).is(Blocks.CHEST));

			// F: carpet onto plain floor still places normally
			BlockPos floorF = new BlockPos(bx + 20, y, bz);
			use(player, level, Items.CARPET.white(), floorF.below(), Direction.UP);
			check(out, "F carpet on floor", level.getBlockState(floorF).is(Blocks.CARPET.white()));

			// H: pale moss carpet (a different block type from wool carpets) under a bed
			BlockPos bedH = new BlockPos(bx + 22, y, bz - 3);
			use(player, level, Items.BED.red(), bedH.below(), Direction.UP);
			use(player, level, Items.PALE_MOSS_CARPET, bedH, Direction.UP);
			check(out, "H pale moss carpet slides under bed", UnderlayManager.hasOverlay(level, bedH)
					&& UnderlayManager.getOverlay(level, bedH).is(Blocks.PALE_MOSS_CARPET));

			// G: nothing left switched on after placing
			check(out, "G carpet not replaceable outside placement", !Blocks.CARPET.white().defaultBlockState().canBeReplaced());
		} catch (Throwable t) {
			out.add("FAIL exception " + t);
			Underlay.LOGGER.error("Underlay self-test crashed", t);
		}
		for (String line : out) {
			Underlay.LOGGER.info("[selftest] " + line);
		}
		try {
			Files.write(gameDir.resolve("underlay-selftest-result.txt"), out);
		} catch (Exception e) {
			Underlay.LOGGER.error("Could not write self-test result", e);
		}
	}

	private static InteractionResult use(FakePlayer player, ServerLevel level, Item item, BlockPos clicked, Direction face) {
		ItemStack stack = new ItemStack(item, 8);
		player.setItemInHand(InteractionHand.MAIN_HAND, stack);
		Vec3 location = Vec3.atCenterOf(clicked).relative(face, 0.5);
		BlockHitResult hit = new BlockHitResult(location, face, clicked, false);
		return player.gameMode.useItemOn(player, level, stack, InteractionHand.MAIN_HAND, hit);
	}

	private static void check(List<String> out, String name, boolean ok) {
		out.add((ok ? "PASS " : "FAIL ") + name);
	}
}

package com.dooji.underlay;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.dooji.underlay.mixin.client.MinecraftUseInvoker;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * Dev-only test with the real client: looks at blocks and presses right-click through the game's own
 * code, so every other mod's click handling runs too. Only runs when underlay-clienttest.txt exists in
 * the game folder. Writes PASS/FAIL lines to underlay-clienttest-result.txt.
 */
public final class UnderlayClientSelfTest {
	/** pre: item placed first by a real click on the floor (null for none); carpets: lay a 3x3 of carpet first. */
	private record Case(String name, BlockPos target, String held, String pre, boolean carpets, boolean expectFurniture, double aimHeight) {
	}

	private static final BlockPos BASE = new BlockPos(300, 200, 300);
	private static final List<Case> CASES = List.of(
			new Case("carpet under anvil", BASE.offset(0, 0, 2), "minecraft:white_carpet", null, false, false, 0.35),
			new Case("carpet under grindstone", BASE.offset(4, 0, 2), "minecraft:lime_carpet", null, false, false, 0.35),
			new Case("carpet under bed", BASE.offset(8, 0, 2), "minecraft:blue_carpet", null, false, false, 0.35),
			new Case("pale moss carpet under Decocraft table", BASE.offset(66, 0, 2), "minecraft:pale_moss_carpet", "decocraft:kitchen_table_oak", false, false, 0.75),
			new Case("moss carpet under Decocraft chair", BASE.offset(72, 0, 2), "minecraft:moss_carpet", "decocraft:chair_1_oak", false, false, 0.5),
			new Case("bed onto carpet", BASE.offset(12, 0, 2), "minecraft:red_bed", null, true, true, 0.03),
			new Case("carpet under Decocraft kitchen table", BASE.offset(18, 0, 2), "minecraft:white_carpet", "decocraft:kitchen_table_oak", false, false, 0.75),
			new Case("Decocraft kitchen table onto carpet", BASE.offset(24, 0, 2), "decocraft:kitchen_table_oak", null, true, true, 0.03),
			new Case("carpet under Decocraft modular table", BASE.offset(30, 0, 2), "minecraft:white_carpet", "decocraft:wooden_table_oak", false, false, 0.75),
			new Case("Decocraft modular table onto carpet", BASE.offset(36, 0, 2), "decocraft:wooden_table_oak", null, true, true, 0.03),
			new Case("carpet under Decocraft chair", BASE.offset(42, 0, 2), "minecraft:white_carpet", "decocraft:chair_1_oak", false, false, 0.5),
			new Case("Decocraft chair onto carpet", BASE.offset(48, 0, 2), "decocraft:chair_1_oak", null, true, true, 0.03),
			new Case("carpet under Decocraft armchair", BASE.offset(54, 0, 2), "minecraft:white_carpet", "decocraft:armchair_black", false, false, 0.5),
			new Case("Decocraft armchair onto carpet", BASE.offset(60, 0, 2), "decocraft:armchair_black", null, true, true, 0.03));

	private static int tick;
	private static int caseIndex = -1;
	private static int caseTick;
	private static boolean done;
	private static final List<String> OUT = new ArrayList<>();

	private UnderlayClientSelfTest() {
	}

	public static void register() {
		if (!Files.exists(FabricLoader.getInstance().getGameDir().resolve("underlay-clienttest.txt"))) {
			return;
		}
		ClientTickEvents.END_CLIENT_TICK.register(UnderlayClientSelfTest::onTick);
	}

	private static void onTick(Minecraft client) {
		if (done || client.player == null || client.level == null || !client.hasSingleplayerServer()) {
			return;
		}
		if (client.gui.screen() != null) {
			client.gui.setScreen(null);
			return;
		}
		tick++;
		try {
			if (tick == 100) {
				setUpArena(client.getSingleplayerServer());
				caseIndex = 0;
				caseTick = 0;
				return;
			}
			if (caseIndex < 0 || tick < 140) {
				return;
			}
			if (caseIndex >= CASES.size()) {
				if (runCarpetSweep(client)) {
					finish();
				}
				return;
			}
			runCase(client, CASES.get(caseIndex));
		} catch (Throwable t) {
			OUT.add("FAIL exception " + t);
			Underlay.LOGGER.error("Underlay client self-test crashed", t);
			finish();
		}
	}

	private static final com.mojang.blaze3d.platform.InputConstants.Key RIGHT_MOUSE = com.mojang.blaze3d.platform.InputConstants.Type.MOUSE.getOrCreate(1);

	/** Presses the right mouse button the way the mouse does, so the game's own key handling runs. */
	private static void pressRightMouse() {
		net.minecraft.client.KeyMapping.set(RIGHT_MOUSE, true);
		net.minecraft.client.KeyMapping.click(RIGHT_MOUSE);
	}

	private static Item item(String id) {
		return BuiltInRegistries.ITEM.getValue(Identifier.parse(id));
	}

	private static void give(Minecraft client, String id) {
		IntegratedServer server = client.getSingleplayerServer();
		server.execute(() -> {
			ServerPlayer player = server.getPlayerList().getPlayers().get(0);
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item(id), 16));
			player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
		});
	}

	private static float pitchFor(double aimHeight) {
		return (float) Math.toDegrees(Math.atan2(1.62 - aimHeight, 2.0));
	}

	private static String aimDescription(Minecraft client) {
		HitResult hit = client.hitResult;
		return hit instanceof BlockHitResult b && hit.getType() == HitResult.Type.BLOCK
				? client.level.getBlockState(b.getBlockPos()).getBlock() + " at " + b.getBlockPos().toShortString() + " face " + b.getDirection()
				: String.valueOf(hit == null ? null : hit.getType());
	}

	private static void runCase(Minecraft client, Case test) {
		caseTick++;
		if (caseTick == 38 || caseTick == 98) {
			net.minecraft.client.KeyMapping.set(RIGHT_MOUSE, false);
		}
		BlockPos stand = test.target().offset(0, 0, -2);
		if (caseTick == 1) {
			if (item(test.held()) == Items.AIR || (test.pre() != null && item(test.pre()) == Items.AIR)) {
				OUT.add("SKIP " + test.name() + ": item not found");
				caseIndex++;
				caseTick = 0;
				return;
			}
			IntegratedServer server = client.getSingleplayerServer();
			server.execute(() -> server.getPlayerList().getPlayers().get(0).connection.teleport(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5, 0.0F, 30.0F));
			if (test.pre() != null) {
				give(client, test.pre());
			}
		} else if (caseTick == 30 && test.pre() != null) {
			client.player.setYRot(0.0F);
			client.player.setXRot(pitchFor(0.0));
		} else if (caseTick == 35 && test.pre() != null) {
			OUT.add("INFO " + test.name() + ": placing " + test.pre() + " first, aiming at " + aimDescription(client));
			pressRightMouse();
		} else if (caseTick == 60) {
			if (test.pre() != null) {
				OUT.add("INFO " + test.name() + ": after placing, block at target is " + client.level.getBlockState(test.target()).getBlock());
			}
			give(client, test.held());
		} else if (caseTick == 90) {
			client.player.setYRot(0.0F);
			client.player.setXRot(pitchFor(test.aimHeight()));
		} else if (caseTick == 95) {
			OUT.add("INFO " + test.name() + ": holding " + client.player.getMainHandItem() + ", aiming at " + aimDescription(client));
			pressRightMouse();
		} else if (caseTick == 135) {
			BlockPos target = test.target();
			boolean overlay = UnderlayManagerClient.hasOverlay(target);
			BlockState now = client.level.getBlockState(target);
			boolean ok;
			if (test.expectFurniture()) {
				ok = !now.isAir() && !UnderlayRegistry.isCarpetLike(now.getBlock()) && overlay;
				OUT.add("INFO " + test.name() + ": block now " + now.getBlock() + ", carpet kept " + overlay);
			} else {
				ok = overlay && !UnderlayRegistry.isCarpetLike(client.level.getBlockState(target.above()).getBlock());
				OUT.add("INFO " + test.name() + ": block " + now.getBlock() + ", carpet under " + overlay + ", above " + client.level.getBlockState(target.above()).getBlock());
			}
			OUT.add((ok ? "PASS " : "FAIL ") + test.name());
			caseIndex++;
			caseTick = 0;
		}
	}

	private static final BlockPos SWEEP_BED = BASE.offset(0, 0, 6);
	private static List<Item> sweepItems;
	private static int sweepIndex;
	private static int sweepTick;

	/** Every item in the game whose id says carpet or rug, slid under one anvil with a real right-click. Returns true when done. */
	private static boolean runCarpetSweep(Minecraft client) {
		IntegratedServer server = client.getSingleplayerServer();
		if (sweepItems == null) {
			sweepItems = new ArrayList<>();
			for (Item candidate : BuiltInRegistries.ITEM) {
				Identifier id = BuiltInRegistries.ITEM.getKey(candidate);
				String path = id.getPath();
				if ((path.contains("carpet") || path.contains("rug")) && candidate instanceof net.minecraft.world.item.BlockItem) {
					sweepItems.add(candidate);
				}
			}
			OUT.add("INFO carpet sweep: " + sweepItems.size() + " carpet or rug items found");
			BlockPos stand = SWEEP_BED.offset(0, 0, -2);
			server.execute(() -> {
				ServerLevel level = server.overworld();
				level.setBlock(SWEEP_BED, Blocks.ANVIL.defaultBlockState(), 3);
				server.getPlayerList().getPlayers().get(0).connection.teleport(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5, 0.0F, pitchFor(0.35));
			});
			sweepIndex = 0;
			sweepTick = -40;
		}
		if (sweepIndex >= sweepItems.size()) {
			return true;
		}
		sweepTick++;
		Item carpetItem = sweepItems.get(sweepIndex);
		String id = BuiltInRegistries.ITEM.getKey(carpetItem).toString();
		if (sweepTick == 1) {
			server.execute(() -> {
				UnderlayManager.removeOverlayAndBroadcast(server.overworld(), SWEEP_BED);
				ServerPlayer player = server.getPlayerList().getPlayers().get(0);
				player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(carpetItem, 4));
				player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
			});
		} else if (sweepTick == 20) {
			client.player.setYRot(0.0F);
			client.player.setXRot(pitchFor(0.35));
		} else if (sweepTick == 25) {
			pressRightMouse();
		} else if (sweepTick == 28) {
			net.minecraft.client.KeyMapping.set(RIGHT_MOUSE, false);
		} else if (sweepTick == 55) {
			boolean recognized = UnderlayRegistry.isCarpetLike(((net.minecraft.world.item.BlockItem) carpetItem).getBlock());
			boolean overlay = UnderlayManagerClient.hasOverlay(SWEEP_BED);
			BlockState under = overlay ? UnderlayManagerClient.getOverlay(SWEEP_BED) : null;
			boolean right = under != null && under.getBlock() == ((net.minecraft.world.item.BlockItem) carpetItem).getBlock();
			boolean onTop = UnderlayRegistry.isCarpetLike(client.level.getBlockState(SWEEP_BED.above()).getBlock());
			OUT.add((right && !onTop ? "PASS " : "FAIL ") + "carpet sweep " + id + (recognized ? "" : " (not treated as carpet)")
					+ (right ? "" : ", under anvil: " + (under == null ? "nothing" : under.getBlock().toString())) + (onTop ? ", landed on top of the anvil" : ""));
			if (onTop) {
				server.execute(() -> server.overworld().setBlock(SWEEP_BED.above(), Blocks.AIR.defaultBlockState(), 3));
			}
			sweepIndex++;
			sweepTick = 0;
		}
		return false;
	}

	private static void setUpArena(IntegratedServer server) {
		server.execute(() -> {
			ServerLevel level = server.overworld();
			for (int x = BASE.getX() - 4; x <= BASE.getX() + 78; x++) {
				for (int z = BASE.getZ() - 4; z <= BASE.getZ() + 8; z++) {
					for (int y = BASE.getY() - 1; y <= BASE.getY() + 4; y++) {
						BlockPos pos = new BlockPos(x, y, z);
						UnderlayManager.removeOverlayAndBroadcast(level, pos);
						level.setBlock(pos, y == BASE.getY() - 1 ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
					}
				}
			}
			level.setBlock(CASES.get(0).target(), Blocks.ANVIL.defaultBlockState(), 3);
			level.setBlock(CASES.get(1).target(), Blocks.GRINDSTONE.defaultBlockState(), 3);
			BlockState foot = Blocks.BED.red().defaultBlockState()
					.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH)
					.setValue(BlockStateProperties.BED_PART, BedPart.FOOT);
			level.setBlock(CASES.get(2).target(), foot, 3);
			level.setBlock(CASES.get(2).target().south(), foot.setValue(BlockStateProperties.BED_PART, BedPart.HEAD), 3);
			for (Case test : CASES) {
				if (!test.carpets()) {
					continue;
				}
				for (int dx = -1; dx <= 1; dx++) {
					for (int dz = 0; dz <= 2; dz++) {
						level.setBlock(test.target().offset(dx, 0, dz), Blocks.CARPET.yellow().defaultBlockState(), 3);
					}
				}
			}
		});
	}

	private static void finish() {
		done = true;
		for (String line : OUT) {
			Underlay.LOGGER.info("[clienttest] " + line);
		}
		try {
			Files.write(FabricLoader.getInstance().getGameDir().resolve("underlay-clienttest-result.txt"), OUT);
		} catch (Exception e) {
			Underlay.LOGGER.error("Could not write client test result", e);
		}
	}
}

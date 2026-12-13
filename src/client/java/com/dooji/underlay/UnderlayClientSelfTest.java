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
	private record Case(String name, BlockPos target, Item held, boolean expectBedAtTarget) {
	}

	private static final BlockPos BASE = new BlockPos(300, 200, 300);
	private static final List<Case> CASES = List.of(
			new Case("carpet under anvil", BASE.offset(0, 0, 2), Items.CARPET.white(), false),
			new Case("carpet under grindstone", BASE.offset(4, 0, 2), Items.CARPET.lime(), false),
			new Case("carpet under bed", BASE.offset(8, 0, 2), Items.CARPET.blue(), false),
			new Case("bed onto carpet", BASE.offset(12, 0, 2), Items.BED.red(), true));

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
				finish();
				return;
			}
			runCase(client, CASES.get(caseIndex));
		} catch (Throwable t) {
			OUT.add("FAIL exception " + t);
			Underlay.LOGGER.error("Underlay client self-test crashed", t);
			finish();
		}
	}

	private static void runCase(Minecraft client, Case test) {
		caseTick++;
		BlockPos stand = test.target().offset(0, 0, -2);
		float pitch = (float) Math.toDegrees(Math.atan2(1.62 - 0.35, 2.0));
		if (caseTick == 1) {
			IntegratedServer server = client.getSingleplayerServer();
			server.execute(() -> {
				ServerPlayer player = server.getPlayerList().getPlayers().get(0);
				player.connection.teleport(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5, 0.0F, pitch);
				player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(test.held(), 16));
				player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
			});
		} else if (caseTick == 30) {
			client.player.setYRot(0.0F);
			client.player.setXRot(pitch);
		} else if (caseTick == 35) {
			HitResult hit = client.hitResult;
			String aim = hit instanceof BlockHitResult b && hit.getType() == HitResult.Type.BLOCK
					? client.level.getBlockState(b.getBlockPos()).getBlock() + " at " + b.getBlockPos().toShortString() + " face " + b.getDirection()
					: String.valueOf(hit == null ? null : hit.getType());
			OUT.add("INFO " + test.name() + ": holding " + client.player.getMainHandItem() + ", aiming at " + aim);
			((MinecraftUseInvoker) client).underlay$startUseItem();
		} else if (caseTick == 75) {
			BlockPos target = test.target();
			boolean overlay = UnderlayManagerClient.hasOverlay(target);
			boolean ok;
			if (test.expectBedAtTarget()) {
				ok = client.level.getBlockState(target).getBlock() instanceof BedBlock && overlay;
				OUT.add("INFO " + test.name() + ": block now " + client.level.getBlockState(target).getBlock() + ", carpet kept " + overlay);
			} else {
				ok = overlay && client.level.getBlockState(target.above()).isAir();
				OUT.add("INFO " + test.name() + ": carpet under " + overlay + ", above " + client.level.getBlockState(target.above()).getBlock());
			}
			OUT.add((ok ? "PASS " : "FAIL ") + test.name());
			caseIndex++;
			caseTick = 0;
		}
	}

	private static void setUpArena(IntegratedServer server) {
		server.execute(() -> {
			ServerLevel level = server.overworld();
			for (int x = BASE.getX() - 3; x <= BASE.getX() + 16; x++) {
				for (int z = BASE.getZ() - 4; z <= BASE.getZ() + 6; z++) {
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
			level.setBlock(CASES.get(3).target(), Blocks.CARPET.yellow().defaultBlockState(), 3);
			level.setBlock(CASES.get(3).target().south(), Blocks.CARPET.yellow().defaultBlockState(), 3);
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

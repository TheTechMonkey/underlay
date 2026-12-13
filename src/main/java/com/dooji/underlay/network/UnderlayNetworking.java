package com.dooji.underlay.network;

import java.util.HashMap;
import java.util.Map;

import com.dooji.underlay.UnderlayManager;
import com.dooji.underlay.UnderlayDyeing;
import com.dooji.underlay.network.payloads.AddOverlayPayload;
import com.dooji.underlay.network.payloads.DyeOverlayPayload;
import com.dooji.underlay.network.payloads.PickItemFromOverlayPayload;
import com.dooji.underlay.network.payloads.RemoveOverlayPayload;
import com.dooji.underlay.network.payloads.RequestOverlaySyncPayload;
import com.dooji.underlay.network.payloads.SyncOverlaysPayload;

import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

public class UnderlayNetworking {
	public static void init() {
		PayloadTypeRegistry.clientboundPlay().register(SyncOverlaysPayload.ID, SyncOverlaysPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(AddOverlayPayload.ID, AddOverlayPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(RemoveOverlayPayload.ID, RemoveOverlayPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(RemoveOverlayPayload.ID, RemoveOverlayPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(PickItemFromOverlayPayload.ID, PickItemFromOverlayPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(RequestOverlaySyncPayload.ID, RequestOverlaySyncPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(DyeOverlayPayload.ID, DyeOverlayPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(com.dooji.underlay.network.payloads.PlaceUnderPayload.ID, com.dooji.underlay.network.payloads.PlaceUnderPayload.CODEC);

		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			syncOverlaysToPlayer(handler.getPlayer());
		});

		ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, from, to) -> {
			syncOverlaysToPlayer(player);
		});

		ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
			syncOverlaysToPlayer(newPlayer);
		});

		ServerPlayNetworking.registerGlobalReceiver(RemoveOverlayPayload.ID, (payload, context) -> {
			ServerPlayer player = context.player();
			ServerLevel world = (ServerLevel) player.level();
			BlockPos pos = payload.pos();

			if (!world.mayInteract(player, pos)) {
				return;
			}

			if (UnderlayManager.hasOverlay(world, pos)) {
				BlockState old = UnderlayManager.getOverlay(world, pos);
				UnderlayManager.removeOverlay(world, pos);
				
				if (!player.isCreative()) {
					Containers.dropItemStack(world, pos.getX(), pos.getY(), pos.getZ(), new ItemStack(old.getBlock()));
				}

				broadcastRemove(world, pos);
			}
		});

		ServerPlayNetworking.registerGlobalReceiver(PickItemFromOverlayPayload.ID, (payload, context) -> {
			ServerPlayer player = context.player();
			ServerLevel world = (ServerLevel) player.level();
			BlockPos pos = payload.pos();

			if (!world.mayInteract(player, pos)) {
				return;
			}

			if (UnderlayManager.hasOverlay(world, pos)) {
				BlockState overlayState = UnderlayManager.getOverlay(world, pos);
				ItemStack itemStack = overlayState.getCloneItemStack(world, pos, player.isCreative());
				
				if (!itemStack.isEmpty()) {
					if (itemStack.isItemEnabled(world.enabledFeatures())) {
						Inventory playerInventory = player.getInventory();
						int slotWithStack = playerInventory.findSlotMatchingItem(itemStack);
						
						if (slotWithStack != -1) {
							if (Inventory.isHotbarSlot(slotWithStack)) {
								playerInventory.setSelectedSlot(slotWithStack);
							} else {
								playerInventory.pickSlot(slotWithStack);
							}
						} else if (player.isCreative()) {
							playerInventory.addAndPickItem(itemStack);
						}

						player.connection.send(new ClientboundSetHeldSlotPacket(playerInventory.getSelectedSlot()));
						player.inventoryMenu.broadcastChanges();
					}
				}
			}
		});

		ServerPlayNetworking.registerGlobalReceiver(com.dooji.underlay.network.payloads.PlaceUnderPayload.ID, (payload, context) -> {
			ServerPlayer player = context.player();
			com.dooji.underlay.UnderlayPlacement.placeUnderFromClient(player, payload.pos(),
					payload.offHand() ? net.minecraft.world.InteractionHand.OFF_HAND : net.minecraft.world.InteractionHand.MAIN_HAND);
		});

		ServerPlayNetworking.registerGlobalReceiver(DyeOverlayPayload.ID, (payload, context) -> {
			ServerPlayer player = context.player();
			ServerLevel world = (ServerLevel) player.level();
			BlockPos pos = payload.pos();

			if (!world.mayInteract(player, pos) || !player.isWithinBlockInteractionRange(pos, 1.0) || !UnderlayManager.hasOverlay(world, pos)) {
				return;
			}

			InteractionHand hand = UnderlayDyeing.dyeColor(player.getMainHandItem()) != null ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
			ItemStack dye = player.getItemInHand(hand);
			BlockState recolored = UnderlayDyeing.recolored(UnderlayManager.getOverlay(world, pos), UnderlayDyeing.dyeColor(dye));
			if (recolored == null) {
				return;
			}

			UnderlayManager.replaceOverlay(world, pos, recolored);
			world.playSound(null, pos, SoundEvents.DYE_USE, SoundSource.BLOCKS, 1.0F, 1.0F);
			if (!player.isCreative()) {
				dye.shrink(1);
			}
			player.swing(hand, SwingAnimation.DEFAULT, true);
		});

		ServerPlayNetworking.registerGlobalReceiver(RequestOverlaySyncPayload.ID, (payload, context) -> {
			syncOverlaysToPlayer(context.player());
		});
	}

	public static void syncOverlaysToPlayer(ServerPlayer player) {
		ServerLevel world = (ServerLevel) player.level();

		Map<BlockPos, CompoundTag> tags = new HashMap<>();
		UnderlayManager.getOverlaysFor(world).forEach((pos, state) ->
			tags.put(pos, NbtUtils.writeBlockState(state))
		);

		ServerPlayNetworking.send(player, new SyncOverlaysPayload(tags));
	}

	public static void broadcastAdd(ServerLevel world, BlockPos pos) {
		CompoundTag tag = NbtUtils.writeBlockState(UnderlayManager.getOverlay(world, pos));
		AddOverlayPayload payload = new AddOverlayPayload(pos, tag);

		for (ServerPlayer p : world.players()) {
			ServerPlayNetworking.send(p, payload);
		}
	}

	public static void broadcastRemove(ServerLevel world, BlockPos pos) {
		RemoveOverlayPayload payload = new RemoveOverlayPayload(pos);

		for (ServerPlayer p : world.players()) {
			ServerPlayNetworking.send(p, payload);
		}
	}
}

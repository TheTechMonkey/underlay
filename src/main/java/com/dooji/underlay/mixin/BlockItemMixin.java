package com.dooji.underlay.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.dooji.underlay.UnderlayConfig;
import com.dooji.underlay.UnderlayManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.StandingAndWallBlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import com.dooji.underlay.UnderlayRegistry;

@Mixin(BlockItem.class)
public abstract class BlockItemMixin {
	@Shadow
	public abstract BlockPlaceContext updatePlacementContext(BlockPlaceContext context);

	@WrapMethod(method = "place")
	private InteractionResult underlay$carpetSwap(BlockPlaceContext context, Operation<InteractionResult> original) {
		com.dooji.underlay.UnderlayPlacement.beginPlace(context);
		try {
			return original.call(context);
		} finally {
			com.dooji.underlay.UnderlayPlacement.finishPlace();
		}
	}

	@Inject(method = "place", at = @At("HEAD"), cancellable = true)
	private void preventDupePlacement(BlockPlaceContext context, CallbackInfoReturnable<InteractionResult> cir) {
		BlockItem self = (BlockItem)(Object)this;
		Block block = self.getBlock();
		BlockPlaceContext placementContext = this.updatePlacementContext(context);
		if (placementContext == null) {
			return;
		}

		Level world = placementContext.getLevel();
		if (world.isClientSide()) {
			return;
		}

		BlockPos pos = placementContext.getClickedPos();
		if (UnderlayManager.hasOverlay(world, pos)) {
			BlockState overlay = UnderlayManager.getOverlay(world, pos);
			BlockState newState = resolveOverlayState(self, block, placementContext, context.getClickedFace());

			if (newState != null && overlay.getBlock() == newState.getBlock()) {
				cir.setReturnValue(InteractionResult.FAIL);
				cir.cancel();
				return;
			}
		}

		if (!UnderlayConfig.canPlaceOnReplaceableBlocks() || !world.getBlockState(pos).canBeReplaced(placementContext)) {
			return;
		}

		placeOverlay(context, placementContext, cir);
	}

	@Inject(method = "place", at = @At("RETURN"), cancellable = true)
	private void handleOverlayPlacement(BlockPlaceContext context, CallbackInfoReturnable<InteractionResult> cir) {
		InteractionResult result = cir.getReturnValue();
		if (result != null && result.consumesAction()) {
			return;
		}

		BlockPlaceContext placementContext = this.updatePlacementContext(context);
		if (placementContext == null) {
			return;
		}

		placeOverlay(context, placementContext, cir);
	}

	private void placeOverlay(BlockPlaceContext context, BlockPlaceContext placementContext, CallbackInfoReturnable<InteractionResult> cir) {
		BlockItem self = (BlockItem)(Object)this;
		Block block = self.getBlock();
		BlockPos pos = placementContext.getClickedPos();
		Level world = placementContext.getLevel();
		BlockState existing = world.getBlockState(pos);
		BlockState overlay = resolveOverlayState(self, block, placementContext, context.getClickedFace());
		if (overlay == null) {
			return;
		}

		if (existing.getBlock() == block && overlay.getBlock() == block) {
			return;
		}

		if (!world.isClientSide() && !UnderlayRegistry.isOverlayBlock((ServerLevel)world, block)) {
			return;
		}

		if (!world.isClientSide() && !UnderlayRegistry.canPlaceOverlayOn((ServerLevel)world, existing.getBlock())) {
			return;
		}

		if (existing.isAir() || Block.isShapeFullBlock(existing.getShape(world, pos)) || !existing.getFluidState().isEmpty()) {
			return;
		}

		if (!fitsBesideExisting(self, block, overlay, existing, world, pos)) {
			return;
		}

		ItemStack stack = context.getItemInHand();

		if (!world.isClientSide()) {
			Player player = context.getPlayer();
			if (!(player instanceof ServerPlayer serverPlayer)) {
				return;
			}

			if (!world.mayInteract(player, pos)) {
				cir.setReturnValue(InteractionResult.FAIL);
				cir.cancel();
				return;
			}

			UnderlayManager.addOverlay(serverPlayer, (ServerLevel)world, pos, overlay, block);

			if (!player.isCreative()) {
				stack.shrink(1);
			}

			BlockSoundSet sounds = overlay.getSounds(world);
			if (sounds.placeSound().isPresent()) {
				world.playSound(null, pos, sounds.placeSound().get(), SoundSource.BLOCKS, sounds.volume(), sounds.pitch());
			}
		}

		cir.setReturnValue(world.isClientSide() ? InteractionResult.SUCCESS : InteractionResult.SUCCESS_SERVER);
		cir.cancel();
	}

	/**
	 * True if the overlay would actually show beside the block already there. Without this, a slab
	 * whose normal placement was refused (for example because the player is standing in the spot,
	 * which happens all the time while building out a slab platform) was put inside the slab that
	 * was clicked, where it can't be seen, and the item was used up.
	 */
	private static boolean fitsBesideExisting(BlockItem self, Block block, BlockState overlay, BlockState existing, Level world, BlockPos pos) {
		// Another mod's placement (such as Stepper's mixed slab) is not something to keep as an overlay.
		if (overlay.getBlock() != block && !(self instanceof StandingAndWallBlockItem)) {
			return false;
		}
		VoxelShape overlayShape = overlay.getShape(world, pos);
		if (overlayShape.isEmpty()) {
			return true;
		}
		// The overlay has to stick out of the block that is already there.
		return Shapes.joinIsNotEmpty(overlayShape, existing.getShape(world, pos), BooleanOp.ONLY_FIRST);
	}

	private static BlockState resolveOverlayState(BlockItem self, Block fallbackBlock, BlockPlaceContext context, Direction clickedSide) {
		if (self instanceof StandingAndWallBlockItem verticalItem) {
			VerticallyAttachableBlockItemAccessor accessor = (VerticallyAttachableBlockItemAccessor)(Object)verticalItem;
			Block wallBlock = accessor.getWallBlock();

			if (clickedSide.getAxis().isHorizontal()) {
				BlockState wallState = wallBlock.getStateForPlacement(context);
				if (wallState != null) {
					return wallState;
				}
			}
		}

		return fallbackBlock.getStateForPlacement(context);
	}
}

package com.dooji.underlay.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.dooji.underlay.UnderlayPlacement;

import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;

/** 26.4 port: furniture placed onto a carpet takes the carpet's space and keeps it as an underlay. */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class BlockStateCarpetMixin {
	@Inject(method = "canBeReplaced(Lnet/minecraft/world/item/context/BlockPlaceContext;)Z", at = @At("HEAD"), cancellable = true)
	private void underlay$carpetUnderFurniture(BlockPlaceContext context, CallbackInfoReturnable<Boolean> cir) {
		if (UnderlayPlacement.carpetReplaceable((BlockState) (Object) this, context)) {
			cir.setReturnValue(true);
		}
	}

	@Inject(method = "canBeReplaced()Z", at = @At("HEAD"), cancellable = true)
	private void underlay$carpetUnderFootprint(CallbackInfoReturnable<Boolean> cir) {
		if (UnderlayPlacement.carpetReplaceableDuringPlace((BlockState) (Object) this)) {
			cir.setReturnValue(true);
		}
	}
}

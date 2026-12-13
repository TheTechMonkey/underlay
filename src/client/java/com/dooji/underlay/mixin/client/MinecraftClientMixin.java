package com.dooji.underlay.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.dooji.underlay.UnderlayClient;
import com.dooji.underlay.UnderlayManagerClient;
import com.dooji.underlay.UnderlayRaycast;
import com.dooji.underlay.UnderlayDyeing;
import com.dooji.underlay.network.payloads.DyeOverlayPayload;
import com.dooji.underlay.network.payloads.PickItemFromOverlayPayload;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

@Mixin(value = Minecraft.class, priority = 500)
public class MinecraftClientMixin {
    @Shadow public HitResult hitResult;
    
    @Inject(method = "tick", at = @At("TAIL"))
    private void overlayCrosshair(CallbackInfo ci) {
        Minecraft client = Minecraft.getInstance();
        HitResult originalTarget = this.hitResult;
        Player player = client.player;

        if (player == null) {
            return;
        }

        BlockHitResult overlayHit = UnderlayRaycast.trace(player, player.blockInteractionRange(), client.getDeltaTracker().getGameTimeDeltaTicks());
        HitResult chosenTarget = originalTarget;

        if (overlayHit != null) {
            Vec3 eye = player.getEyePosition(client.getDeltaTracker().getGameTimeDeltaTicks());
            double overlayDistanceSq = overlayHit.getLocation().distanceToSqr(eye);
            double originalDistanceSq = (originalTarget == null) ? Double.MAX_VALUE : originalTarget.getLocation().distanceToSqr(eye);

            boolean sameBlockPos = originalTarget instanceof BlockHitResult originalBlockHit && originalBlockHit.getBlockPos().equals(overlayHit.getBlockPos());
            if (overlayDistanceSq < originalDistanceSq && !sameBlockPos) chosenTarget = overlayHit;
        }

        this.hitResult = chosenTarget;
    }

    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void handleInitialBreaking(CallbackInfoReturnable<Boolean> cir) {
        Minecraft client = Minecraft.getInstance();

        BlockPos overlayPos = UnderlayClient.findOverlayUnderCrosshair(client);
        if (overlayPos != null) {
            UnderlayClient.breakOverlay(client, overlayPos);
            cir.setReturnValue(false);
            cir.cancel();
        }
    }

    @org.spongepowered.asm.mixin.Unique
    private static long underlay$lastPlaceUnder;

    // 26.4 port: carpet in hand + right-click a bed, anvil, table and so on slides the carpet under it.
    // Sent straight to the server so other mods' right-click handling can't swallow it.
    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void placeCarpetUnder(CallbackInfo ci) {
        Minecraft client = Minecraft.getInstance();
        Player player = client.player;
        if (player == null || client.level == null || !(this.hitResult instanceof BlockHitResult blockHit) || blockHit.getType() != HitResult.Type.BLOCK) {
            return;
        }
        BlockPos pos = blockHit.getBlockPos();
        if (player.getMainHandItem().getItem() instanceof net.minecraft.world.item.BlockItem mainItem
                && mainItem.getBlock() instanceof net.minecraft.world.level.block.CarpetBlock) {
            com.dooji.underlay.UnderlayPlacement.debug(client.level, "right-click reached Underlay holding carpet, target " + client.level.getBlockState(pos)
                    + ", sneaking " + player.isShiftKeyDown() + ", room under " + com.dooji.underlay.UnderlayPlacement.canHostCarpet(client.level, pos, client.level.getBlockState(pos)));
        }
        for (InteractionHand hand : InteractionHand.values()) {
            net.minecraft.world.item.ItemStack stack = player.getItemInHand(hand);
            if (!com.dooji.underlay.UnderlayPlacement.wantsPlaceUnder(player, client.level, pos, stack)) {
                continue;
            }
            long now = System.currentTimeMillis();
            if (now - underlay$lastPlaceUnder > 200) {
                underlay$lastPlaceUnder = now;
                com.dooji.underlay.UnderlayPlacement.debug(client.level, "right-click with carpet on " + client.level.getBlockState(pos) + ": asking server to slide it under");
                ClientPlayNetworking.send(new com.dooji.underlay.network.payloads.PlaceUnderPayload(pos, hand == InteractionHand.OFF_HAND));
                player.swing(hand, SwingAnimation.DEFAULT, false);
            }
            ci.cancel();
            return;
        }
    }

    // 26.4 port: right-clicking an overlay carpet with a dye recolors the carpet, not the block on top of it
    // (so dyeing the rug under a bed doesn't dye the bed). Matches Wool Tweaks for normal carpets.
    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void dyeOverlay(CallbackInfo ci) {
        Minecraft client = Minecraft.getInstance();
        Player player = client.player;
        if (player == null || player.isShiftKeyDown()) {
            return;
        }
        BlockPos overlayPos = UnderlayClient.findOverlayUnderCrosshair(client);
        if (overlayPos == null || !UnderlayManagerClient.hasOverlay(overlayPos)) {
            return;
        }
        DyeColor color = UnderlayDyeing.dyeColor(player.getMainHandItem());
        InteractionHand hand = InteractionHand.MAIN_HAND;
        if (color == null) {
            color = UnderlayDyeing.dyeColor(player.getOffhandItem());
            hand = InteractionHand.OFF_HAND;
        }
        BlockState overlay = UnderlayManagerClient.getOverlay(overlayPos);
        if (color == null || UnderlayDyeing.recolored(overlay, color) == null) {
            return;
        }
        ClientPlayNetworking.send(new DyeOverlayPayload(overlayPos));
        player.swing(hand, SwingAnimation.DEFAULT, false);
        ci.cancel();
    }

    @Inject(method = "pickBlockOrEntity", at = @At("HEAD"), cancellable = true)
    private void onItemPick(CallbackInfo ci) {
        Minecraft client = Minecraft.getInstance();
        BlockPos overlayPos = UnderlayClient.findOverlayUnderCrosshair(client);

        if (overlayPos != null && UnderlayManagerClient.hasOverlay(overlayPos)) {
            ClientPlayNetworking.send(new PickItemFromOverlayPayload(overlayPos));
            ci.cancel();
        }
    }
}

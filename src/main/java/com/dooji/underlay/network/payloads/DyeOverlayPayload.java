package com.dooji.underlay.network.payloads;

import com.dooji.underlay.Underlay;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Client asks to recolor the overlay at pos with the dye in hand (26.4 port addition). */
public record DyeOverlayPayload(BlockPos pos) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<DyeOverlayPayload> ID =
        new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(Underlay.MOD_ID, "dye_overlay"));

    public static final StreamCodec<FriendlyByteBuf, DyeOverlayPayload> CODEC =
        StreamCodec.composite(
            BlockPos.STREAM_CODEC,
            DyeOverlayPayload::pos,
            DyeOverlayPayload::new
        );

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}

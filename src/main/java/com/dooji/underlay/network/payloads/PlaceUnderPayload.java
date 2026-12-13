package com.dooji.underlay.network.payloads;

import com.dooji.underlay.Underlay;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Client asks to slide the carpet in hand under the block at pos (26.4 port addition). */
public record PlaceUnderPayload(BlockPos pos, boolean offHand) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<PlaceUnderPayload> ID =
        new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(Underlay.MOD_ID, "place_under"));

    public static final StreamCodec<FriendlyByteBuf, PlaceUnderPayload> CODEC =
        StreamCodec.composite(
            BlockPos.STREAM_CODEC, PlaceUnderPayload::pos,
            ByteBufCodecs.BOOL, PlaceUnderPayload::offHand,
            PlaceUnderPayload::new
        );

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}

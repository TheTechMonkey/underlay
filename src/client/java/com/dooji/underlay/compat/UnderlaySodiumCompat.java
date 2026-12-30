package com.dooji.underlay.compat;

import java.util.Map;

import com.dooji.underlay.ScaledBlockStateModel;

import net.caffeinemc.mods.sodium.client.render.chunk.compile.pipeline.BlockRenderCache;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.pipeline.BlockRenderer;

import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.state.BlockState;

public final class UnderlaySodiumCompat {
    private UnderlaySodiumCompat() {
    }

    public static void renderSectionOverlays(Map<BlockPos, BlockState> overlays, BlockRenderCache cache, BlockRenderer blockRenderer) {
        BlockPos.MutableBlockPos modelOffset = new BlockPos.MutableBlockPos();

        for (Map.Entry<BlockPos, BlockState> overlay : overlays.entrySet()) {
            BlockPos pos = overlay.getKey();
            BlockState state = overlay.getValue();
            BlockStateModel model = new ScaledBlockStateModel(cache.getBlockModels().get(state));

            modelOffset.set(
                SectionPos.sectionRelative(pos.getX()),
                SectionPos.sectionRelative(pos.getY()),
                SectionPos.sectionRelative(pos.getZ())
            );
            blockRenderer.renderModel(model, state, pos, modelOffset);
        }
    }
}

package com.dooji.underlay;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 26.4 port additions for carpets and furniture.
 *
 * Carpet into a block: right-clicking a bed, table, chest and so on with a carpet (not sneaking)
 * slides the carpet under it, before the block gets to use the click (sleeping, sitting, opening).
 *
 * Block onto a carpet: placing a non-full block (bed, table, chest, ...) onto a carpet puts the
 * block in the carpet's space and keeps the carpet as an underlay, so a rug doesn't need a gap
 * under the furniture. Full blocks still stack on top as usual.
 */
public final class UnderlayPlacement {
	private static final VoxelShape CARPET_SPACE = Shapes.box(0.0, 0.0, 0.0, 1.0, 1.0 / 16.0, 1.0);

	private record PendingCarpet(ServerLevel level, BlockPos pos, BlockState carpet) {
	}

	private static final ThreadLocal<List<PendingCarpet>> PENDING = ThreadLocal.withInitial(ArrayList::new);

	private UnderlayPlacement() {
	}

	public static void debug(Level level, String message) {
		Underlay.LOGGER.info("[underlay-debug " + (level != null && level.isClientSide() ? "client" : "server") + "] " + message);
	}

	/** True when a carpet fits under this block: something is there, it is not a full block, and the floor strip is not fully covered. */
	public static boolean canHostCarpet(Level level, BlockPos pos, BlockState state) {
		if (state.isAir() || !state.getFluidState().isEmpty() || UnderlayRegistry.isCarpetLike(state.getBlock()) || state.canBeReplaced()) {
			return false;
		}
		if (isDecocraft(state.getBlock())) {
			return true;
		}
		VoxelShape shape = state.getShape(level, pos);
		if (Block.isShapeFullBlock(shape)) {
			return false;
		}
		return Shapes.joinIsNotEmpty(CARPET_SPACE, shape, BooleanOp.ONLY_FIRST);
	}

	/** Decocraft furniture: its outlines cover the floor even where the model leaves room for a rug. */
	public static boolean isDecocraft(Block block) {
		return BuiltInRegistries.BLOCK.getKey(block).getNamespace().startsWith("decocraft");
	}

	private static final ThreadLocal<boolean[]> SWAP_ALLOWED = ThreadLocal.withInitial(() -> new boolean[1]);

	/** Mixin hook on the plain BlockState.canBeReplaced(): Decocraft checks a furniture footprint with it. */
	public static boolean carpetReplaceableDuringPlace(BlockState state) {
		return UnderlayRegistry.isCarpetLike(state.getBlock()) && SWAP_ALLOWED.get()[0];
	}

	private static boolean isPlainOverlayType(Block block) {
		return UnderlayRegistry.isDefaultOverlayType(block);
	}

	/** UseBlockCallback: carpet into an existing block's space. */
	public static InteractionResult onUseBlock(Player player, Level level, InteractionHand hand, BlockHitResult hit) {
		if (player.isSpectator() || player.isShiftKeyDown()) {
			return InteractionResult.PASS;
		}
		ItemStack stack = player.getItemInHand(hand);
		if (!(stack.getItem() instanceof BlockItem blockItem) || !UnderlayRegistry.isCarpetLike(blockItem.getBlock())) {
			return InteractionResult.PASS;
		}
		Block carpet = blockItem.getBlock();
		BlockPos pos = hit.getBlockPos();
		BlockState host = level.getBlockState(pos);
		if (!canHostCarpet(level, pos, host)) {
			debug(level, "carpet click on " + host + " at " + pos.toShortString() + ": no room under it, normal behavior");
			return InteractionResult.PASS;
		}
		debug(level, "carpet click on " + host + " at " + pos.toShortString() + ": sliding carpet under");
		if (level.isClientSide()) {
			return InteractionResult.SUCCESS;
		}
		if (!(player instanceof ServerPlayer serverPlayer) || !(level instanceof ServerLevel serverLevel)) {
			return InteractionResult.PASS;
		}
		if (!UnderlayRegistry.isOverlayBlock(serverLevel, carpet) || !UnderlayRegistry.canPlaceOverlayOn(serverLevel, host.getBlock())) {
			debug(level, "blocked by overlay registry rules");
			return InteractionResult.PASS;
		}
		if (UnderlayManager.hasOverlay(serverLevel, pos) && UnderlayManager.getOverlay(serverLevel, pos).getBlock() == carpet) {
			return InteractionResult.FAIL;
		}
		if (!serverLevel.mayInteract(player, pos)) {
			debug(level, "blocked: player may not build here");
			return InteractionResult.FAIL;
		}
		BlockState overlay = carpetOverlayState(carpet);
		UnderlayManager.addOverlay(serverPlayer, serverLevel, pos, overlay, carpet);
		debug(level, "overlay added: " + UnderlayManager.hasOverlay(serverLevel, pos));
		if (!player.isCreative()) {
			stack.shrink(1);
		}
		playPlace(serverLevel, pos, overlay);
		player.swing(hand, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		return InteractionResult.SUCCESS_SERVER;
	}

	/** True when this stack is a carpet that could slide under the block at pos (client-side check). */
	public static boolean wantsPlaceUnder(Player player, Level level, BlockPos pos, ItemStack stack) {
		if (player.isSpectator() || player.isShiftKeyDown()) {
			return false;
		}
		if (!(stack.getItem() instanceof BlockItem blockItem) || !UnderlayRegistry.isCarpetLike(blockItem.getBlock())) {
			return false;
		}
		return canHostCarpet(level, pos, level.getBlockState(pos));
	}

	/** Server side of the client's direct request (bypasses other mods' right-click handling). */
	public static void placeUnderFromClient(ServerPlayer player, BlockPos pos, InteractionHand hand) {
		if (!(player.level() instanceof ServerLevel level) || !player.isWithinBlockInteractionRange(pos, 1.0)) {
			debug(player.level(), "place-under request at " + pos.toShortString() + " ignored: out of reach");
			return;
		}
		ItemStack stack = player.getItemInHand(hand);
		if (!(stack.getItem() instanceof BlockItem blockItem) || !UnderlayRegistry.isCarpetLike(blockItem.getBlock())) {
			return;
		}
		Block carpet = blockItem.getBlock();
		BlockState host = level.getBlockState(pos);
		if (!canHostCarpet(level, pos, host)) {
			debug(level, "place-under request on " + host + ": no room under it");
			return;
		}
		if (!UnderlayRegistry.isOverlayBlock(level, carpet) || !UnderlayRegistry.canPlaceOverlayOn(level, host.getBlock())) {
			debug(level, "place-under request blocked by overlay registry rules");
			return;
		}
		if (UnderlayManager.hasOverlay(level, pos) && UnderlayManager.getOverlay(level, pos).getBlock() == carpet) {
			return;
		}
		if (!level.mayInteract(player, pos)) {
			debug(level, "place-under request blocked: player may not build here");
			return;
		}
		BlockState overlay = carpetOverlayState(carpet);
		UnderlayManager.addOverlay(player, level, pos, overlay, carpet);
		if (!player.isCreative()) {
			stack.shrink(1);
		}
		playPlace(level, pos, overlay);
		player.swing(hand, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		debug(level, "place-under request on " + host + ": overlay added " + UnderlayManager.hasOverlay(level, pos));
	}

	/** Mixin hook on BlockState.canBeReplaced(context): lets a non-full block take a carpet's space. */
	public static boolean carpetReplaceable(BlockState carpetState, BlockPlaceContext context) {
		if (!UnderlayRegistry.isCarpetLike(carpetState.getBlock())) {
			return false;
		}
		boolean ok = qualifiesForCarpetSwap(context);
		debug(context.getLevel(), "placing " + context.getItemInHand().getItem() + " onto carpet: " + (ok ? "takes carpet space" : "stacks on top"));
		return ok;
	}

	/** True when the item being placed is furniture-like: not sneaking, not a carpet or other overlay type, not a full block. */
	public static boolean qualifiesForCarpetSwap(BlockPlaceContext context) {
		Player player = context.getPlayer();
		if (player != null && player.isShiftKeyDown()) {
			return false;
		}
		if (!(context.getItemInHand().getItem() instanceof BlockItem blockItem)) {
			return false;
		}
		Block placing = blockItem.getBlock();
		if (UnderlayRegistry.isCarpetLike(placing) || isPlainOverlayType(placing)) {
			return false;
		}
		if (isDecocraft(placing)) {
			return true;
		}
		Level level = context.getLevel();
		VoxelShape shape;
		try {
			shape = placing.defaultBlockState().getShape(level, context.getClickedPos());
		} catch (RuntimeException e) {
			return false;
		}
		return !Block.isShapeFullBlock(shape) && Shapes.joinIsNotEmpty(CARPET_SPACE, shape, BooleanOp.ONLY_FIRST);
	}

	private static final ThreadLocal<int[]> PLACING = ThreadLocal.withInitial(() -> new int[1]);

	/** Mixin hook on Level.setBlock: remembers carpets overwritten while a block item is being placed. */
	public static void onSetBlock(Level level, BlockPos pos) {
		if (PLACING.get()[0] <= 0 || !(level instanceof ServerLevel serverLevel)) {
			return;
		}
		BlockState old = level.getBlockState(pos);
		if (!UnderlayRegistry.isCarpetLike(old.getBlock())) {
			return;
		}
		List<PendingCarpet> pending = PENDING.get();
		for (PendingCarpet entry : pending) {
			if (entry.pos().equals(pos) && entry.level() == serverLevel) {
				return;
			}
		}
		pending.add(new PendingCarpet(serverLevel, pos.immutable(), old));
	}

	/** Called when BlockItem.place starts. */
	public static void beginPlace(BlockPlaceContext context) {
		SWAP_ALLOWED.get()[0] = qualifiesForCarpetSwap(context);
		PLACING.get()[0] = 1;
		PENDING.get().clear();
	}

	/** Called when BlockItem.place returns: carpets that got covered become underlays. */
	public static void finishPlace() {
		PLACING.get()[0] = 0;
		SWAP_ALLOWED.get()[0] = false;
		List<PendingCarpet> pending = PENDING.get();
		if (pending.isEmpty()) {
			return;
		}
		List<PendingCarpet> copy = new ArrayList<>(pending);
		pending.clear();
		for (PendingCarpet entry : copy) {
			ServerLevel level = entry.level();
			BlockPos pos = entry.pos();
			BlockState now = level.getBlockState(pos);
			if (now == entry.carpet()) {
				continue;
			}
			debug(level, "carpet at " + pos.toShortString() + " covered by " + now);
			if (canHostCarpet(level, pos, now) && !UnderlayManager.hasOverlay(level, pos)) {
				UnderlayManager.addOverlayFromStructure(level, pos, entry.carpet());
				debug(level, "kept carpet as underlay: " + UnderlayManager.hasOverlay(level, pos));
			} else {
				Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, new ItemStack(entry.carpet().getBlock()));
			}
		}
	}

	/** Lying-flat state for a carpet; pale moss carpet needs its base turned on or it renders as nothing. */
	private static BlockState carpetOverlayState(Block carpet) {
		BlockState state = carpet.defaultBlockState();
		if (state.hasProperty(net.minecraft.world.level.block.MossyCarpetBlock.BASE)) {
			state = state.setValue(net.minecraft.world.level.block.MossyCarpetBlock.BASE, true);
		}
		return state;
	}

	private static void playPlace(ServerLevel level, BlockPos pos, BlockState state) {
		BlockSoundSet sounds = state.getSounds(level);
		if (sounds.placeSound().isPresent()) {
			level.playSound(null, pos, sounds.placeSound().get(), SoundSource.BLOCKS, sounds.volume(), sounds.pitch());
		}
	}
}

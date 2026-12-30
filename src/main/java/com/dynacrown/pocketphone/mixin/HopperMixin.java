package com.dynacrown.pocketphone.mixin;

import com.dynacrown.pocketphone.McLocks;

import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.Hopper;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A hopper under a locked chest would empty it, lock or no lock. It is stopped twice.
 *
 * <p>First, before a hopper or a hopper minecart does anything at all: when the block it would
 * take from, or the block it points at, has a lock, the move does not begin. That comes before
 * the game, Fabric or another mod (one that remembers which chest a hopper found last time, say)
 * has looked for the chest in its own way.
 *
 * <p>Second, where a hopper, a dropper or a crafter looks for the chest next to it: a chest with a
 * lock on it is not found. Fabric then looks a second time: see {@link LookupMixin}.
 */
@Mixin(HopperBlockEntity.class)
public abstract class HopperMixin {
	@Inject(method = "ejectItems", at = @At("HEAD"), cancellable = true, require = 0)
	private static void pocketphone$notIntoLocked(Level level, BlockPos pos, HopperBlockEntity hopper, CallbackInfoReturnable<Boolean> info) {
		if (McLocks.hopperGives(level, pos)) info.setReturnValue(false);
	}

	@Inject(method = "suckInItems", at = @At("HEAD"), cancellable = true, require = 0)
	private static void pocketphone$notOutOfLocked(Level level, Hopper hopper, CallbackInfoReturnable<Boolean> info) {
		if (hopper != null && McLocks.hopperTakes(level, hopper.getLevelX(), hopper.getLevelY(), hopper.getLevelZ())) info.setReturnValue(false);
	}

	@Inject(method = "getBlockContainer", at = @At("HEAD"), cancellable = true, require = 0)
	private static void pocketphone$notFound(Level level, BlockPos pos, BlockState state, CallbackInfoReturnable<Container> info) {
		if (McLocks.locked(level, pos, state)) info.setReturnValue(null);
	}
}

package com.dynacrown.pocketphone.mixin;

import com.dynacrown.pocketphone.McLocks;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Every change to a block of the world comes through here, whoever makes it: a zombie beating a
 * door down, a villager opening one, redstone, fire, the block under a door being dug away. A
 * block with a lock on it stays what it is, and a locked door stays shut: see {@link McLocks#keeps}.
 */
@Mixin(Level.class)
public abstract class LevelMixin {
	@Inject(method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z", at = @At("HEAD"), cancellable = true, require = 0)
	private void pocketphone$keepBlock(BlockPos pos, BlockState state, int flags, int depth, CallbackInfoReturnable<Boolean> info) {
		if (McLocks.keeps((Level) (Object) this, pos, state)) info.setReturnValue(false);
	}

	/** Breaking a block drops it first and takes it away after: a locked one is not even dropped. */
	@Inject(method = "destroyBlock(Lnet/minecraft/core/BlockPos;ZLnet/minecraft/world/entity/Entity;I)Z", at = @At("HEAD"), cancellable = true, require = 0)
	private void pocketphone$keepWhole(BlockPos pos, boolean drop, Entity by, int depth, CallbackInfoReturnable<Boolean> info) {
		if (McLocks.keeps((Level) (Object) this, pos)) info.setReturnValue(false);
	}
}

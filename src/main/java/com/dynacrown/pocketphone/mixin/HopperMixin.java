package com.dynacrown.pocketphone.mixin;

import com.dynacrown.pocketphone.McLocks;

import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A hopper under a locked chest would empty it, lock or no lock. Here a hopper (and a hopper
 * minecart) looks for the chest it takes from or gives to; a chest with a lock on it is not found.
 */
@Mixin(HopperBlockEntity.class)
public abstract class HopperMixin {
	@Inject(method = "getBlockContainer", at = @At("HEAD"), cancellable = true, require = 0)
	private static void pocketphone$notFromLocked(Level level, BlockPos pos, BlockState state, CallbackInfoReturnable<Container> info) {
		if (McLocks.locked(level, pos, state)) info.setReturnValue(null);
	}
}

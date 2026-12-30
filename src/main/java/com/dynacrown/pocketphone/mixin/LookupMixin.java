package com.dynacrown.pocketphone.mixin;

import com.dynacrown.pocketphone.McLocks;

import net.fabricmc.fabric.impl.lookup.block.BlockApiLookupImpl;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Where the game finds no chest, Fabric looks for one a second time, for hoppers, droppers,
 * crafters and for the pipes of other mods. That second look finds no locked chest either.
 */
@Mixin(value = BlockApiLookupImpl.class, remap = false)
public abstract class LookupMixin {
	@Inject(method = "find", at = @At("HEAD"), cancellable = true, require = 0)
	private void pocketphone$notInLocked(Level level, BlockPos pos, BlockState state, BlockEntity blockEntity, Object context, CallbackInfoReturnable<Object> info) {
		if (McLocks.keepsOut(this, level, pos, state)) info.setReturnValue(null);
	}
}

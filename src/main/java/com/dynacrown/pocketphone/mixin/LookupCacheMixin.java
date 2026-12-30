package com.dynacrown.pocketphone.mixin;

import com.dynacrown.pocketphone.McLocks;

import net.fabricmc.fabric.impl.lookup.block.BlockApiCacheImpl;
import net.fabricmc.fabric.impl.lookup.block.BlockApiLookupImpl;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** As {@link LookupMixin}, for mods that remember where they looked: their pipes find no locked chest either. */
@Mixin(value = BlockApiCacheImpl.class, remap = false)
public abstract class LookupCacheMixin {
	@Shadow
	@Final
	private BlockApiLookupImpl<?, ?> lookup;
	@Shadow
	@Final
	private ServerLevel level;
	@Shadow
	@Final
	private BlockPos pos;

	@Inject(method = "find", at = @At("HEAD"), cancellable = true, require = 0)
	private void pocketphone$notInLocked(BlockState state, Object context, CallbackInfoReturnable<Object> info) {
		if (McLocks.keepsOut(lookup, level, pos, state)) info.setReturnValue(null);
	}
}

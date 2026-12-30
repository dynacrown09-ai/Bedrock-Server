package com.dynacrown.pocketphone.mixin;

import java.util.List;

import com.dynacrown.pocketphone.McLocks;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ServerExplosion;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * An explosion first lists the blocks it will blow away. Blocks with a lock are struck off that
 * list: TNT, a creeper, a wither or a bed in the Nether leave a locked chest or door standing, and
 * nothing drops out of it.
 */
@Mixin(ServerExplosion.class)
public abstract class ExplosionMixin {
	@Shadow
	@Final
	private ServerLevel level;

	@Inject(method = "calculateExplodedPositions", at = @At("RETURN"), cancellable = true, require = 0)
	private void pocketphone$spare(CallbackInfoReturnable<List<BlockPos>> info) {
		List<BlockPos> spared = McLocks.spared(level, info.getReturnValue());
		if (spared != null) info.setReturnValue(spared);
	}
}

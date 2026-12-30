package com.dynacrown.pocketphone.mixin;

import java.util.List;

import com.dynacrown.pocketphone.McLocks;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.piston.PistonStructureResolver;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A piston works out what it will push and what it will break before it moves. When a block with a
 * lock is among them, it does not move at all, as if it stood before obsidian: a locked door is not
 * knocked off its hinges, and a locked gate or trapdoor is not shoved somewhere else.
 */
@Mixin(PistonStructureResolver.class)
public abstract class PistonMixin {
	@Shadow
	@Final
	private Level level;
	@Shadow
	@Final
	private List<BlockPos> toPush;
	@Shadow
	@Final
	private List<BlockPos> toDestroy;

	@Inject(method = "resolve", at = @At("RETURN"), cancellable = true, require = 0)
	private void pocketphone$stay(CallbackInfoReturnable<Boolean> info) {
		if (info.getReturnValueZ() && (McLocks.keepsAny(level, toPush) || McLocks.keepsAny(level, toDestroy))) info.setReturnValue(false);
	}
}

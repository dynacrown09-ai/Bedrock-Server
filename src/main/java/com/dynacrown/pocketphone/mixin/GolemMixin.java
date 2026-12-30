package com.dynacrown.pocketphone.mixin;

import java.util.Set;

import com.dynacrown.pocketphone.McLocks;

import net.minecraft.core.GlobalPos;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.TransportItemsBetweenContainers;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A copper golem carries things from copper chests to other chests. It picks the chest it walks to
 * here; one with a lock is never picked, so it takes nothing out of it and puts nothing in.
 */
@Mixin(TransportItemsBetweenContainers.class)
public abstract class GolemMixin {
	@Inject(method = "isTargetValidToPick", at = @At("HEAD"), cancellable = true, require = 0)
	private void pocketphone$notThisChest(PathfinderMob mob, Level level, BlockEntity entity, Set<GlobalPos> visited, Set<GlobalPos> unreachable, AABB area, CallbackInfoReturnable<Object> info) {
		if (entity != null && McLocks.locked(level, entity.getBlockPos(), entity.getBlockState())) info.setReturnValue(null);
	}
}

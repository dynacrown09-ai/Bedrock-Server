package com.dynacrown.pocketphone.mixin;

import com.dynacrown.pocketphone.McLocks;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Much of the game breaks a block in two steps: it drops the block as a thing, then takes the block
 * away. A locked block is not taken away (see {@link LevelMixin}), so it must not be dropped either,
 * or every try would leave a free copy of the door on the ground.
 */
@Mixin(Block.class)
public abstract class BlockMixin {
	@Inject(method = "dropResources(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)V", at = @At("HEAD"), cancellable = true, require = 0)
	private static void pocketphone$noDropsPlain(BlockState state, Level level, BlockPos pos, CallbackInfo info) {
		if (McLocks.keeps(level, pos)) info.cancel();
	}

	@Inject(method = "dropResources(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/LevelAccessor;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/entity/BlockEntity;)V", at = @At("HEAD"), cancellable = true, require = 0)
	private static void pocketphone$noDropsPushed(BlockState state, LevelAccessor level, BlockPos pos, BlockEntity entity, CallbackInfo info) {
		if (level instanceof Level world && McLocks.keeps(world, pos)) info.cancel();
	}

	@Inject(method = "dropResources(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/item/ItemStack;)V", at = @At("HEAD"), cancellable = true, require = 0)
	private static void pocketphone$noDropsBroken(BlockState state, Level level, BlockPos pos, BlockEntity entity, Entity breaker, ItemStack tool, CallbackInfo info) {
		if (McLocks.keeps(level, pos)) info.cancel();
	}
}

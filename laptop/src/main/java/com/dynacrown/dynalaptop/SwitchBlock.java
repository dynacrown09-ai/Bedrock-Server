package com.dynacrown.dynalaptop;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/** The switch: a small box that gives the redstone beside it a full signal while a laptop has it on. */
public final class SwitchBlock extends GearBlock {
	public static final BooleanProperty POWERED = BlockStateProperties.POWERED;

	public SwitchBlock(BlockBehaviour.Properties properties) {
		super(com.dynacrown.dynalaptop.core.Gear.SWITCH, new double[][] {{5, 0, 5, 11, 3, 11}, {7, 3, 7, 9, 4, 9}}, properties);
		registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(POWERED, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, POWERED);
	}

	@Override
	protected boolean isSignalSource(BlockState state) {
		return true;
	}

	@Override
	protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
		return state.getValue(POWERED) ? 15 : 0;
	}
}

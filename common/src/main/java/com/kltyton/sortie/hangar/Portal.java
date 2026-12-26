package com.kltyton.sortie.hangar;

import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;

/** Jamb, bottom guard, rail, luminaire, left/right numbers, intake and door leaf. */
public final class Portal extends Block {
    public static final DirectionProperty FACE=BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty PART=IntegerProperty.create("part",0,7);
    public Portal(){
        super(Properties.of().strength(4,9).noOcclusion().sound(SoundType.METAL).lightLevel(s->s.getValue(PART)==3?14:0));
        registerDefaultState(defaultBlockState().setValue(FACE,Direction.NORTH).setValue(PART,0));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){b.add(FACE,PART);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACE,c.getHorizontalDirection().getOpposite());}
    @Override public BlockState rotate(BlockState s,Rotation r){return s.setValue(FACE,r.rotate(s.getValue(FACE)));}
    @Override public BlockState mirror(BlockState s,Mirror m){return rotate(s,m.getRotation(s.getValue(FACE)));}
}

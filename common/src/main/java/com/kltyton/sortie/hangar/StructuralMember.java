package com.kltyton.sortie.hangar;

import net.minecraft.core.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.shapes.*;

public final class StructuralMember extends Block {
    public static final DirectionProperty FACE=BlockStateProperties.HORIZONTAL_FACING;
    private final boolean lamp;
    public StructuralMember(boolean lamp){
        super(Properties.of().strength(3,8).noOcclusion().sound(SoundType.METAL).lightLevel(s->lamp?15:0));
        this.lamp=lamp;
        registerDefaultState(defaultBlockState().setValue(FACE,Direction.NORTH));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){b.add(FACE);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACE,c.getHorizontalDirection());}
    @Override public VoxelShape getShape(BlockState s,BlockGetter level,BlockPos pos,CollisionContext ctx){
        int y=lamp?12:0;
        return s.getValue(FACE).getAxis()==Direction.Axis.Z?box(0,y,5,16,16,11):box(5,y,0,11,16,16);
    }
}

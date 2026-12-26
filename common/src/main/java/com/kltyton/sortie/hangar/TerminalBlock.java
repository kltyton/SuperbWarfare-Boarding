package com.kltyton.sortie.hangar;

import com.kltyton.sortie.Terminal;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.shapes.*;
import net.minecraft.world.level.material.PushReaction;

public final class TerminalBlock extends Block implements EntityBlock {
    public static final DirectionProperty FACE=BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape[] SHAPES=new VoxelShape[4];
    static {
        for(Direction f:Direction.Plane.HORIZONTAL){
            VoxelShape screen=switch(f){
                case NORTH -> box(0,12,7,16,23.5,15);
                case SOUTH -> box(0,12,1,16,23.5,9);
                case EAST -> box(1,12,0,9,23.5,16);
                default -> box(7,12,0,15,23.5,16);
            };
            SHAPES[f.get2DDataValue()]=Shapes.or(box(1,0,2,15,10,14),box(0,10,0,16,12.5,16),screen);
        }
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder){builder.add(FACE);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx){
        return ctx.getLevel().getBlockState(ctx.getClickedPos().above()).canBeReplaced()
                ?defaultBlockState().setValue(FACE,ctx.getHorizontalDirection().getOpposite()):null;
    }
    @Override public VoxelShape getShape(BlockState s,BlockGetter w,BlockPos p,CollisionContext c){return SHAPES[s.getValue(FACE).get2DDataValue()];}
    public TerminalBlock() {
        super(Properties.of().strength(4, 1200).sound(SoundType.METAL).lightLevel(s -> 5)
                .pushReaction(PushReaction.BLOCK).noOcclusion());
        registerDefaultState(defaultBlockState().setValue(FACE,Direction.NORTH));
    }
    @Override public BlockEntity newBlockEntity(BlockPos p, BlockState s) { return new Terminal(p,s); }
    @Override public void setPlacedBy(Level w, BlockPos p, BlockState s, LivingEntity placer, ItemStack stack) {
        if (!w.isClientSide && placer != null && w.getBlockEntity(p) instanceof Terminal h)
            h.setup(placer, placer.getDirection());
    }
    @Override public void onRemove(BlockState s, Level w, BlockPos p, BlockState next, boolean moving) {
        if (!s.is(next.getBlock()) && !w.isClientSide && w.getBlockEntity(p) instanceof Terminal h) h.breakOpen();
        super.onRemove(s,w,p,next,moving);
    }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level w, BlockState s, BlockEntityType<T> type) {
        return (level, pos, state, block) -> {
            if (block instanceof Terminal t) t.tick();
        };
    }
}

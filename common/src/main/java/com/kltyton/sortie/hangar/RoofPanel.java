package com.kltyton.sortie.hangar;

import net.minecraft.core.*;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.shapes.*;

/** A manually placed wall sheet uses profile 0. Roof sheets run from the ridge
 * to the eave. Their pitch is shared with the glazier and the construction crew. */
public final class RoofPanel extends Block {
    static final DirectionProperty FALL=BlockStateProperties.HORIZONTAL_FACING;
    static final IntegerProperty PROFILE=IntegerProperty.create("profile",0,36);
    private static final double PITCH=Math.sqrt(2)-1;
    private static final VoxelShape[][] SHAPES=new VoxelShape[37][4];
    static double top(int a){return 16.28-Math.max(0,a-1)*PITCH;}
    static int course(int a){return (int)Math.floor(top(a)-.63);}
    static BlockState sheet(Block material,Direction fall,int a,boolean end){
        return material.defaultBlockState().setValue(FALL,fall).setValue(PROFILE,1+a+(end?18:0));
    }
    static {
        for(int i=0;i<37;i++)for(Direction d:Direction.Plane.HORIZONTAL){
            int a=Math.floorMod(i-1,18);
            double high=top(a)-course(a);
            VoxelShape shape=Shapes.empty();
            for(int step=0;step<4;step++){
                double y=16*(high-(a==0?0:PITCH*(step+.5)/4));
                double low=i>18?0:y-3.2;
                double start=(d.getAxisDirection()==Direction.AxisDirection.POSITIVE?step:3-step)*4;
                shape=Shapes.or(shape,d.getAxis()==Direction.Axis.X?box(start,low,0,start+4,y,16):box(0,low,start,16,y,start+4));
            }
            SHAPES[i][d.get2DDataValue()]=i==0?Shapes.block():shape.optimize();
        }
    }
    public RoofPanel(Properties p){
        super(p.noOcclusion());
        registerDefaultState(defaultBlockState().setValue(PROFILE,0).setValue(FALL,Direction.EAST));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){b.add(FALL,PROFILE);}
    @Override public VoxelShape getShape(BlockState s,BlockGetter level,BlockPos pos,CollisionContext ctx){
        return SHAPES[s.getValue(PROFILE)][s.getValue(FALL).get2DDataValue()];
    }
    @Override public boolean skipRendering(BlockState s,BlockState next,Direction d){
        return next.is(this)&&s.getValue(PROFILE)==0&&next.getValue(PROFILE)==0||super.skipRendering(s,next,d);
    }
    @Override public BlockState rotate(BlockState s,Rotation r){return s.setValue(FALL,r.rotate(s.getValue(FALL)));}
    @Override public BlockState mirror(BlockState s,Mirror m){return rotate(s,m.getRotation(s.getValue(FALL)));}
}

package com.kltyton.sortie.hangar;

import com.kltyton.sortie.Sortie;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/** Compact exterior mesh of the actual blueprint. Bake once per orientation;
 * moving the aim point only changes the camera translation. */
public final class SitePlan {
    public record Face(float[] xyz,int shade){}
    public final List<Face> faces=new ArrayList<>();
    public final List<AABB> guides=new ArrayList<>();
    public SitePlan(Direction direction,boolean dock){
        Airfield field=new Airfield(BlockPos.ZERO,direction,dock);
        var cells=field.plan;
        // Collapse equal runs across the apron before emitting the drawing.

        for(var entry:cells.entrySet()){
            var pos=entry.getKey();
            var state=entry.getValue();
            float x=pos.getX(),y=pos.getY(),z=pos.getZ();
            if(y==-1){
                if(state.equals(cells.get(pos.west())))continue;
                int length=1;
                while(state.equals(cells.get(pos.east(length))))length++;
                int shade=state.is(Blocks.YELLOW_CONCRETE)||state.is(Blocks.WHITE_CONCRETE)?3:0;
                faces.add(new Face(new float[]{x,.035f,z,x,.035f,z+1,x+length,.035f,z+1,x+length,.035f,z},shade));
                continue;
            }
            boolean sheet=state.getBlock() instanceof RoofPanel&&state.getValue(RoofPanel.PROFILE)>0;
            int shade=state.is(Sortie.GLASS.get())?0:state.is(Sortie.POST.get())||state.is(Sortie.FRAME.get())?2:1;
            if(sheet){
                int n=(state.getValue(RoofPanel.PROFILE)-1)%18;
                var fall=state.getValue(RoofPanel.FALL);
                float high=(float)RoofPanel.top(n),low=high-(n==0?0:.41421356f);
                float left=fall==Direction.EAST?high:low,right=fall==Direction.EAST?low:high;
                if(fall.getAxis()==Direction.Axis.X)
                    faces.add(new Face(new float[]{x,left,z,x,left,z+1,x+1,right,z+1,x+1,right,z},shade));
                else{
                    float near=fall==Direction.SOUTH?high:low,far=fall==Direction.SOUTH?low:high;
                    faces.add(new Face(new float[]{x,near,z,x,far,z+1,x+1,far,z+1,x+1,near,z},shade));
                }
                // Turn the roof's end cap into the triangular infill visible on
                // the finished gable. The wall cells stop at the roof course.
                if(state.getValue(RoofPanel.PROFILE)>18){
                    for(Direction end:Direction.Plane.HORIZONTAL){
                        if(end.getAxis()==fall.getAxis()||cells.containsKey(pos.relative(end)))continue;
                        if(fall.getAxis()==Direction.Axis.X){
                            float plane=end==Direction.NORTH?z:z+1;
                            faces.add(new Face(new float[]{x,y,plane,x+1,y,plane,x+1,right,plane,x,left,plane},shade));
                        }else{
                            float plane=end==Direction.WEST?x:x+1;
                            float near=fall==Direction.SOUTH?high:low,far=fall==Direction.SOUTH?low:high;
                            faces.add(new Face(new float[]{plane,y,z,plane,y,z+1,plane,far,z+1,plane,near,z},shade));
                        }
                    }
                }
                continue;
            }
            for(var side:Direction.values()){
                if(cells.containsKey(pos.relative(side)))continue;
                float[] quad=switch(side){
                    case UP -> new float[]{x,y+1,z,x,y+1,z+1,x+1,y+1,z+1,x+1,y+1,z};
                    case DOWN -> new float[]{x,y,z,x+1,y,z,x+1,y,z+1,x,y,z+1};
                    case NORTH -> new float[]{x,y,z,x,y+1,z,x+1,y+1,z,x+1,y,z};
                    case SOUTH -> new float[]{x,y,z+1,x+1,y,z+1,x+1,y+1,z+1,x,y+1,z+1};
                    case WEST -> new float[]{x,y,z,x,y,z+1,x,y+1,z+1,x,y+1,z};
                    case EAST -> new float[]{x+1,y,z,x+1,y+1,z,x+1,y+1,z+1,x+1,y,z+1};
                };
                faces.add(new Face(quad,shade));
            }
        }
        if(dock){
            for(int lane:new int[]{-2,26})guides.add(new AABB(field.at(lane,0,0)).minmax(new AABB(field.at(lane<0?2:29,0,36))));
        }else{
            for(int side:new int[]{-3,31})for(int z=0;z<=36;z+=6)
                guides.add(new AABB(field.at(side,0,z)).minmax(new AABB(field.at(side,8,z))));
            guides.add(new AABB(field.at(-3,0,0)).minmax(new AABB(field.at(31,0,36))));
        }
        guides.add(new AABB(field.desk).expandTowards(0,.48,0));
    }
}

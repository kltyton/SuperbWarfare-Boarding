package com.kltyton.sortie.client;

import com.kltyton.sortie.hangar.VehicleGeometry;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** A bridge crane on fixed longitudinal rails. Only the cross-travel carriage,
 * the bridge and its reeved cables travel between installation sites. */
final class AssemblyCrane {
    private final Vec3[] feet=new Vec3[4];
    private final Vec3 axis,forward,origin;
    private final double width,depth;
    private double height,extension=1;
    void deploy(double fraction){extension=Mth.clamp(fraction,0,1);}

    AssemblyCrane(Entity v){
        var spec=VehicleGeometry.profile(v);
        origin=v.position();
        width=Math.max(2.48,spec.halfWidth()+1.28);
        depth=Math.max(2.26,spec.halfLength()+1.26);
        axis=GroundCrew.at(v,1,0,0).subtract(origin);
        forward=GroundCrew.at(v,0,0,1).subtract(origin);
        double room=Math.max(3.8,spec.height()+Math.min(2.44,depth*.36)+1.26);
        for(int i=0;i<4;i++){
            Vec3 floor=PilotShow.support(v,GroundCrew.at(v,i%2==0?-width:width,0,i<2?-depth:depth));
            if(floor==null||Math.abs(floor.y-origin.y)>.34)return;
            feet[i]=floor;
        }
        // Reserve vertical clearance once, also accounting for a real hangar's beams.
        for(double x=-width;x<width+.5;x+=1)for(double z=-depth;z<depth+.5;z+=1){
            var column=BlockPos.containing(GroundCrew.at(v,x,0,z));
            for(int y=(int)Math.ceil(spec.height());y<=room+1;y++){
                var p=column.above(y);
                if(!v.level().getBlockState(p).getCollisionShape(v.level(),p).isEmpty()){
                    room=Math.min(room,y-.42);break;
                }
            }
        }
        if(room>spec.height()+.66)height=origin.y+room;
    }
    private Vec3 onRail(Vec3 foot){
        double elevation=Math.min(1,extension/.56);
        return new Vec3(foot.x,origin.y+(height-origin.y)*elevation,foot.z);
    }
    void render(Scene s,Entity v,AssemblyLift current,AssemblyLift next,float t){
        if(height==0||extension<.005||s.camera().distanceToSqr(origin)>72*72)return;
        int light=LevelRenderer.getLightColor(v.level(),v.blockPosition().above());
        double raise=Math.min(1,extension/.56);
        for(var base:feet){
            bar(s,base,onRail(base),.112,Blocks.GRAY_CONCRETE,light);
            Vec3 foot=base.add(0,.07*raise,0),brace=forward.scale(.44*raise);
            bar(s,foot.add(brace),foot.subtract(brace),.14,Blocks.GRAY_CONCRETE,light);
            for(int sign=-1;sign<=1;sign+=2)
                bar(s,foot.add(brace.scale(sign)),base.add(0,.89*raise,0),.07,Blocks.YELLOW_TERRACOTTA,light);
        }
        for(int i=0;i<2;i++)bar(s,onRail(feet[i]),onRail(feet[i+2]),.132,Blocks.GRAY_CONCRETE,light);
        // Fold the bridge at the back of the bay before lowering the masts.
        if(extension<=.56)return;
        double span=(extension-.56)/.44;
        Vec3 parked=origin.add(axis.scale(width-.56)).add(forward.scale(-depth+.6));
        Vec3 pick=current==null?null:current.pickup(s);
        Vec3 upcoming=next==null?null:next.pickup(s);
        double release=current==null?0:current.release(t);
        Vec3 guide=(pick==null?parked:pick).lerp(upcoming==null?parked:upcoming,release).subtract(origin);
        double x=Mth.clamp(guide.dot(axis),.42-width,width-.42);
        double z=Mth.clamp(guide.dot(forward),.22-depth,depth-.22);
        Vec3 center=onRail(origin).add(forward.scale(-depth+.26+span*(z+depth-.26))).add(0,-.128,0);
        bar(s,center.add(axis.scale(width*(1-2*span))),center.add(axis.scale(width)),.148,Blocks.YELLOW_TERRACOTTA,light);
        Vec3 hook=center.add(axis.scale(width+(x-width)*span)).add(0,-.086,0);
        bar(s,hook.add(axis.scale(-.32)),hook.add(axis.scale(.32)),.244,Blocks.GRAY_CONCRETE,light);
        double reach=pick==null?.32:Math.max(.24,hook.y-pick.y-.074);
        double line=span*(.32+(reach-.32)*(current==null?0:current.lower(t))*(1-release));
        Vec3 lock=hook.add(0,-line,0);
        for(int sign=-1;sign<=1;sign+=2)
            bar(s,hook.add(axis.scale(.10*sign)),lock.add(axis.scale(.045*sign)),.022,Blocks.BLACK_CONCRETE,light);
        bar(s,lock.add(0,-.072,0),lock.add(0,.13,0),.15,Blocks.YELLOW_TERRACOTTA,light);
    }
    private static void bar(Scene s,Vec3 a,Vec3 b,double width,Block block,int light){
        Vec3 delta=b.subtract(a),r=a.lerp(b,.5).subtract(s.camera());
        if(delta.lengthSqr()<.000001)return;
        var p=s.pose();
        p.pushPose();p.translate(r.x,r.y,r.z);
        p.mulPose(new Quaternionf().rotationTo(new Vector3f(0,1,0),delta.toVector3f().normalize()));
        s.part(block,0,0,0,width,delta.length(),width,light);
        p.popPose();
    }
}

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
    private double height=Double.NaN,extension=1;
    void deploy(double fraction){extension=Mth.clamp(fraction,0,1);}

    AssemblyCrane(Entity v){
        var spec=VehicleGeometry.profile(v);
        origin=v.position();
        width=Math.max(8.2,Math.min(11.35,spec.halfWidth()+1.1));
        depth=Math.max(9.38,Math.min(13.48,spec.halfLength()+1.26));
        axis=GroundCrew.at(v,1,0,0).subtract(origin);
        forward=GroundCrew.at(v,0,0,1).subtract(origin);
        double room=Math.max(5.68,spec.height()+2.82);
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
        height=origin.y+room;
    }
    double maxHeight(){return Double.isFinite(height)?height:origin.y+6.8;}
    private Vec3 onRail(Vec3 foot){
        double elevation=Math.min(1,extension/.56);
        return new Vec3(foot.x,origin.y+(height-origin.y)*elevation,foot.z);
    }
    void render(Scene s,Entity v,AssemblyLift current,AssemblyLift next,float t){
        if(!Double.isFinite(height)||extension<.005||s.camera().distanceToSqr(origin)>72*72)return;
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
        Vec3 pick=current==null||current.jack||!current.ready()?null:current.hook(s);
        Vec3 upcoming=next==null||next.jack||!next.ready()?null:next.hook(s);
        double transfer=current==null?Mth.smoothstep(Mth.clamp(t/.087,0,1)):current.bridge();
        Vec3 guide=(pick==null?parked:pick).lerp(upcoming==null?parked:upcoming,transfer).subtract(origin);
        double x=Mth.clamp(guide.dot(axis),.42-width,width-.42);
        double z=Mth.clamp(guide.dot(forward),.22-depth,depth-.22);
        Vec3 center=onRail(origin).add(forward.scale(-depth+.26+span*(z+depth-.26))).add(0,-.128,0);
        for(int side=-1;side<=1;side+=2){
            Vec3 girder=center.add(forward.scale(side*.155));
            bar(s,girder.add(axis.scale(width*(1-2*span))),girder.add(axis.scale(width)),.156,Blocks.YELLOW_TERRACOTTA,light);
            Vec3 end=side<0?center.add(axis.scale(width*(1-2*span))):center.add(axis.scale(width));
            bar(s,end.add(forward.scale(-.44)),end.add(forward.scale(.44)),.188,Blocks.GRAY_CONCRETE,light);
        }
        Vec3 hook=center.add(axis.scale(width+(x-width)*span)).add(0,-.086,0);
        bar(s,hook.add(axis.scale(-.39)),hook.add(axis.scale(.39)),.29,Blocks.GRAY_CONCRETE,light);
        bar(s,hook.add(axis.scale(-.31)).add(0,-.134,0),hook.add(axis.scale(.31)).add(0,-.134,0),.10,Blocks.BLACK_CONCRETE,light);
        double paid=pick==null?0:current.winch();
        Vec3 lock=hook.add(0,-.37*span,0);
        if(pick!=null)lock=lock.lerp(pick.add(0,.27,0),paid);
        for(int sign=-1;sign<=1;sign+=2)
            bar(s,hook.add(axis.scale(.18*sign)),lock.add(axis.scale(.072*sign)),.045,Blocks.BLACK_CONCRETE,light);
        bar(s,lock.add(0,-.10,0),lock.add(0,.14,0),.176,Blocks.YELLOW_TERRACOTTA,light);
        bar(s,lock.add(0,-.21,0),lock.add(0,-.075,0),.068,Blocks.IRON_BLOCK,light);
        Vec3 cross=lock.add(0,-.23,0);
        double spread=pick==null?0:current.clamp();
        // One continuous spreader, with short lateral outriggers. Radial bars
        // sharing a start point used to overlap and fight for the same depth.
        var targets=new java.util.ArrayList<Vec3>();
        if(pick!=null&&spread>.0001){
            if(current.fixture()){
                for(var mount:current.mounts())if(mount.min.isFinite())targets.add(current.clampPoint(s,mount));
            }else{
                targets.add(current.grip(s,0));targets.add(current.grip(s,1));
            }
        }
        double back=-.245,front=.245;
        for(Vec3 point:targets){
            double offset=point.subtract(cross).dot(forward)*spread;
            back=Math.min(back,offset-.04);front=Math.max(front,offset+.04);
        }
        bar(s,cross.add(forward.scale(back)),cross.add(forward.scale(front)),.107,Blocks.GRAY_CONCRETE,light);
        for(Vec3 point:targets){
            Vec3 arm=cross.lerp(new Vec3(point.x,cross.y,point.z),spread);
            Vec3 base=cross.add(forward.scale(arm.subtract(cross).dot(forward)));
            Vec3 shoe=arm.lerp(point,spread);
            bar(s,base,arm,.071*spread,Blocks.IRON_BLOCK,light);
            bar(s,arm,shoe,.044*spread,Blocks.YELLOW_TERRACOTTA,light);
            bar(s,shoe,shoe.add(0,.079*spread,0),.113*spread,Blocks.BLACK_CONCRETE,light);
        }
    }
    static void bar(Scene s,Vec3 a,Vec3 b,double width,Block block,int light){
        Vec3 delta=b.subtract(a),r=a.lerp(b,.5).subtract(s.camera());
        if(delta.lengthSqr()<.000001||width<.001)return;
        // The ends of a beam are interchangeable. Never ask rotationTo to
        // resolve a near-180-degree rotation for a vertical sling.
        if(delta.y<-.00001)delta=delta.scale(-1);
        var p=s.pose();
        p.pushPose();p.translate(r.x,r.y,r.z);
        p.mulPose(new Quaternionf().rotationTo(new Vector3f(0,1,0),delta.toVector3f().normalize()));
        s.part(block,0,0,0,width,delta.length(),width,light);
        p.popPose();
    }
}

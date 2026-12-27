package com.kltyton.sortie.client;

import com.kltyton.sortie.hangar.Vehicles;

import com.kltyton.sortie.Settings;
import com.kltyton.sortie.hangar.*;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** One workcell per loaded terminal. Everything, including the tool contact,
 * is evaluated on the level clock. No fake passengers or simulation entities. */
final class AssemblyScene {
    private static final Minecraft MC=Minecraft.getInstance();
    private final List<Post> posts=new ArrayList<>();
    private final Entity v;
    private final AssemblyTransport transport;
    private record Floor(BlockPos offset,net.minecraft.core.Direction facing,AssemblyTransport lanes){}
    private static final java.util.Map<Hangar,Floor> idle=new java.util.WeakHashMap<>();
    // A second job may be submitted while the first team is still packing up.
    // Store one position per post, never chain finished work orders.
    private final Vec3[] handover=new Vec3[6];
    private AssemblyCrane crane,previousCrane;
    private double inheritedLift;
    private long previousFinish;
    private static final int PACK_UP_TICKS=170;
    private final List<Line> lines=new ArrayList<>();
    private record Line(Vec3 start,Vec3 end,float yaw,boolean delivery,CrewGaze neck){}
    private static final double AISLE=9.45;
    private boolean endStations;
    static AssemblyTransport floor(Hangar h){
        var cell=idle.get(h);
        return cell==null?null:cell.lanes();
    }
    private static Vec3 home(Hangar h,Berth station,int index){
        int side=index%2==0?-1:1;
        double z=index<2?4.83:index<4?-4.18:side*7.18;
        double x=side*(index<4?AISLE:AISLE+1.46);
        var raw=station.local(h.getBlockPos(),x,0,z);
        var feet=PilotShow.support(h.getLevel(),raw);
        if(feet==null||Math.abs(feet.y-raw.y)>.19)return null;
        // The fixed trolley must fit on the same floor as its operator.
        if(index<5){
            float angle=station.facing.toYRot()+(index==4?0:side*90);
            for(int k=-1;k<=1;k+=2){
                var wheel=feet.add(new Vec3(.28*k,0,index==4?1.51:1.15).yRot(-angle*Mth.DEG_TO_RAD));
                var track=PilotShow.support(h.getLevel(),wheel);
                if(track==null||Math.abs(track.y-feet.y)>.08)return null;
            }
        }
        return feet;
    }
    // Reject the entire excursion if the walkway or either wheel track
    // crosses a hole. Never warp the operator back to the job when blocked.
    private static boolean passable(Entity v,Vec3 origin,Vec3 goal,float yaw,boolean pushing){
        if(goal==null||Math.abs(origin.y-goal.y)>.08)return false;
        int steps=Math.max(1,(int)Math.ceil(origin.distanceTo(goal)*4));
        Vec3 ahead=new Vec3(0,0,.93).yRot(-yaw*Mth.DEG_TO_RAD);
        for(int i=0;i<=steps;i++){
            Vec3 foot=origin.lerp(goal,(double)i/steps);
            Vec3 floor=PilotShow.support(v,foot);
            if(floor==null||Math.abs(floor.y-origin.y)>.08)return false;
            if(pushing){
                Vec3 wheel=PilotShow.support(v,foot.add(ahead));
                if(wheel==null||Math.abs(wheel.y-origin.y)>.08)return false;
            }
        }
        return true;
    }
    private static int light(Vec3 feet){
        return LevelRenderer.getLightColor(MC.level,BlockPos.containing(feet.add(0,1,0)));
    }
    // The same staff and folded jigs are visible before an order starts
    // and after it clears. All six stations are anchored to the actual bay.
    static void standby(Scene s,Hangar h){
        var bay=h.bays[0];
        if(bay==null||h.workStage>=0||s.camera().distanceToSqr(bay.at(h.getBlockPos()))>72*72)return;
        var floor=idle.get(h);
        // A server refresh deserializes a fresh Berth for the same location.
        // Reuse its checked tracks across the last frame of the presentation.
        if(floor==null||!floor.offset.equals(bay.offset)||floor.facing!=bay.facing){
            floor=new Floor(bay.offset,bay.facing,new AssemblyTransport(h,bay));
            idle.put(h,floor);
        }
        floor.lanes.paint(s,List.of());
        double time=s.clock();
        for(int i=0;i<6;i++){
            Vec3 at=home(h,bay,i);
            if(at==null)continue;
            int side=i%2==0?-1:1;
            float yaw=bay.facing.toYRot();
            if(i>=4){
                delivery(s,new Line(at,at,yaw+(i==4?0:180),i==4,CrewGaze.at(h,i)),at,time,0,0);
            }else{
                Post post=new Post(at,at,yaw+side*90,i==0||i==3,i*13,0,CrewGaze.at(h,i));
                fitter(s,post,at,time,0,0,0,false);
            }
        }
    }
    private Workshop.Display job;
    private record Post(Vec3 home,Vec3 feet,float yaw,boolean welder,int offset,double reach,CrewGaze neck){
        Vec3 local(double x,double y,double z){
            return feet.add(new Vec3(x,y,z).yRot(-yaw*Mth.DEG_TO_RAD));
        }
        Vec3 tip(double time){return local((-2.4+(welder?CrewRig.seam(time):0))/16,welder?15.62/16:18.58/16,.7625);}
    }
    private AssemblyScene(Hangar h,Workshop.Display job){
        this.job=job;
        this.transport=new AssemblyTransport(h,job.station());
        // Keep the checked lanes as the idle floor. At the handoff only
        // one of render() and standby() can submit carts for this bay.
        idle.put(h,new Floor(job.station().offset,job.station().facing,transport));
        v=Vehicles.create(h.getLevel(),job.vehicle(),h.getBlockPos(),job.station());
        if(v==null)return;
        var shape=VehicleGeometry.profile(v);
        boolean aircraft="AIRPLANE".equals(Vehicles.kind(v));
        boolean big=shape.halfLength()>3.5;
        endStations=new AssemblyRecipe(Vehicles.key(v),Vehicles.kind(v)).runningGear();
        double w=shape.halfWidth();
        double zFront=shape.halfLength();
        for(int i=4;i<6;i++){
            Vec3 start=home(h,job.station(),i);
            if(start==null)continue;
            float yaw=v.getYRot()+(i==4?0:180);
            Vec3 goal=GroundCrew.at(v,(i==4?-1:1)*(AISLE+1.46),0,i==4?-4.72:4.48);
            if(w>AISLE||!passable(v,start,goal,yaw,i==4))goal=start;
            lines.add(new Line(start,goal,yaw,i==4,CrewGaze.at(h,i)));
        }
        for(int i=0;i<4;i++){
            Vec3 home=home(h,job.station(),i);
            if(home==null)continue;
            int side=i%2==0?-1:1;
            float yaw=v.getYRot()+side*90;
            double z=zFront*(big?(i<2?.52:-.37):.24);
            // The running-gear tools travel up both flanks. Service the front
            // and rear cross-members from the ends, outside their swept volume.
            if(endStations)yaw=v.getYRot()+(i<2?180:0);
            double r=aircraft?Math.max(1.48,Math.min(w*(i<2?.25:.40),i<2?2.14:3.4)):w;
            Vec3 end=home;
            double reach=0;
            if(big||i<2)for(int k=0;k<9;k++){
                double x=r+.80+k*.47;
                if(x>AISLE-.32)break;
                Vec3 target=endStations?PilotShow.support(v,GroundCrew.at(v,side*Math.max(.73,w*.53),0,
                        (i<2?1:-1)*(zFront+.87+(i%2)*.21+k*.47))):PilotShow.support(v,GroundCrew.at(v,side*x,0,z));
                if(!passable(v,home,target,yaw,true))continue;
                end=target;reach=x;break;
            }
            posts.add(new Post(home,end,yaw,i==0||i==3,i*13,reach,CrewGaze.at(h,i)));
        }
    }
    static boolean live(Hangar h){
        var job=h.assembly();
        return job!=null&&(!job.delivered()||MC.level.getGameTime()-job.finish()<Workshop.REVEAL_TICKS);
    }
    // Collecting the item may invalidate the presentation before the crew
    // have walked back. Only retire the product, not the people and trolley.
    boolean packingUp(){
        long age=MC.level.getGameTime()-job.finish();
        if(v==null||age< -2||age>=PACK_UP_TICKS)return false;
        if(!job.delivered())job=new Workshop.Display(job.id(),job.vehicle(),job.station(),
                job.duration(),Math.min(MC.level.getGameTime(),job.finish()),true);
        return true;
    }
    static AssemblyScene update(Hangar h,AssemblyScene old){
        var order=h.assembly();
        if(order==null)return null;
        if(old!=null&&old.job.id()==order.id()){
            old.job=order;return old;
        }
        var scene=new AssemblyScene(h,order);
        if(old!=null&&old.v!=null&&scene.v!=null&&old.job.delivered()
                &&old.v.position().distanceToSqr(scene.v.position())<.01&&old.v.getYRot()==scene.v.getYRot()){
            double left=old.job.finish()-MC.level.getGameTime();
            double elapsed=old.job.duration()-left;
            if(left> -56&&old.crane!=null){
                // Identical fixtures reverse their descent. For a different
                // footprint the previous fixture finishes folding in place.
                if(Vehicles.key(scene.v).equals(Vehicles.key(old.v))){
                    scene.crane=old.crane;
                    scene.inheritedLift=ease((left+56)/52.);
                }else{
                    scene.previousCrane=old.crane;
                    scene.previousFinish=old.job.finish();
                }
            }
            if(left> -PACK_UP_TICKS){
                for(var p:old.posts)scene.handover[p.offset/13]=old.location(p,elapsed,left);
                for(var line:old.lines)scene.handover[line.delivery?4:5]=old.location(line,elapsed,left);
            }
        }
        return scene;
    }
    boolean active(){return v!=null&&(!job.delivered()||MC.level.getGameTime()-job.finish()<Workshop.REVEAL_TICKS);}
    private boolean quick(){
        return job.duration()==Workshop.QUICK_TICKS&&Vehicles.superb(v);
    }
    private double clock(Post p,long t,float dt){
        return (t-job.finish()+job.duration()+dt)*(quick()?1.38:1)+p.offset;
    }
    private static double rail(double u){
        // Short acceleration ramps with constant speed between them.
        double t=Mth.clamp(u,0,1),r=.14;
        return (t<r?t*t/(2*r):t>1-r?1-r-(1-t)*(1-t)/(2*r):t-r*.5)/(1-r);
    }
    private double approach(Post p){
        return Math.min(Math.min(job.duration()*(quick()?.28:.57),85),Math.max(22,p.home.distanceTo(p.feet)*(quick()?5.4:7.35)));
    }
    // Keep the cross aisle clear until the centre module has passed.
    private double release(Post p){
        if(endStations)return job.duration()*(p.offset<26?.196:.29)+p.offset*.17;
        return p.offset*.14+(p.offset==0||p.offset==26?Math.min(58,job.duration()*.117):12);
    }
    private double travel(Post p,double elapsed,double left){
        double path=p.home.distanceTo(p.feet);
        double span=approach(p);
        double arrive=rail((elapsed-release(p))/span);
        double depart=rail((-left-8-p.offset*.33)/Math.max(31,path*9.8));
        return arrive*(1-depart);
    }
    private Vec3 blend(Vec3 at,int id,double elapsed){
        Vec3 start=handover[id];
        return start==null?at:start.lerp(at,ease(elapsed/Math.min(42,job.duration()*.38)));
    }
    private Vec3 location(Post p,double elapsed,double left){
        return blend(p.home.lerp(p.feet,travel(p,elapsed,left)),p.offset/13,elapsed);
    }
    private Vec3 location(Line line,double elapsed,double left){
        double in=rail((elapsed-(line.delivery?1:8))/43.);
        double back=rail((-left-(line.delivery?14:21))/54.);
        return blend(line.start.lerp(line.end,in-back),line.delivery?4:5,elapsed);
    }
    private static double work(double t){
        // Break contact, check the joint and reposition the tool between passes.
        double cycle=t%152;
        return Math.min(ease(cycle/7.),1-ease((cycle-111)/8.));
    }
    private double contact(Post post){
        double frame=Math.max(.172,transport.fitted(0));
        return endStations?Math.max(frame,transport.fitted(post.offset<26?1:2)):frame;
    }
    private static boolean strike(double phase){
        return phase>=5&&phase<23&&((int)phase%7)!=2;
    }
    void tick(){
        if(!active()||MC.player.distanceToSqr(v)>72*72)return;
        long now=MC.level.getGameTime();
        if(job.delivered()){
            if(now==job.finish()+1)play(v.position(),"lock",.65f,1f);
            return;
        }
        transport.sound(job.progress(now,0));
        if(job.finish()-now<19||job.progress(now,0)<.207f)return;
        for(var p:posts){
            double time=clock(p,now,0),phase=time%38;
            double left=job.finish()-now;
            if(p.reach==0||job.progress(now,0)<contact(p)+.018||job.duration()-left-approach(p)-release(p)<21||work(time)<.985)continue;
            Vec3 tip=p.tip(time);
            if(p.welder){
                if(!strike(phase))continue;
                if((int)phase%9==5)play(tip,"weld",.58f,1.04f);
                if(now%5==0)MC.level.addParticle(ParticleTypes.SMOKE,tip.x,tip.y,tip.z,0,.032,0);
                MC.level.addParticle(ParticleTypes.ELECTRIC_SPARK,tip.x,tip.y,tip.z,.01,.027,-.01);
            }else if(phase>=15&&phase<(quick()?16.55:16)){
                play(tip,"wrench",.48f,.95f+.01f*p.offset);
            }
        }
    }
    static void play(Vec3 at,String name,float gain,float pitch){
        if(Settings.groundVolume<=0)return;
        var sound=net.minecraft.sounds.SoundEvent.createVariableRangeEvent(com.kltyton.sortie.Platform.id("sortie",name));
        MC.level.playLocalSound(at.x,at.y,at.z,sound,SoundSource.BLOCKS,Settings.groundVolume*gain,pitch,false);
    }
    private static double ease(double u){u=Mth.clamp(u,0,1);return u*u*(3-2*u);}
    void render(Scene s,boolean showProduct){
        if(!active()||s.camera().distanceToSqr(v.position())>128*128)return;
        long now=MC.level.getGameTime();
        float dt=s.delta(),progress=job.progress(now,dt);
        double left=job.finish()-now-dt;
        if(left> -56&&crane==null)crane=new AssemblyCrane(v);
        if(previousCrane!=null){
            double remaining=previousFinish+56-now-dt;
            if(remaining<=0)previousCrane=null;
            else{
                previousCrane.deploy(ease(remaining/52.));
                previousCrane.render(s,v,null,null,1);
            }
        }
        double deploy=inheritedLift+(1-inheritedLift)*ease((job.duration()-left)/21.);
        if(crane!=null)crane.deploy(Math.min(deploy,ease((left+56)/52.)));
        if(showProduct)s.assemblyModel(v,job.delivered()?1:Math.min(progress,.99999f),crane,transport);
        if(job.delivered()||!showProduct)transport.paint(s,List.of());
        if(job.delivered()&&crane!=null&&left> -56)crane.render(s,v,null,null,1);
        if(s.camera().distanceToSqr(v.position())>72*72)return;
        double elapsed=job.duration()-left;
        if(left>0)cradle(s,progress);
        for(var line:lines){
            double in=rail((elapsed-(line.delivery?1:8))/43.);
            double back=rail((-left-(line.delivery?14:21))/54.);
            delivery(s,line,location(line,elapsed,left),elapsed,in,back);
        }
        for(var p:posts){
            double t=clock(p,now,dt);
            double pos=travel(p,elapsed,left);
            double stationed=elapsed-approach(p)-release(p);
            double shield=p.reach==0?0:ease((stationed+3)/13)*ease((left+8)/14);
            double grip=p.reach==0?0:ease((stationed-10)/11)*ease((left-6)/13);
            double contact=contact(p);
            fitter(s,p,location(p,elapsed,left),t,pos,grip*ease((progress-contact)/.023),shield,left>10&&progress>contact);
        }
    }
    private static void fitter(Scene s,Post p,Vec3 feet,double time,double u,double grip,double shield,boolean working){
        int light=light(feet);
        double phase=time%38;
        double stroke=work(time);
        // Hold the torch near the seam between passes. Only withdraw to the
        // trolley on a real handover, not on every reset of the wrist.
        double fitting=(.68+.32*stroke)*grip;
        double beat=2*(phase<15?ease(phase/15.):1-ease((phase-15)/13.))-1;
        double distance=p.home.distanceTo(p.feet);
        double pace=ease(u*distance/.82)*ease((1-u)*distance/.95);
        double look=Math.sin(time*.077+p.offset);
        double direction=distance>.01?Math.toDegrees(Math.atan2(p.home.x-p.feet.x,p.feet.z-p.home.z)):p.yaw;
        float yaw=p.yaw+(float)(Mth.wrapDegrees(direction-p.yaw)*pace);
        // Keep watching the joint while the wrench resets between strokes.
        double watch=Math.max(p.welder?shield*.93:0,grip*(.84+.16*fitting));
        float gaze=(float)(watch*(p.welder?21:14)+(1-watch)*(6+look*5));
        CrewRig.paint(s,p.neck,feet,yaw,(float)((1-fitting)*look*17+beat*2*fitting),gaze,
                p.welder?"weld":"bolt",time,distance*u*Math.PI/.575,pace,fitting,beat,light,p.welder?shield:0);
        stand(s,p,feet,yaw,light,ease((u-.91)/.09));
        if(working&&p.welder&&shield>.999&&fitting>.995)arc(s,p,time);
    }
    private void cradle(Scene s,float progress){
        // The chassis sits on jacks until both sides of the running gear are fitted.
        var shape=VehicleGeometry.profile(v);
        double h=Math.min(shape.height()*.37,shape.halfLength()>3.5?1.3:.84);
        if(transport.supportHeight()>.14)h=Math.max(.11,transport.supportHeight()-.06);
        boolean bus=Vehicles.key(v).endsWith(":hiace");
        double d=shape.halfLength()*(bus?.49:.21);
        double supported=Math.max(.83,Math.max(transport.fitted(3),transport.fitted(4)));
        double extension=ease(progress/.072)*(1-ease((progress-supported)/Math.min(.093,.999-supported)));
        if(extension<.01)return;
        int light=LevelRenderer.getLightColor(MC.level,v.blockPosition().above());
        for(int side:new int[]{-1,1}){
            var feet=PilotShow.support(v,GroundCrew.at(v,0,0,side*d));
            if(feet==null||Math.abs(feet.y-v.getY())>.4)continue;
            var r=feet.subtract(s.camera());
            var m=s.pose();
            m.pushPose();m.translate(r.x,r.y,r.z);m.mulPose(Axis.YP.rotationDegrees(-v.getYRot()));
            m.scale(1,(float)extension,1);
            s.part(Blocks.GRAY_CONCRETE,0,.062,0,.83,.124,.38,light);
            s.part(Blocks.YELLOW_TERRACOTTA,0,.29*h,0,.31,.58*h,.28,light);
            s.part(Blocks.IRON_BLOCK,0,h*.77,0,.19,h*.46,.17,light);
            if(bus){
                s.part(Blocks.GRAY_CONCRETE,0,h-.077,0,1.70,.114,.22,light);
                if(side==1)for(int edge:new int[]{-1,1})
                    s.part(Blocks.BLACK_CONCRETE,edge*.68,h+.019,-d,.115,.085,d*3.48,light);
            }else s.part(Blocks.BLACK_CONCRETE,0,h,0,.66,.125,.32,light);
            m.popPose();
        }
    }
    private static void delivery(Scene s,Line line,Vec3 feet,double elapsed,double inbound,double back){
        double distance=line.end.distanceTo(line.start);
        double advance=inbound-back;
        int light=LevelRenderer.getLightColor(MC.level,BlockPos.containing(feet.add(0,1,0)));
        double pace=distance<.01?0:Math.max(Math.sin(inbound*Math.PI),Math.sin(back*Math.PI));
        float yaw=line.yaw;
        double stride=distance*advance*5.6;
        if(line.delivery){
            double unload=inbound*(1-back);
            CrewRig.paint(s,line.neck,feet,yaw,(float)(unload*22),9,"push",elapsed,stride,pace,1,0,light);
            var r=feet.subtract(s.camera());
            var m=s.pose();m.pushPose();m.translate(r.x,r.y,r.z);m.mulPose(Axis.YP.rotationDegrees(-yaw));
            for(double x:new double[]{-.295,.295}){
                for(double z:new double[]{.71,1.51}){
                    s.part(Blocks.BLACK_CONCRETE,x,.121,z,.123,.24,.24,light);
                    s.part(Blocks.GRAY_CONCRETE,x*1.03,.124,z,.13,.11,.11,light);
                }
                s.part(Blocks.IRON_BLOCK,x,.62,.58,.052,.73,.052,light);
            }
            s.part(Blocks.GRAY_CONCRETE,0,.27,1.12,.75,.1,1.19,light);
            s.part(Blocks.GRAY_CONCRETE,0,.99,.58,.72,.07,.065,light);
            s.part(Blocks.CYAN_TERRACOTTA,0,.49,1.37,.64,.34,.49,light);
            s.part(Blocks.GRAY_CONCRETE,0,.68,1.37,.65,.052,.5,light);
            for(int i=0;i<3;i++){
                s.part(Blocks.IRON_BLOCK,0,.36+i*.093,.81,.54,.082,.37,light);
                s.part(Blocks.GRAY_CONCRETE,.08,.399+i*.093,.81,.069,.014,.38,light);
            }
            m.popPose();
        }else{
            double face=ease((inbound-.65)/.35)*(1-ease(back/.24));
            double cycle=elapsed%158;
            boolean guide=cycle<69;
            double work=face*Math.min(ease((guide?cycle:cycle-69)/9),ease(((guide?69:158)-cycle)/10));
            float look=(float)(6+(guide?-12+Math.sin(elapsed*.1)*4:15+Math.sin(elapsed*.16)*7)*work);
            CrewRig.paint(s,line.neck,feet,yaw-(float)(face*83),(float)(-16*face),look,guide?"direct":"inspect",
                    elapsed,stride,pace,work,0,light);
        }
    }
    private static void stand(Scene scene,Post p,Vec3 feet,float yaw,int light,double extension){
        var stack=scene.pose();
        Vec3 r=feet.subtract(scene.camera());
        stack.pushPose();stack.translate(r.x,r.y,r.z);stack.mulPose(Axis.YP.rotationDegrees(-yaw));
        double y=.72+extension*((p.welder?.97625:1.16125)-.72);
        for(int side:new int[]{-1,1}){
            for(double z:new double[]{.72,1.15})
                scene.part(Blocks.BLACK_CONCRETE,side*.235,.092,z,.102,.184,.184,light);
            scene.part(Blocks.IRON_BLOCK,side*.274,.578,.59,.051,.79,.051,light);
        }
        scene.part(Blocks.GRAY_CONCRETE,0,.975,.59,.68,.055,.05,light);
        scene.part(Blocks.GRAY_CONCRETE,0,.204,.918,.56,.116,.66,light);
        scene.part(Blocks.BLACK_CONCRETE,-.08,.384,.938,.28,.29,.3,light);
        scene.part(Blocks.IRON_BLOCK,-.15,(y+.41)*.5,.886,.095,y-.41,.12,light);
        scene.part(Blocks.YELLOW_TERRACOTTA,-.15,.515,.89,.24,.086,.24,light);
        scene.part(Blocks.GRAY_CONCRETE,-.15,y,.874,.35,.32,.16,light);
        scene.part(Blocks.IRON_BLOCK,-.15,y,.779,.10,.10,.02,light);
        double length=.18+Math.max(0,Math.min(1.11,p.reach-1.82))*extension;
        scene.part(Blocks.GRAY_CONCRETE,-.15,y+.065,.91+length*.5,.115,.13,length,light);
        stack.popPose();
    }
    private static void ray(Scene scene,Vec3 a,Vec3 b,double width,boolean hot){
        Vec3 v=b.subtract(a),mid=a.lerp(b,.5).subtract(scene.camera());
        var stack=scene.pose();
        stack.pushPose();stack.translate(mid.x,mid.y,mid.z);
        stack.mulPose(new Quaternionf().rotationTo(new Vector3f(0,1,0),v.toVector3f().normalize()));
        scene.part(hot?Blocks.SEA_LANTERN:Blocks.ORANGE_CONCRETE,0,0,0,width,v.length(),width,0xf000f0);
        stack.popPose();
    }
    private static void arc(Scene s,Post p,double time){
        Vec3 tip=p.tip(time);
        // Ballistic trails use the ignition time, never a new random seed per render pass.
        for(int age=0;age<10;age++){
            int born=(int)time-age;
            if(!strike(born%38))continue;
            double t=time-born;
            for(int j=0;j<3;j++){
                double seed=born*21.19+j*133.31;
                Vec3 velocity=new Vec3(Math.cos(seed)*.082,.021+.068*Math.abs(Math.sin(seed*1.38)),-.035-.064*Math.abs(Math.sin(seed)))
                        .yRot(-p.yaw*Mth.DEG_TO_RAD);
                double prev=Math.max(0,t-.64);
                Vec3 origin=p.tip(born);
                Vec3 a=origin.add(velocity.scale(prev)).add(0,-.016*prev*prev,0);
                Vec3 b=origin.add(velocity.scale(t)).add(0,-.016*t*t,0);
                if(t>.01&&b.y>p.feet.y)ray(s,a,b,.015*(1-age*.059),age<2);
            }
        }
        if(strike(time%38)){
            double size=.035+.043*Math.abs(Math.sin(time*4.7));
            ray(s,tip.add(0,-size,0),tip.add(0,size,0),size,true);
            ray(s,tip.add(-size,0,-size),tip.add(size,0,size),.026,true);
        }
    }
}

package com.kltyton.sortie.client;

import com.kltyton.sortie.hangar.VehicleGeometry;
import com.kltyton.sortie.hangar.HangarDoors;
import com.kltyton.sortie.hangar.Vehicles;
import com.kltyton.sortie.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.*;
import com.mojang.math.Axis;
import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.*;

public record Scene(PoseStack pose,MultiBufferSource source,Vec3 camera,float delta) {
    private static final Minecraft MC=Minecraft.getInstance();
    double clock(){return MC.level.getGameTime()+(double)delta;}
    private record ServicePost(BlockPos bay,int role){}
    private static final Map<ServicePost,Station> POSTS=new LinkedHashMap<>();
    // A different vehicle's dimensions can move a service point. The ground crew
    // turn and walk to it instead of inheriting the preview entity's transform.
    private static final class Station {
        Vec3 pos;
        double time,stride,walking,work=1;
        final CrewGaze neck=new CrewGaze();
        float yaw;
        Station(Vec3 pos,float yaw,double time){
            this.pos=pos;this.time=time;this.yaw=yaw;
        }
    }
    private void attendant(Entity v,int role,Vec3 goal,float heading,float look,float pitch,String motion){
        double time=clock();
        var key=new ServicePost(BlockPos.containing(v.position()),role);
        var person=POSTS.computeIfAbsent(key,k->new Station(goal,heading,time));
        if(POSTS.size()>96){
            var oldest=POSTS.keySet().iterator().next();
            POSTS.remove(oldest);
        }
        double elapsed=Math.min(1.5,Math.max(0,time-person.time));person.time=time;
        Vec3 away=goal.subtract(person.pos);
        // Walk round the nose when a smaller preview moves a workbench
        // behind the portrait camera. Keep the centre aisle open for pilots.
        Vec3 local=person.pos.subtract(v.position()).yRot((float)Math.toRadians(v.getYRot()));
        if(local.z>1.45&&Math.abs(local.x)>3.25&&away.yRot((float)Math.toRadians(v.getYRot())).z< -1.9){
            Vec3 lane=GroundCrew.at(v,local.x,0,Math.max(.85,local.z-2));
            if(PilotShow.support(v,lane)!=null)away=lane.subtract(person.pos);
        }
        double distance=away.length();
        boolean moving=distance>.045;
        float desired=moving?(float)Math.toDegrees(Math.atan2(-away.x,away.z)):heading;
        float turn=net.minecraft.util.Mth.wrapDegrees(desired-person.yaw);
        person.yaw+=net.minecraft.util.Mth.clamp(turn,(float)(-13*elapsed),(float)(13*elapsed));
        boolean aligned=Math.abs(turn)<28;
        double effort=Math.min(1,elapsed/7);
        person.work+=Math.max(-effort,Math.min(effort,(!moving&&aligned?1:0)-person.work));
        boolean stepping=moving&&Math.abs(turn)<44&&person.work<.10;
        person.walking+=Math.max(-effort*1.5,Math.min(effort*1.5,(stepping?1:0)-person.walking));
        if(stepping){
            double amount=Math.min(distance,.096*elapsed*person.walking);
            person.pos=person.pos.add(away.scale(amount/distance));
            person.stride+=amount*Math.PI/.58;
        }
        int light=LevelRenderer.getLightColor(MC.level,BlockPos.containing(person.pos.add(0,.8,0)));
        float gaze=(float)(5+(pitch-5)*person.work);
        float turnHead=(float)(person.work*net.minecraft.util.Mth.wrapDegrees(look-heading));
        CrewRig.paint(this,person.neck,person.pos,person.yaw,turnHead,gaze,motion,time+role*23.74,person.stride,person.walking,person.work,0,light);
    }
    private static ArmorStand helmet;
    public static void clear(){PreviewSurfaces.begin();POSTS.clear();CrewGaze.clear();helmet=null;CrewBody.clear();}
    void part(Block block,double x,double y,double z,double w,double h,double d,int light){
        pose.pushPose();pose.translate(x-w*.5,y-h*.5,z-d*.5);pose.scale((float)w,(float)h,(float)d);
        MC.getBlockRenderer().renderSingleBlock(block.defaultBlockState(),pose,source,light,OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }
    // Only the local preparation shot draws this prop. There is no world entity,
    // hardpoint, inventory entry or network message for it.
    static Vec3 exhibit(Entity v){
        var p=VehicleGeometry.profile(v);
        double x=Vehicles.kind(v).equals("AIRPLANE")?Math.max(2.6,p.halfWidth()*.67):p.halfWidth()+1.64;
        return GroundCrew.at(v,-x,.012,-Math.min(1.4,p.halfLength()*.16));
    }
    private void equipment(Entity v,float ticks){
        Vec3 at=exhibit(v);
        var rel=at.subtract(camera);pose.pushPose();pose.translate(rel.x,rel.y,rel.z);
        pose.mulPose(Axis.YP.rotationDegrees(-v.getYRot()));
        int light=LevelRenderer.getLightColor(MC.level,BlockPos.containing(at));
        double lift=.14+.37*smooth(ticks,8,52);
        part(Blocks.GRAY_CONCRETE,0,.24,0,.69,.11,2.78,light);
        for(double end:new double[]{-.98,.98}){
            for(double side:new double[]{-.32,.32}){
                part(Blocks.BLACK_CONCRETE,side,.16,end,.14,.32,.32,light);
                part(Blocks.GRAY_CONCRETE,side*1.07,.16,end,.15,.16,.16,light);
            }
            part(Blocks.GRAY_CONCRETE,0,.29+lift*.5,end,.24,lift,.2,light);
            part(Blocks.YELLOW_TERRACOTTA,0,.33+lift,end,.56,.12,.21,light);
        }
        // The inspection cradle lifts a fixed, inert model to working height.
        pose.translate(0,.55+lift,0);
        boolean air=Vehicles.kind(v).matches("AIRPLANE|AIRSHIP|HELICOPTER");
        part(air?Blocks.LIGHT_GRAY_CONCRETE:Blocks.GREEN_TERRACOTTA,0,0,0,.28,.28,2.59,light);
        part(Blocks.GRAY_CONCRETE,0,0,1.36,.21,.21,.19,light);
        part(Blocks.BLACK_CONCRETE,0,0,1.48,.145,.145,.08,light);
        for(double band:new double[]{-.58,1.09})part(Blocks.YELLOW_TERRACOTTA,0,0,band,.29,.29,.067,light);
        for(double z:new double[]{-1.05,.68}){
            double wing=z<0?.77:.49;
            part(Blocks.GRAY_CONCRETE,0,0,z,wing,.04,.31,light);
            part(Blocks.GRAY_CONCRETE,0,0,z,.04,wing*.83,.31,light);
        }
        pose.popPose();
    }
    void doors(HangarDoors doors){
        if(!doors.installed())return;
        for(boolean exit:new boolean[]{false,true}){
            var pos=doors.portal(exit);
            Vec3 rel=Vec3.atBottomCenterOf(pos).subtract(camera);
            if(rel.lengthSqr()>128*128)continue;
            double slide=doors.opening(exit,delta);
            int light=LevelRenderer.getLightColor(MC.level,pos.above(5));
            pose.pushPose();
            pose.translate(rel.x,rel.y,rel.z);
            pose.mulPose(Axis.YP.rotationDegrees(-doors.heading().toYRot()));
            double inward=exit?-1:1;
            double back=HangarDoors.railDepth(HangarDoors.TRACKS-1)+HangarDoors.DEPTH*.5;
            // A closed box track above the passage, behind the open lattice lintel.
            part(Blocks.GRAY_CONCRETE,0,9.11,inward*(.5+back)*.5,32.5,.22,back-.5,light);
            for(int side=-1;side<=1;side+=2){
                // The structural columns are open I beams, not solid cubes.
                // Line the reveal on the aperture side and close the rear flange.
                double jamb=HangarDoors.JAMB, stop=HangarDoors.STOP;
                part(Blocks.GRAY_CONCRETE,side*(jamb+.03125),4.5,-inward*.0625,.0625,9,.875,light);
                part(Blocks.GRAY_CONCRETE,side*(jamb+.50),4.5,inward*(.375+stop)*.5,1,9,stop-.375,light);
                double turn=back-HangarDoors.DEPTH;
                part(Blocks.BLACK_CONCRETE,side*(HangarDoors.returnEdge(slide)+HangarDoors.RETURN*.5),
                        4.5,inward*(turn+stop)*.5,HangarDoors.RETURN,9,turn-stop,light);
                for(int i=0;i<HangarDoors.TRACKS;i++){
                    double edge=HangarDoors.innerEdge(i,slide);
                    double z=(exit?-1:1)*HangarDoors.railDepth(i);
                    double span=HangarDoors.width(i);
                    // Structural divisions rather than decals stacked a fraction
                    // of a pixel apart. Both sides see exactly the same window.
                    double stile=.108, panel=span-stile;
                    double x=side*(edge+stile+panel*.5);
                    double depth=HangarDoors.DEPTH;
                    part(Blocks.GRAY_CONCRETE,side*(edge+stile*.5),4.5,z,stile,9,depth,light);
                    if(i+1<HangarDoors.TRACKS){
                        // Rear wiper rides on the next sheet. A simple overlap
                        // still lets the sky through when looking along the rails.
                        double gap=HangarDoors.railDepth(i+1)-HangarDoors.railDepth(i)-depth;
                        part(Blocks.BLACK_CONCRETE,side*(edge+span-HangarDoors.SEAL*.5),4.5,
                                z+inward*(depth+gap)*.5,HangarDoors.SEAL,9,gap,light);
                    }
                    part(Blocks.GRAY_CONCRETE,x,.30,z,panel,.60,depth,light);
                    part(Sortie.LINER.get(),x,.885,z,panel,.57,depth,light);
                    part(Blocks.CYAN_TERRACOTTA,x,1.28,z,panel,.22,depth,light);
                    part(Sortie.LINER.get(),x,3.845,z,panel,4.91,depth,light);
                    part(Blocks.GRAY_CONCRETE,x,6.36,z,panel,.12,depth,light);
                    part(Blocks.LIGHT_BLUE_TERRACOTTA,x,6.85,z,panel,.86,depth,light);
                    part(Blocks.GRAY_CONCRETE,x,7.34,z,panel,.12,depth,light);
                    part(Sortie.LINER.get(),x,8.20,z,panel,1.60,depth,light);
                    if(i==0)for(int face=-1;face<=1;face+=2)
                        part(Blocks.YELLOW_TERRACOTTA,side*(edge+.236),1.66,z+face*.071,.122,3.24,.018,light);
                }
            }
            pose.popPose();
        }
    }

    public void builders(com.kltyton.sortie.hangar.Hangar h){
        if(camera.distanceToSqr(Vec3.atCenterOf(h.getBlockPos()))>192*192)return;
        h.showWork(delta,(phase,id,base,y,heading,width,contact,pier,work,speed)->
                worker(CrewGaze.at(h,100+id),phase,id,base,y,heading,width,contact,pier,work,speed));
    }
    private void worker(CrewGaze neck,int phase,int id,Vec3 base,double y,float heading,int width,float contact,boolean pier,float work,float speed){
        double distance=camera.distanceToSqr(base);
        if(distance>128*128)return;
        boolean paving=phase==0&&!pier;
        boolean raised=y>.78;
        var d=base.subtract(camera);
        int light=LevelRenderer.getLightColor(MC.level,BlockPos.containing(base.add(0,y+.68,0)));
        if(!pier){
            pose.pushPose();pose.translate(d.x,d.y,d.z);
            pose.mulPose(Axis.YP.rotationDegrees(-heading));
            // A powered work platform with a telescopic screed. The same vehicle
            // drives, turns and raises its operator through the whole build.
            part(Blocks.YELLOW_TERRACOTTA,0,.30,0,1.31,.34,1.5,light);
            for(double x:new double[]{-.57,.57})for(double z:new double[]{-.55,.55}){
                part(Blocks.BLACK_CONCRETE,x,.2,z,.22,.4,.4,light);
                part(Blocks.GRAY_CONCRETE,x*1.19,.20,z,.04,.19,.20,light);
            }
            if(paving&&work>.001){
                double span=1.25+(width-1.33)*work;
                part(Blocks.POLISHED_ANDESITE,0,.13,-.75-.37*work,span,.19,.39,light);
                part(Blocks.GRAY_CONCRETE,0,.31,-.75-.27*work,span-.13,.33,.22,light);
                part(Blocks.YELLOW_TERRACOTTA,0,.34,-.86-.30*work,span-.26,.19,.065,light);
            }
            if(raised)for(double x:new double[]{-.32,.32}){
                part(Blocks.GRAY_CONCRETE,x,y*.30,0,.24,y*.60,.28,light);
                part(Blocks.IRON_BLOCK,x,y*.77,0,.15,y*.44,.17,light);
            }
            part(Blocks.YELLOW_TERRACOTTA,0,y-.115,0,1.35,.23,1.46,light);
            part(Blocks.GRAY_CONCRETE,0,y-.015,0,1.13,.056,1.18,light);
            for(double x:new double[]{-.62,.62}){
                part(Blocks.YELLOW_TERRACOTTA,x,y+.9,0,.065,.065,1.36,light);
                for(double z:new double[]{-.64,.64})part(Blocks.YELLOW_TERRACOTTA,x,y+.45,z,.063,.96,.063,light);
            }
            part(Blocks.YELLOW_TERRACOTTA,0,y+.9,-.64,1.22,.065,.065,light);
            part(Blocks.GRAY_CONCRETE,-.44,y+.49,.42,.11,.98,.14,light);
            part(Blocks.BLACK_CONCRETE,-.37,y+1.01,.42,.39,.13,.25,light);
            if(phase==3&&work>.001){
                double top=.94+(2.16+.10*contact)*work;
                for(double x:new double[]{-.55,.55}){
                    part(Blocks.GRAY_CONCRETE,x,y+top*.30,.54,.085,top*.60,.105,light);
                    part(Blocks.IRON_BLOCK,x,y+top*.79,.54,.061,top*.42,.072,light);
                }
                part(Blocks.YELLOW_TERRACOTTA,0,y+top,.54,1.28+1.09*work,.12,.26,light);
            }
            pose.popPose();
        }
        if(distance>112*112)return;
        double timer=clock();
        float sweep=(float)Math.sin(timer*.061+id*2.47);
        Vec3 feet=base.add(0,y+.018,0);
        boolean install=!pier&&phase!=3&&!paving&&phase>=1&&work>.03;
        String motion=pier?"pier":install?"fasten":"controls";
        float pitch=pier?31+contact*5:phase==3&&work>.1?-23-contact*4:install?-4+contact*4:9+sweep*4;
        double stride=(base.x+base.z)*Math.PI/.58;
        CrewRig.paint(this,neck,feet,heading,sweep*(install?3:10),pitch,motion,timer+id*17.63,
                stride,pier?Math.min(1,speed*2):0,pier||install?work:1,contact,light);
    }
    private void bench(Vec3 at,float heading){
        var d=at.subtract(camera);
        int light=LevelRenderer.getLightColor(MC.level,BlockPos.containing(at.add(0,.6,0)));
        pose.pushPose();pose.translate(d.x,d.y,d.z);pose.mulPose(Axis.YP.rotationDegrees(-heading));
        for(double x:new double[]{-.254,.254})for(double z:new double[]{-.36,.36})
            part(Blocks.BLACK_CONCRETE,x,.099,z,.1,.197,.171,light);
        part(Blocks.GRAY_CONCRETE,0,.52,0,.62,.68,.92,light);
        for(int i=0;i<3;i++){
            part(Blocks.LIGHT_GRAY_TERRACOTTA,-.326,.324+i*.19,0,.031,.166,.86,light);
            part(Blocks.POLISHED_ANDESITE,-.35,.38+i*.19,0,.022,.026,.66,light);
        }
        part(Blocks.SMOOTH_STONE,0,.884,0,.717,.07,1.02,light);
        part(Blocks.BLACK_CONCRETE,0,.95,-.154,.43,.06,.45,light);
        part(Blocks.IRON_BLOCK,-.04,1,-.12,.24,.048,.1,light);
        pose.popPose();
    }
    // The pneumatic socket touches the outboard face of the service unit,
    // clear of the intake and the nose tyre, even on short single-engine jets.
    private void serviceUnit(Vec3 at,float heading){
        Vec3 d=at.subtract(camera);
        int light=LevelRenderer.getLightColor(MC.level,BlockPos.containing(at.add(0,.6,0)));
        pose.pushPose();pose.translate(d.x,d.y,d.z);pose.mulPose(Axis.YP.rotationDegrees(-heading));
        for(double end:new double[]{-.32,.32})for(double side:new double[]{-.21,.21})
            part(Blocks.BLACK_CONCRETE,side,.105,end,.12,.21,.21,light);
        part(Blocks.GRAY_CONCRETE,0,.19,0,.63,.105,.96,light);
        part(Blocks.CYAN_TERRACOTTA,0,.48,0,.54,.50,.84,light);
        part(Blocks.GRAY_CONCRETE,0,.757,0,.61,.066,.91,light);
        for(double port:new double[]{-.19,.19}){
            part(Blocks.BLACK_CONCRETE,.28,.68,port,.053,.14,.14,light);
            part(Blocks.IRON_BLOCK,.315,.68,port,.04,.08,.08,light);
        }
        pose.popPose();
    }
    void carry(ItemStack head,Vec3 at,float yaw,Vec3 offset){
        if(head.isEmpty())return;
        if(helmet==null||helmet.level()!=MC.level){
            helmet=new ArmorStand(MC.level,0,0,0);helmet.setInvisible(true);helmet.setNoGravity(true);
            helmet.setHeadPose(new net.minecraft.core.Rotations(7,19,-5));
        }
        Vec3 pos=at.add(offset.yRot((float)Math.toRadians(-yaw)));
        if(!ItemStack.matches(helmet.getItemBySlot(EquipmentSlot.HEAD),head))
            helmet.setItemSlot(EquipmentSlot.HEAD,head.copy());
        helmet.moveTo(pos.x,pos.y,pos.z,yaw,0);
        helmet.yBodyRot=helmet.yBodyRotO=helmet.yHeadRot=helmet.yHeadRotO=yaw;
        Vec3 d=pos.subtract(camera);
        pose.pushPose();pose.translate(d.x,d.y,d.z);pose.scale(.655f,.655f,.655f);
        MC.getEntityRenderDispatcher().render(helmet,0,-1.68,0,yaw,delta,pose,source,LevelRenderer.getLightColor(MC.level,BlockPos.containing(pos)));
        pose.popPose();
    }
    private static final RenderType SHADOW=RenderType.entityShadow(Platform.id("minecraft","textures/misc/shadow.png"));
    // Limitless interpolates suspension travel and part poses in its renderer.
    // A parked preview never gets simulation ticks. Sample the current pose on
    // every pass instead of replaying the first physics step at 20 Hz.
    static float previewTime(Entity e,float delta){
        return Vehicles.isVehicle(e)&&!(Vehicles.superb(e))?1f:delta;
    }
    void assemblyModel(Entity vehicle,float progress,AssemblyCrane crane,AssemblyTransport transport){
        vehicle.tickCount=Vehicles.superb(vehicle)?(int)(MC.level.getGameTime()%100000)+1:1;
        PreviewSurfaces.observe(vehicle);
        AssemblyParts.begin(this,vehicle,progress,transport,crane);
        try{
            render(vehicle,vehicle.position(),vehicle.getYRot());
            AssemblyParts.rig(this,crane);
        }
        finally{AssemblyParts.end();}
        if(progress>=1)Canopy.submit(vehicle,previewTime(vehicle,delta),true);
    }
    private void render(Entity e,Vec3 p,float yaw){
        Vec3 d=p.subtract(camera);
        int light=LevelRenderer.getLightColor(MC.level,BlockPos.containing(p.add(0,.7,0)));
        // LumenFX scopes material routing to EntityRenderDispatcher.render.
        // Preserve the real buffer source for all model and shader passes.
        MultiBufferSource preview=type->type==SHADOW?ShadowSink.INSTANCE:source.getBuffer(type);
        MC.getEntityRenderDispatcher().render(e,d.x,d.y,d.z,yaw,previewTime(e,delta),pose,preview,light);
    }
    void flightLine(ApronFormation group){
        group.interpolate(delta);
        group.flight.forEach(this::onApron);
    }
    private void onApron(Entity v){
        v.tickCount=Vehicles.superb(v)
                ?(int)(MC.level.getGameTime()%100000)+1:1;
        PreviewSurfaces.observe(v);
        render(v,v.position(),v.getYRot());
        Canopy.submit(v,previewTime(v,delta),true);
    }
    public void parked(Entity v,int page,int ticks,boolean hero){
        v.tickCount=Vehicles.superb(v)
                ?(int)(MC.level.getGameTime()%100000)+1:1;
        PreviewSurfaces.observe(v);
        render(v,v.position(),v.getYRot());
        Canopy.submit(v,previewTime(v,delta),true);
        var p=VehicleGeometry.profile(v);
        if(camera.distanceToSqr(v.position())>4096)return;
        var yaw=v.getYRot();
        if(hero&&page==1)equipment(v,ticks+delta);
        if(hero&&page==14)return;
        boolean water=Vehicles.kind(v).equals("BOAT");
        double clockWorld=clock();
        float sweep=(float)Math.sin(clockWorld*.033);
        double w=p.halfWidth(),d=p.halfLength();
        if(!water){
            boolean aircraft=Vehicles.kind(v).equals("AIRPLANE");
            boolean jet=switch(Vehicles.key(v)){
                case "superbwarfare:j_16","superbwarfare:a_10a","ywzj_vehicle:j10c","ywzj_vehicle:rafale"->true;
                default->false;
            };
            double z=jet?Math.max(5.15,d*.665):d*.24;
            double x=jet?-Math.max(3.8,w*.49):-Math.max(3.2,w+1.58);
            // The tools rest on a physical bench at waist height. The mechanic
            // faces the work on it, even when the airframe has high ground clearance.
            bench(GroundCrew.at(v,x+.79,0,z),yaw);
            attendant(v,0,GroundCrew.at(v,x,0,z),yaw-90,yaw-85+sweep*6,27,"ratchet");
            double chiefX=Math.max(3.15,w+1.13);
            float check=(float)(.5-.5*Math.cos(clockWorld*.041));
            attendant(v,1,GroundCrew.at(v,chiefX,0,-d*.078),yaw+81,yaw+75+check*15,5+check*26,"inspect");
            if(w>2.5&&d>3.6){
                double flank=w+1.37;
                // Walk the outside of the wing, report, then check the tail.
                double cycle=clockWorld%373;
                double patrol=smooth(cycle,28,88)*(1-smooth(cycle,210,270));
                var checkPoint=GroundCrew.at(v,-flank,0,-d*(.17+.48*patrol));
                if(PilotShow.support(v,checkPoint)!=null)
                    attendant(v,2,checkPoint,yaw-80,yaw-80+sweep*19,3,"patrol");
                attendant(v,3,GroundCrew.at(v,flank,0,-d*.69),yaw+52,yaw+48-sweep*12,2,page==3?"marshall":"at_ease");
                if(aircraft){
                    double socket=jet?Math.max(3.41,w*.46):w+1.65;
                    serviceUnit(GroundCrew.at(v,socket-1.05,0,z),yaw);
                    attendant(v,4,GroundCrew.at(v,socket,0,z),yaw+90,yaw+90-sweep*5,24,"kneel");
                }
            }
        }
    }
    private static double smooth(double clock,int from,int to){
        double t=Math.max(0,Math.min(1,(clock-from)/(to-from)));return t*t*(3-2*t);
    }
}

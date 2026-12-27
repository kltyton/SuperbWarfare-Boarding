package com.kltyton.sortie.client;

import com.kltyton.sortie.Network;
import com.kltyton.sortie.hangar.Action;
import com.kltyton.sortie.hangar.VehicleGeometry;
import net.minecraft.core.BlockPos;
import com.kltyton.sortie.hangar.Vehicles;
import com.kltyton.sortie.voice.RadioFeed;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;

/** Photos the actual ride at render time. The player's input and entity are never replaced. */
public final class FlightDirector {
    private FlightDirector(){}
    private static final Minecraft MC=Minecraft.getInstance();
    private static final UUID[] members=new UUID[4];
    private static UUID mounted;
    private static Show show;
    private static int last=-1;
    private static DeckMusic anthem, interrupted;
    private static String selection;
    // The shot ends at END. Its music owns one independent stream until EOF.
    private static void startSong(String key){
        if(anthem!=null&&key.equals(selection)&&anthem.active())return;
        if("off".equals(key)){stopSong(true);return;}
        if(anthem!=null)anthem.stop();
        if(VehicleRadio.player!=null&&VehicleRadio.player.active()){
            interrupted=VehicleRadio.player;
            RadioFeed.share(false);
            interrupted.stop();
        }
        selection=key;
        RadioFeed.share(false);
        anthem=new DeckMusic(true);
        anthem.theme(key);
    }
    static String teamPlaying(){return anthem!=null&&anthem.active()?anthem.playing:"";}
    static boolean adjustSong(float volume){
        if(anthem==null)return false;
        anthem.gain(volume);
        return true;
    }
    static DeckMusic station(){return anthem!=null?anthem:VehicleRadio.player;}
    static void stopSong(boolean resume){
        var previous=interrupted;
        interrupted=null;
        if(anthem!=null)anthem.stop();
        anthem=null;selection=null;
        if(resume&&previous!=null&&VehicleRadio.player==previous)previous.resume();
    }
    private static final int REVEAL=38, END=159;
    public record Frame(Vec3 eye,float yaw,float pitch,float roll){}
    static void roster(CompoundTag roster){
        for(int i=0;i<members.length;i++)members[i]=roster.hasUUID("unit"+i)?roster.getUUID("unit"+i):null;
    }
    private static int variant(){
        int next=ThreadLocalRandom.current().nextInt(last<0?6:5);
        if(last>=0&&next>=last)next++;
        return last=next;
    }
    public static boolean running(){return show!=null;}
    private static void stop(){
        if(show==null)return;
        var s=show;show=null;
        MC.options.setCameraType(s.pov);
        MC.options.hideGui=s.hidden;
    }
    public static void toggle(boolean entry){
        if(show!=null){
            boolean same=show.entry==entry;
            stop();
            if(same)return;
        }
        if(MC.player==null||MC.level==null||MC.screen!=null||MC.getCameraEntity()!=MC.player)return;
        var vehicle=MC.player.getVehicle();
        if(!Vehicles.isVehicle(vehicle))return;
        show=new Show(vehicle,entry);
    }
    static void tick(boolean blocked){
        if(anthem!=null){
            if(MC.level==null||MC.player==null||!MC.player.isAlive())stopSong(false);
            else if(!MC.isPaused()&&!anthem.playOnce())stopSong(true);
        }
        if(show!=null){
            if(blocked||MC.level==null||MC.player==null||!MC.player.isAlive()||MC.player.getVehicle()!=show.lead
                    ||MC.screen!=null||!show.lead.isAlive()||MC.getCameraEntity()!=MC.player)stop();
            else if(!MC.isPaused())show.advance();
        }
        var ride=MC.level==null||MC.player==null?null:MC.player.getVehicle();
        UUID id=Vehicles.isVehicle(ride)?ride.getUUID():null;
        if(!Objects.equals(mounted,id)){
            mounted=id;
            if(id!=null&&!id.equals(members[0]))Network.send(new Action(BlockPos.ZERO,0,Action.ROSTER,0,0,0));
        }
        if(MC.level==null)Arrays.fill(members,null);
        while(FlightClient.KEYS[3].consumeClick())if(!blocked)toggle(true);
        while(FlightClient.KEYS[4].consumeClick())if(!blocked)toggle(false);
    }
    static void skip(){stop();}
    public static Vec3 correction(Entity actor,float t){
        if(show==null||show.offsets.isEmpty())return TowMotion.correction(actor,t);
        Entity root=actor.getRootVehicle();
        Relative r=show.offsets.get(root);
        if(r==null)return TowMotion.correction(actor,t);
        if(root.isRemoved())return Vec3.ZERO;
        Vec3 live=position(root,t).subtract(position(show.lead,t));
        Vec3 shift=r.previous.lerp(r.now,t).subtract(live);
        double fade=Show.ease((show.tick+t)/6.);
        if(show.entry)fade*=Show.ease((END-show.tick-t)/7.);
        return shift.lengthSqr()>16?Vec3.ZERO:shift.scale(fade);
    }
    static Vec3 position(Entity e,float t){
        return new Vec3(Mth.lerp(t,e.xOld,e.getX()),Mth.lerp(t,e.yOld,e.getY()),Mth.lerp(t,e.zOld,e.getZ()));
    }
    private static final class Relative {
        Vec3 previous,now;
        Relative(Vec3 initial){previous=now=initial;}
        void update(Vec3 measured){
            Vec3 error=measured.subtract(now);
            if(error.lengthSqr()>100){previous=now=measured;return;}
            previous=now;
            double gain=Mth.clamp(.20+Math.max(0,error.length()-1)*.13,.20,1);
            now=now.lerp(measured,gain);
        }
    }
    public static Frame frame(float partial){
        return show==null?null:show.sample(Mth.clamp(partial,0,1));
    }
    public static double lens(){return show==null?52:show.fov();}
    public static void render(GuiGraphics gui){
        if(show!=null&&show.entry)show.paint(gui);
    }
    private static final class Show {
        final Entity lead;
        final boolean entry,air;
        final CameraType pov=MC.options.getCameraType();
        final boolean hidden=MC.options.hideGui;
        final VehicleGeometry.Profile profile;
        final List<Entity> actors=new ArrayList<>(4);
        final Map<Entity,Relative> offsets=new IdentityHashMap<>();
        void sampleOffsets(){
            if(!air)return;
            for(var unit:actors){
                if(unit==lead)continue;
                if(!unit.isAlive()||lead.onGround()||unit.onGround()||unit.isInWater()){
                    offsets.remove(unit);continue;
                }
                Vec3 relative=unit.position().subtract(lead.position());
                offsets.computeIfAbsent(unit,e->new Relative(relative)).update(relative);
            }
        }
        final int style=variant(),sign=ThreadLocalRandom.current().nextBoolean()?1:-1;
        SquadronCard card;
        FlightOverlay title;
        int tick,shot,span,cut,take;
        float time;
        boolean stamp;
        Vec3 locked,boom,framing;
        float sampled;
        double steadyRoll;
        Frame cached;
        Show(Entity v,boolean entry){
            this.lead=v;this.entry=entry;
            profile=VehicleGeometry.profile(v);
            String kind=Vehicles.kind(v);
            air=kind.equals("AIRPLANE")||kind.equals("HELICOPTER");
            actors.add(v);
            if(v.getUUID().equals(members[0]))for(var candidate:v.level().getEntities(v,v.getBoundingBox().inflate(100),Vehicles::isVehicle))
                for(int i=1;i<4;i++)if(candidate.getUUID().equals(members[i])&&candidate.isVehicle()){
                    actors.add(candidate);break;
                }
            sampleOffsets();
            MC.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            MC.options.hideGui=false;
            if(entry){
                card=new SquadronCard(false);
                title=new FlightOverlay();title.begin();
                card.title(title,120,412,actors.size(),MC.player.getGameProfile().getName());
                title.commit();
                startSong(card.theme);
            }
            choose();
        }
        void choose(){
            shot=entry?8
                    :new int[]{0,2,4,1,3,6,5,7}[(style+take*3)%8];
            span=entry?END:switch(shot){
                case 1,5 -> 65;
                case 4 -> 78;
                case 0,3,7 -> 117;
                default -> 91;
            };
            cut=tick;locked=null;boom=null;cached=null;take++;
        }
        void advance(){
            tick++;
            sampleOffsets();
            if(entry&&tick>=END){stop();return;}
            if(tick-cut>=span)choose();
            if(entry){
                if(tick==REVEAL-10)GroundCrew.fx("squadron_sweep",.7f);
                if(tick==REVEAL&&!stamp){stamp=true;GroundCrew.fx("squadron_stamp",.84f);}
            }
        }
        void paint(GuiGraphics gui){
            double frame=(time-REVEAL)*3;
            if(frame<0||time>=END-2)return;
            int stage=frame<(style%2==0?2:4)?1:frame<6?2:3;
            int w=gui.guiWidth(),h=gui.guiHeight();
            float alpha=Mth.clamp((END-2-time)/7,0,1);
            title.title(gui,w,h,alpha,stage);
            if(alpha>.4)card.item(gui,w,h,120,412);
        }
        double fov(){return switch(shot){
            case 1,5 -> 43;
            case 3 -> 37;
            case 4 -> 31;
            case 8 -> 35;
            case 7 -> actors.size()==1?32:39;
            default -> 48;
        };}
        private static Vec3 at(Entity e,float t){
            // Use the same two endpoints as LevelRenderer#renderEntity. Modded
            // riders can reset the entity's movement history during tick().
            return position(e,t).add(correction(e,t)).add(0,Math.max(.43,VehicleGeometry.profile(e).height()*.47),0);
        }
        private static double ease(double value){
            double t=Mth.clamp(value,0,1);
            return t*t*(3-2*t);
        }
        Frame sample(float dt){
            // FOV, camera and shader passes can request the same instant repeatedly.
            // Never advance a spring on pass count or move a frame backwards.
            if(cached!=null&&tick+dt<=sampled)return cached;
            time=tick+dt;
            double u=Mth.clamp((time-cut)/span,0,1);
            double glide=.70*u+.30*u*u*(3-2*u);
            double turn=glide-.5;
            double length=Math.max(1.2,profile.halfLength()),width=Math.max(.78,profile.halfWidth());
            double height=profile.height();
            double scale=Math.max(2,Math.max(length,width));
            float yaw=Mth.rotLerp(dt,lead.yRotO,lead.getYRot());
            boolean aloft=air&&!lead.onGround()&&!lead.isInWater()&&lead.level().noCollision(lead,
                    lead.getBoundingBox().move(0,-1.75,0).deflate(.03));
            float pitch=aloft?Vehicles.pitch(lead,dt):0;
            double bank=aloft?Mth.clamp(Vehicles.roll(lead,dt),-74,74):0;
            Vec3 forward=Vec3.directionFromRotation(pitch,yaw);
            Vec3 right=Vec3.directionFromRotation(0,yaw-90);
            Vec3 up=forward.cross(right).normalize();
            double rad=bank*Mth.DEG_TO_RAD;
            Vec3 wing=right.scale(Math.cos(rad)).add(up.scale(Math.sin(rad)));
            Vec3 center=at(lead,dt),aim=center;
            int side=(take%2==0?-1:1)*sign;
            double x=0,y=0,z=0,roll=0;
            Vec3 entryEye=null;
            switch(shot){
                case 0 -> { // offset tail chase with a deliberate overshoot
                    z=-scale*(2.55+turn*.63);x=side*scale*(.57+turn*.94);
                    y=scale*(.44-.19*turn);roll=-bank*.42;
                    aim=aim.add(forward.scale(.21*length));
                }
                case 1 -> { // canopy or cab, slide back to reveal the wings
                    x=side*(width+.51*scale);y=height*.32+scale*.12;z=length*(1.48-glide*.92);
                    aim=aim.add(forward.scale(length*(.63-.39*glide))).add(0,height*.19,0);
                    roll=-bank*.72;
                }
                case 2 -> { // low three-quarter pass
                    x=side*scale*(2.3-.45*glide);y=aloft?-scale*.68:Math.max(-center.y+lead.getY()+.68,-height*.22);
                    z=scale*(1.68-glide*2.45);roll=-bank*.21;
                }
                case 3 -> { // high oblique
                    x=side*scale*(1.45-1.55*glide);y=scale*(3.6-.7*glide);
                    z=length*(-1.96-.7*glide);roll=side*(8-17*glide);
                }
                case 4 -> { // let the vehicle fly or drive past a fixed camera
                    if(locked==null)locked=center.add(wing.scale(side*scale*2.66)).add(0,Math.max(1.4,height*.8),0)
                            .add(forward.scale(Math.min(52,scale*1.47+lead.getDeltaMovement().length()*31)));
                    if(locked.distanceToSqr(center)<scale*scale*2||locked.distanceToSqr(center)>90*90)
                        locked=center.add(wing.scale(-side*scale*3.5)).add(0,height,0).subtract(forward.scale(scale));
                    aim=aim.add(forward.scale(scale*(.21-turn*.18)));
                }
                case 5 -> { // along the tip, looking back at the cabin
                    x=side*(width+.38*scale);z=-length*(.93-.71*glide);
                    y=height*(.57-.28*glide);roll=-bank*.8;
                    aim=aim.add(forward.scale(length*.26)).add(0,height*.08,0);
                }
                case 6 -> {
                    x=side*scale*(.29+turn*1.11);z=scale*(3.45-glide*1.2);
                    y=aloft?scale*(.24-glide*.46):height*(.25-glide*.36);roll=-bank*.29;
                }
                case 8 -> {
                    // The crest lands on a close three-quarter portrait. The camera keeps
                    // moving past the nose as the rest of the formation enters the frame.
                    double reveal=ease((time-REVEAL+6)/87.);
                    double leadIn=ease(time/(REVEAL+7.));
                    double pull=.77*reveal+.23*glide;
                    double angle=switch(style){
                        case 0 -> 52-34*glide;
                        case 1 -> 12+32*glide;
                        case 2 -> 68-29*glide;
                        case 3 -> 32+28*glide;
                        case 4 -> 21+15*glide;
                        default -> 54-39*glide;
                    };
                    double elevation=switch(style){
                        case 0 -> .32-.18*glide;
                        case 1 -> -.12+.27*glide;
                        case 2 -> .12+.25*glide;
                        case 3 -> .55-.33*glide;
                        case 4 -> -.21+.15*glide;
                        default -> .23-.33*glide;
                    };
                    if(!aloft)elevation=.065+.15*pull;
                    double arc=Math.toRadians(angle);
                    Vec3 heading=Vec3.directionFromRotation(Mth.clamp(pitch*.52f,-15,15),yaw);
                    Vec3 sight=right.scale(sign*Math.sin(arc)).add(heading.scale(Math.cos(arc))).add(0,elevation,0).normalize();
                    Vec3 lateral=new Vec3(sight.z,0,-sight.x).normalize();
                    Vec3 vertical=sight.cross(lateral).normalize();
                    double left=0,rightEdge=0,bottom=0,top=0;
                    for(var actor:actors)if(actor!=lead&&actor.isAlive()){
                        Vec3 rel=at(actor,dt).subtract(center);
                        double attenuation=1-ease((rel.length()-76)/34.);
                        double xPos=rel.dot(lateral)*attenuation,yPos=rel.dot(vertical)*attenuation;
                        left=Math.min(left,xPos);rightEdge=Math.max(rightEdge,xPos);
                        bottom=Math.min(bottom,yPos);top=Math.max(top,yPos);
                    }
                    double portrait=scale*(2.07+.67*leadIn+.21*glide);
                    Vec3 middle=lateral.scale((left+rightEdge)*.5).add(vertical.scale((bottom+top)*.5));
                    // Fit the perspective frustum, including each wingman's depth.
                    // A projected 2-D span alone can place the eye inside a nearer jet.
                    double aspect=(double)MC.getWindow().getWidth()/Math.max(1,MC.getWindow().getHeight());
                    double inset=Math.tan(Math.toRadians(fov()*.5));
                    double wide=scale*3.85,guard=portrait;
                    for(var actor:actors)if(actor.isAlive()){
                        var p=VehicleGeometry.profile(actor);
                        Vec3 rel=at(actor,dt).subtract(center);
                        double weight=1-ease((rel.length()-76)/34.);
                        Vec3 off=rel.subtract(middle);
                        double radius=Math.max(p.halfLength(),p.halfWidth());
                        double h=(Math.abs(off.dot(lateral))+radius*1.08)/(inset*aspect*.90);
                        double v=(Math.abs(off.dot(vertical))+p.height()*.67)/(inset*.70);
                        wide=Math.max(wide,(off.dot(sight)+Math.max(h,v))*weight);
                        Vec3 axis=rel.subtract(middle.scale(pull));
                        double depth=axis.dot(sight);
                        double cross=Math.sqrt(Math.max(0,axis.lengthSqr()-depth*depth));
                        double proximity=1-ease((cross-radius*.85)/Math.max(1,radius*.85));
                        guard=Math.max(guard,(depth+radius*1.48)*proximity*weight);
                    }
                    double d=Math.max(guard,portrait+pull*(Math.min(113,wide)-portrait));
                    Vec3 focus=center.add(middle.scale(pull));
                    aim=focus.add(vertical.scale(-d*(.018+.047*leadIn)));
                    Vec3 cam=focus.add(sight.scale(d));
                    if(!aloft)cam=new Vec3(cam.x,Math.max(cam.y,lead.getY()+.85),cam.z);
                    entryEye=cam;
                    roll=aloft?sign*(4.8-7*glide)-bank*.09:0;
                }
                case 7 -> {
                    Vec3 lo=center,hi=center;
                    for(var actor:actors)if(actor.isAlive()&&lead.distanceToSqr(actor)<86*86){
                        Vec3 point=at(actor,dt);
                        lo=new Vec3(Math.min(lo.x,point.x),Math.min(lo.y,point.y),Math.min(lo.z,point.z));
                        hi=new Vec3(Math.max(hi.x,point.x),Math.max(hi.y,point.y),Math.max(hi.z,point.z));
                    }
                    aim=lo.lerp(hi,.5);
                    double radius=lo.distanceTo(hi)*.5;
                    double d=Math.min(91,(Math.max(scale,2.35)*2.52+radius*1.97)*(1.06+turn*.24));
                    double arc=Math.toRadians(new double[]{28,65,144,112,47,16}[style]+turn*(aloft?36:26));
                    x=sign*d*Math.sin(arc);z=d*(aloft?Math.cos(arc):Math.max(.56,Math.abs(Math.cos(arc))));
                    double elevation=aloft?switch(style){
                        case 0 -> -.125;
                        case 1 -> -.061;
                        case 2 -> -.23;
                        case 3 -> .025;
                        case 4 -> .19;
                        default -> -.035;
                    }:style==4?.34:.135;
                    y=d*(elevation+turn*(aloft?.16:.07));
                    if(!aloft)y=Math.max(y,Math.min(4,radius*.19));
                    roll=-bank*.11+sign*(aloft?3:0);
                    aim=aim.add(0,-Math.min(.12*d,aloft?.075*d:height*.18),0);
                }
            }
            Vec3 eye=entryEye!=null?entryEye:shot==4?locked:aim.add(wing.scale(x)).add(0,y,0).add(forward.scale(z));
            // Smooth camera motion relative to the rendered fuselage. Filtering absolute
            // positions instead would make the jet slip in frame whenever it accelerates.
            double gain=boom==null?1:-Math.expm1(-.32*(time-sampled));
            Vec3 offset=eye.subtract(center),target=aim.subtract(center);
            boom=boom==null||shot==4?offset:boom.lerp(offset,gain);
            framing=framing==null?target:framing.lerp(target,gain);
            steadyRoll+=gain*(roll-steadyRoll);
            sampled=time;
            if(shot!=4)eye=center.add(boom);
            aim=center.add(framing);
            if(!aloft)eye=new Vec3(eye.x,Math.max(center.y-Math.max(.43,height*.47)+.57,eye.y),eye.z);
            eye=clear(center,eye);
            if(eye.distanceToSqr(center)<scale*scale*1.22){
                Vec3 high=clear(center,center.add(0,height+scale*1.4,0).subtract(forward.scale(scale*1.7)));
                if(high.distanceToSqr(center)>eye.distanceToSqr(center))eye=high;
                aim=center;
            }
            Vec3 look=aim.subtract(eye);
            return cached=new Frame(eye,(float)Math.toDegrees(Math.atan2(-look.x,look.z)),
                    -(float)Math.toDegrees(Math.atan2(look.y,look.horizontalDistance())),(float)steadyRoll);
        }
        private Vec3 clear(Vec3 focus,Vec3 eye){
            var hit=lead.level().clip(new ClipContext(focus,eye,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,lead));
            if(hit.getType()==HitResult.Type.MISS)return eye;
            Vec3 dir=eye.subtract(focus).normalize();
            return hit.getLocation().subtract(dir.scale(.4));
        }
    }
}

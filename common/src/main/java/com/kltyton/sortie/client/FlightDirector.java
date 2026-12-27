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
import net.minecraft.world.phys.*;

/** Both views film live entities. Only an entrance requests a bounded driver assist. */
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
    private static final int ESTABLISH=38, PASS=91, REVEAL=108, END=Action.ENTRY_TICKS;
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
        if(s.entry&&MC.getConnection()!=null&&MC.level==s.lead.level())s.control(0);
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
    static void entrySample(CompoundTag n){
        if(show==null||!show.entry||show.token!=n.getLong("entryPose"))return;
        for(int i=0;i<4;i++){
            if(!n.contains("id"+i))continue;
            var actor=MC.level.getEntity(n.getInt("id"+i));
            if(actor==null||!show.actors.contains(actor))continue;
            show.tracks.computeIfAbsent(actor,key->new EntryTrack()).accept(n.getInt("age"),
                    new Vec3(n.getDouble("x"+i),n.getDouble("y"+i),n.getDouble("z"+i)),show.tick);
        }
    }
    public static Vec3 correction(Entity actor,float t){
        if(show!=null&&show.entry){
            var vehicle=actor.getRootVehicle();
            var sample=show.tracks.get(vehicle);
            if(sample!=null&&sample.ready(show.tick))
                return sample.offset(position(vehicle,t),show.tick,t,END,show.air);
        }
        if(show==null||show.offsets.isEmpty())return TowMotion.correction(actor,t);
        Entity root=actor.getRootVehicle();
        Relative r=show.offsets.get(root);
        if(r==null)return TowMotion.correction(actor,t);
        if(root.isRemoved())return Vec3.ZERO;
        Vec3 live=position(root,t).subtract(position(show.lead,t));
        Vec3 shift=r.previous.lerp(r.now,t).subtract(live);
        double fade=Show.ease((show.tick+t)/6.);
        if(show.entry)fade*=Show.ease((END-show.tick-t)/7.);
        // Saturate the residual smoothly. A hard four-block cut used to
        // oscillate between the corrected and uncorrected pose in a turn.
        double residual=shift.length();
        if(!show.air){
            if(residual>.42)fade*=.42/residual;
            return shift.multiply(1,0,1).scale(fade);
        }
        if(residual>2)fade*=(2+2*Math.tanh((residual-2)*.5))/residual;
        return shift.scale(fade);
    }
    static Vec3 position(Entity e,float t){
        return new Vec3(Mth.lerp(t,e.xOld,e.getX()),Mth.lerp(t,e.yOld,e.getY()),Mth.lerp(t,e.zOld,e.getZ()));
    }
    private static final class Relative {
        Vec3 previous,now,rate=Vec3.ZERO;
        Relative(Vec3 initial){previous=now=initial;}
        void update(Vec3 measured){
            Vec3 error=measured.subtract(now);
            if(error.lengthSqr()>100){previous=now=measured;rate=Vec3.ZERO;return;}
            previous=now;
            // Predict relative motion, then damp packet corrections. Sampling
            // happens once per client tick, including on multi-pass shaders.
            Vec3 innovation=error.subtract(rate);
            double gain=Mth.clamp(.21+Math.max(0,innovation.length()-.6)*.125,.21,.85);
            now=now.add(rate).add(innovation.scale(gain));
            rate=rate.scale(.86).add(innovation.scale(gain*.24));
        }
    }
    public static Frame frame(float partial){
        return show==null?null:show.sample(Mth.clamp(partial,0,1));
    }
    public static double lens(){return show==null?52:show.fov();}
    public static void render(GuiGraphics gui){
        if(show!=null&&show.entry)show.paint(gui);
    }
    static final class Show {
        final Entity lead;
        final boolean entry,air;
        final CameraType pov=MC.options.getCameraType();
        final boolean hidden=MC.options.hideGui;
        final VehicleGeometry.Profile profile;
        final List<Entity> actors=new ArrayList<>(4);
        final Map<Entity,Relative> offsets=new IdentityHashMap<>();
        final long token=ThreadLocalRandom.current().nextLong();
        final EntryCamera entrance;
        final Map<Entity,EntryTrack> tracks=new IdentityHashMap<>();
        void control(int phase){Network.send(Action.entry(lead.getId(),token,phase));}
        private void refresh(){
            actors.clear();actors.add(lead);
            if(lead.getUUID().equals(members[0])){
                var near=lead.level().getEntities(lead,lead.getBoundingBox().inflate(128),
                        e->e.isAlive()&&e.isVehicle()&&Vehicles.isVehicle(e));
                for(int i=1;i<4;i++)for(var e:near)if(e.getUUID().equals(members[i])){
                    actors.add(e);break;
                }
            }
            offsets.keySet().retainAll(actors);
            tracks.keySet().retainAll(actors);
        }
        void sampleOffsets(){
            for(var unit:actors){
                if(unit==lead)continue;
                if(!unit.isAlive()||air&&(lead.onGround()||unit.onGround()||unit.isInWater())){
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
        boolean stamp,raised;
        Vec3 locked,boom,framing;
        float sampled;
        double steadyRoll;
        Frame cached;
        Show(Entity v,boolean entry){
            this.lead=v;this.entry=entry;
            profile=VehicleGeometry.profile(v);
            String kind=Vehicles.kind(v);
            air=kind.equals("AIRPLANE")||kind.equals("HELICOPTER");
            refresh();
            entrance=entry?new EntryCamera(v,style,sign,air):null;
            sampleOffsets();
            MC.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            MC.options.hideGui=false;
            if(entry){
                card=new SquadronCard(false);
                title=new FlightOverlay(false,"dynamic/entry");
                control(1);
                startSong(card.theme);
            }
            choose();
        }
        private static final int[] FLIGHT={7,1,4,9,0,5,3,6,2,10};
        private static final int[] ROAD={6,9,2,7,10,3,4,0,5,1};
        void choose(){
            if(entry){
                // Keep the same screen direction across the two cuts.
                shot=tick<ESTABLISH?7:tick<PASS?10:8;
                span=shot==7?ESTABLISH:shot==10?PASS-ESTABLISH:END-PASS;
            }else{
                int[] sequence=air?FLIGHT:ROAD;
                shot=sequence[(style+take)%sequence.length];
                double travel=lead.getDeltaMovement().length();
                if(shot==4&&travel<.085)shot=8;
                span=switch(shot){
                    case 1,5 -> 67;
                    case 4 -> Mth.clamp((int)(116/Math.max(1.5,travel)),23,78);
                    case 0,3,7 -> 108;
                    case 9,10 -> 74;
                    default -> 89;
                };
            }
            cut=tick;raised=false;locked=boom=framing=null;cached=null;take++;
        }
        void advance(){
            tick++;
            if(entry&&tick>=END){stop();return;}
            if(entry&&tick%Action.ENTRY_PULSE==0)control(2);
            if(tick%8==1)refresh();
            sampleOffsets();
            if(entry&&tick==PASS){
                title.begin();
                card.title(title,120,FlightOverlay.TITLE_TOP,actors.size(),MC.player.getGameProfile().getName());
                title.commit();
            }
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
            if(alpha>.4)card.item(gui,w,h,120,FlightOverlay.TITLE_TOP);
        }
        double fov(){if(entry)return entrance.lens(shot);
            return switch(shot){
            case 1,5 -> 43;
            case 3 -> 37;
            case 4 -> 31;
            case 8 -> 35;
            case 9 -> air?62:46;
            case 10 -> 36;
            case 7 -> actors.size()==1?32:39;
            default -> 48;
        };}
        static Vec3 at(Entity e,float t){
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
            if(entry){
                cached=entrance.frame(actors,shot,glide,dt,time-sampled);
                sampled=time;
                return cached;
            }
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
            int side=(!entry&&take%2==0?-1:1)*sign;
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
                    if(locked==null){
                        Vec3 velocity=lead.getDeltaMovement();
                        double pass=Math.min(51,velocity.length()*span*.49);
                        Vec3 track=velocity.lengthSqr()>.01?velocity.normalize():forward;
                        Vec3 across=new Vec3(track.z,0,-track.x);
                        if(across.lengthSqr()<.02)across=right;
                        locked=center.add(across.normalize().scale(side*scale*2.38))
                                .add(0,aloft?-scale*.39:height*.19,0).add(track.scale(pass));
                    }
                    // If the driver turns toward the tripod, dolly sideways
                    // on the same side instead of jumping across the track.
                    double separation=locked.distanceTo(center);
                    double give=ease((scale*2.12-separation)/(scale*1.1));
                    Vec3 retreat=locked.subtract(center).add(right.scale(side*.001)).normalize();
                    entryEye=locked.add(retreat.scale(give*scale*1.45));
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
                case 9 -> {
                    // Skim beneath the wing with a band of fuselage at the
                    // top of the image. A grounded craft gets a tyre-level pass.
                    if(aloft){
                        Vec3 down=up.scale(-Math.cos(rad)).add(right.scale(Math.sin(rad)));
                        double depth=Math.max(height*.63+.86,scale*.38);
                        entryEye=center.add(down.scale(depth)).add(wing.scale(side*scale*(.20-.23*glide)))
                                .add(forward.scale(length*(-1.28+1.35*glide)));
                        aim=entryEye.add(forward.scale(scale*2.6)).subtract(down.scale(.36*scale));
                        roll=-bank*.81+side*(4-8*glide);
                    }else{
                        x=side*(width+.74*scale);
                        y=-height*.42;
                        z=length*(-1.46+2.49*glide);
                        aim=aim.add(forward.scale(length*(glide-.5)*.82)).add(0,-height*.12,0);
                    }
                }
                case 10 -> {
                    // Pass the rear quarter, cross the pilot's eye line,
                    // then clear the nose for the wide formation portrait.
                    double profileSlide=style%3==1?1-glide:glide;
                    double stage=profileSlide;
                    x=side*(width+scale*(1.11-.36*stage));
                    y=height*(.43-.28*stage)+scale*(aloft?.14:.04);
                    z=length*(-1.24+2.87*stage);
                    aim=aim.add(forward.scale(length*(.52*stage-.055))).add(0,height*.085,0);
                    roll=-bank*.42+side*(aloft?6-9*stage:0);
                }
                case 8 -> {
                    double reveal=ease(u/.49);
                    double leadIn=ease(u/.29);
                    double pull=.78+.15*reveal+.07*glide;
                    double angle=switch(style){
                        case 0 -> 38-32*glide;
                        case 1 -> 25-36*glide;
                        case 2 -> 44-26*glide;
                        case 3 -> 18+12*glide;
                        case 4 -> 31-40*glide;
                        default -> 35-31*glide;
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
                    double coverage=pull;
                    double d=Math.max(guard,portrait+coverage*(Math.min(140,wide)-portrait));
                    Vec3 focus=center.add(middle.scale(pull));
                    aim=focus.add(vertical.scale(-d*.045));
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
            eye=center.add(boom);
            aim=center.add(framing);
            if(!aloft)eye=new Vec3(eye.x,Math.max(center.y-Math.max(.43,height*.47)+.57,eye.y),eye.z);
            // A single collider ray misses leaves and lets the near plane travel
            // inside the median. Keep the raised rail for the rest of this shot.
            double clearance=shot==9&&aloft?Math.max(.9,height*.48):scale*1.105;
            Vec3 desired=eye.subtract(center);
            double fraction=EntryCamera.clearance(lead,center,desired);
            eye=center.add(desired.scale(fraction));
            if(raised||fraction<.62||eye.distanceToSqr(center)<clearance*clearance){
                Vec3 high=new Vec3(0,height+scale*1.4,0).subtract(forward.scale(scale*1.7));
                high=high.scale(EntryCamera.clearance(lead,center,high));
                if(high.lengthSqr()>clearance*clearance||high.lengthSqr()>eye.distanceToSqr(center)){
                    eye=center.add(high);
                    raised=true;
                }
                aim=center;
            }
            Vec3 look=aim.subtract(eye);
            return cached=new Frame(eye,(float)Math.toDegrees(Math.atan2(-look.x,look.z)),
                    -(float)Math.toDegrees(Math.atan2(look.y,look.horizontalDistance())),(float)steadyRoll);
        }
    }
}

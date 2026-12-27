package com.kltyton.sortie.client;

import com.kltyton.sortie.Network;
import com.kltyton.sortie.hangar.Action;
import com.kltyton.sortie.hangar.VehicleGeometry;
import com.kltyton.sortie.hangar.Vehicles;
import com.kltyton.sortie.voice.RadioFeed;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.*;

/**
 * Both views film live entities. Only an entrance requests a bounded driver assist.
 * Cinematic mode recreates Ace Combat 8 replay cameras: dynamic telephoto pass zoom,
 * spring-lagged chase-plane tracking, and rigid airframe-mounted GoPro angles.
 */
public final class FlightDirector {
    private FlightDirector(){}
    private static final Minecraft MC=Minecraft.getInstance();
    private static final UUID[] members=new UUID[4];
    private static UUID mounted;
    private static Show show;
    private static int lastEntry=-1, lastCine=-1;
    private static DeckMusic anthem, interrupted;
    private static String selection;

    // The intro ends at END, while its anthem owns one independent stream until EOF.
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

    private static final int SWEEP=EntryCamera.SWEEP_TICK, REVEAL=EntryCamera.REVEAL_TICK, END=Action.ENTRY_TICKS;
    public record Frame(Vec3 eye,float yaw,float pitch,float roll){}
    static void roster(CompoundTag roster){
        for(int i=0;i<members.length;i++)members[i]=roster.hasUUID("unit"+i)?roster.getUUID("unit"+i):null;
    }
    private static int nextStyle(boolean entry){
        int pool=entry?4:6;
        int prev=entry?lastEntry:lastCine;
        int next=ThreadLocalRandom.current().nextInt(prev<0?pool:pool-1);
        if(prev>=0&&next>=prev)next++;
        if(entry)lastEntry=next; else lastCine=next;
        return next;
    }
    public static boolean running(){return show!=null;}
    /** Returns ambient/vehicle-engine duck factor while an intro anthem or cinematic show plays. */
    public static float ambientDuck(){
        if(show!=null&&show.entry)return .24f;
        if(show!=null&&anthem!=null&&anthem.active())return .44f;
        return 1f;
    }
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
                var near=lead.level().getEntities(lead,lead.getBoundingBox().inflate(144),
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
        final int style,sign=ThreadLocalRandom.current().nextBoolean()?1:-1;
        SquadronCard card;
        FlightOverlay title;
        int tick,shot,span,cut,take;
        float time;
        boolean stamp,titleBuilt,mountedFallback;
        Vec3 locked,boom,framing,worldAim;
        double liveFov=42;
        float sampled;
        double steadyRoll;
        Frame cached;

        Show(Entity v,boolean entry){
            this.lead=v;this.entry=entry;
            this.style=nextStyle(entry);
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

        // Authentic AC8 replay rotation: alternating telephoto passes, engine chase,
        // rigid airframe GoPros (canopy / spine / belly / wingtip-formation) and wide skyline shots.
        private static final int[] FLIGHT={4, 0, 1, 11, 5, 4, 2, 9, 7, 6, 3};
        private static final int[] ROAD={4, 9, 6, 11, 2, 4, 1, 7, 0, 3};

        void choose(){
            if(entry){
                shot=8;span=END;cut=0;cached=null;take++;
                return;
            }
            int[] sequence=air?FLIGHT:ROAD;
            shot=sequence[(style+take)%sequence.length];
            double travel=lead.getDeltaMovement().length();
            if(shot==4&&travel<.075)shot=2;
            if(shot==11&&actors.size()<=1&&!air)shot=0;
            span=switch(shot){
                case 4 -> {
                    int base=Mth.clamp((int)(110/Math.max(1.1,travel)),54,88);
                    yield actors.size()>1?Math.min(104,base+20):base;
                }
                case 1,5,9 -> 64;
                case 11 -> 76;
                case 0,2,6 -> 84;
                case 3,7 -> 96;
                default -> 78;
            };
            cut=tick;mountedFallback=false;locked=boom=framing=worldAim=null;cached=null;take++;
        }

        void advance(){
            tick++;
            if(entry&&tick>=END){stop();return;}
            if(entry&&tick%Action.ENTRY_PULSE==0)control(2);
            if(tick%8==1)refresh();
            sampleOffsets();
            if(entry&&!titleBuilt&&tick>=SWEEP-12){
                titleBuilt=true;
                title.begin();
                card.entryTitle(title,FlightOverlay.TITLE_X,FlightOverlay.TITLE_TOP,actors.size(),MC.player.getGameProfile().getName());
                title.commit();
            }
            if(!entry&&tick-cut>=span)choose();
            if(entry){
                if(tick==SWEEP)GroundCrew.fx("squadron_sweep",.82f);
                if(tick==REVEAL&&!stamp){stamp=true;GroundCrew.fx("squadron_stamp",.96f);}
            }
        }

        void paint(GuiGraphics gui){
            double revealFrames=(time-REVEAL)*3.;
            if(revealFrames<0||time>=END-1)return;
            int w=gui.guiWidth(),h=gui.guiHeight();
            float fade=Mth.clamp((END-1-time)/9f,0f,1f);
            title.title(gui,w,h,fade,revealFrames);
            if(fade>.35f&&revealFrames>=1.5)card.item(gui,w,h,FlightOverlay.TITLE_X,FlightOverlay.TITLE_TOP);
        }

        double fov(){
            if(entry)return entrance.lens();
            return liveFov;
        }

        static Vec3 at(Entity e,float t){
            return position(e,t).add(correction(e,t)).add(0,Math.max(.43,VehicleGeometry.profile(e).height()*.47),0);
        }
        private static double ease(double value){
            double t=Mth.clamp(value,0,1);
            return t*t*(3-2*t);
        }

        private Vec3 findPassTripod(Vec3 center,Vec3 forward,Vec3 right,double scale,double height,boolean aloft,int side){
            Vec3 velocity=lead.getDeltaMovement();
            double speed=velocity.length();
            double leadTime=Math.min(58,Math.max(scale*3.2,speed*span*.46));
            Vec3 track=speed>.02?velocity.normalize():forward;
            Vec3 across=new Vec3(track.z,0,-track.x);
            if(across.lengthSqr()<.02)across=right;
            else across=across.normalize();
            double[] latMul={side*2.15,-side*2.15,side*1.55,-side*1.55,side*2.85};
            double[] elevAdd=aloft?new double[]{-scale*.48,-scale*.48,scale*.35,scale*.35,scale*1.05}
                    :new double[]{height*.16,height*.16,height*.72,height*.72,height*1.45};
            for(int i=0;i<latMul.length;i++){
                Vec3 cand=center.add(track.scale(leadTime))
                        .add(across.scale(scale*latMul[i]))
                        .add(0,elevAdd[i],0);
                if(!aloft)cand=new Vec3(cand.x,Math.max(lead.getY()+.75,cand.y),cand.z);
                if(EntryCamera.clearance(lead,center.add(track.scale(leadTime)),cand.subtract(center.add(track.scale(leadTime))))>=.92
                        &&EntryCamera.clearance(lead,center,cand.subtract(center))>=.85){
                    return cand;
                }
            }
            return null;
        }

        Frame sample(float dt){
            if(cached!=null&&tick+dt<=sampled)return cached;
            time=tick+dt;
            double elapsed=Math.max(0,time-sampled);
            if(entry){
                cached=entrance.frame(actors,time,dt,elapsed);
                sampled=time;
                return cached;
            }
            double u=Mth.clamp((time-cut)/(double)span,0,1);
            double glide=.68*u+.32*u*u*(3-2*u);
            double turn=glide-.5;
            double length=Math.max(1.2,profile.halfLength()),width=Math.max(.78,profile.halfWidth());
            double height=profile.height();
            double scale=Math.max(2,Math.max(length,width));
            float yaw=Mth.rotLerp(dt,lead.yRotO,lead.getYRot());
            boolean aloft=air&&!lead.onGround()&&!lead.isInWater()&&lead.level().noCollision(lead,
                    lead.getBoundingBox().move(0,-1.75,0).deflate(.03));
            float pitch=aloft?Vehicles.pitch(lead,dt):0;
            double bank=aloft?Mth.clamp(Vehicles.roll(lead,dt),-78,78):0;
            Vec3 forward=Vec3.directionFromRotation(pitch,yaw);
            Vec3 flatRight=Vec3.directionFromRotation(0,yaw-90);
            Vec3 up=forward.cross(flatRight).normalize();
            double rad=bank*Mth.DEG_TO_RAD;
            Vec3 wing=flatRight.scale(Math.cos(rad)).add(up.scale(Math.sin(rad)));
            Vec3 localUp=up.scale(Math.cos(rad)).subtract(flatRight.scale(Math.sin(rad)));
            Vec3 center=at(lead,dt),aim=center;
            int side=(take%2==0?-1:1)*sign;

            // Active camera mode (can cleanly fall back to a rigid wing/canopy GoPro if boxed in by buildings)
            int activeShot=mountedFallback?(aloft?5:1):shot;
            boolean rigidMount=activeShot==1||activeShot==5||activeShot==11||(activeShot==9&&aloft);
            double targetFov=42,roll=0;
            Vec3 desiredEye=null;
            double speed=lead.getDeltaMovement().length();

            switch(activeShot){
                case 0 -> { // AC8 iconic low engine / afterburner hero chase with elastic banking
                    double pull=scale*(2.35+Math.min(.65,speed*.22)+turn*.35);
                    desiredEye=center.subtract(forward.scale(pull))
                            .add(flatRight.scale(side*scale*(.42+turn*.68)))
                            .add(0,aloft?-scale*(.14+.10*turn):height*(.34-.08*turn),0);
                    aim=center.add(forward.scale(length*(.35+.15*speed)));
                    roll=-bank*.22;
                    targetFov=aloft?37:40;
                }
                case 1 -> { // Rigid airframe nose-cheek GoPro looking back into the gleaming canopy & pilot
                    if(aloft){
                        desiredEye=center.add(wing.scale(side*(width*.56+scale*.48)))
                                .add(forward.scale(length*(1.32-.22*glide)))
                                .add(localUp.scale(height*.34));
                        aim=center.add(forward.scale(length*(.28-.14*glide))).add(localUp.scale(height*.22));
                        roll=-bank*.92;
                        targetFov=35;
                    }else{
                        // Fender / hood-corner cam looking back at cab & windshield
                        desiredEye=center.add(flatRight.scale(side*(width+.72)))
                                .add(forward.scale(length*(1.28-.28*glide)))
                                .add(0,height*.26,0);
                        aim=center.add(forward.scale(length*.05)).add(0,height*.18,0);
                        targetFov=40;
                    }
                }
                case 5 -> { // Rigid dorsal spine / wing-root forward action cam (world rolls around fuselage!)
                    desiredEye=center.add(wing.scale(side*(width*.45+scale*.30)))
                            .subtract(forward.scale(length*(.92-.18*glide)))
                            .add(localUp.scale(height*.62+scale*.12));
                    aim=center.add(forward.scale(length*3.2)).add(localUp.scale(height*.14));
                    roll=-bank*.95;
                    targetFov=aloft?48:44;
                }
                case 11 -> { // Wingtip / rear-fender cam looking BACK past engines/tail at trailing wingmen
                    if(aloft){
                        desiredEye=center.add(wing.scale(side*(width+.55*scale)))
                                .add(forward.scale(length*(.38-.25*glide)))
                                .add(localUp.scale(height*.28));
                        aim=center.subtract(forward.scale(length*2.6)).add(localUp.scale(height*.15));
                        roll=-bank*.88;
                        targetFov=38;
                    }else{
                        desiredEye=center.add(flatRight.scale(side*(width+.82)))
                                .add(forward.scale(length*.35))
                                .add(0,height*.22,0);
                        aim=center.subtract(forward.scale(length*3.2)).add(0,height*.12,0);
                        targetFov=42;
                    }
                }
                case 9 -> { // Under-belly intake skim (air) OR low asphalt tire-height tracking (ground)
                    if(aloft){
                        double depth=Math.max(height*.60+.75,scale*.36);
                        desiredEye=center.subtract(localUp.scale(depth))
                                .add(wing.scale(side*scale*(.18-.20*glide)))
                                .add(forward.scale(length*(-1.15+1.15*glide)));
                        aim=desiredEye.add(forward.scale(scale*2.8)).add(localUp.scale(.18*scale));
                        roll=-bank*.88+side*(3-6*glide);
                        targetFov=52;
                    }else{
                        double above=Math.max(.48,height*.18)-Math.max(.43,height*.47);
                        desiredEye=center.add(flatRight.scale(side*(width+scale*.78)))
                                .add(forward.scale(length*(-1.15+2.25*glide)))
                                .add(0,above,0);
                        aim=center.add(forward.scale(length*(glide-.35)*.85)).add(0,-height*.08,0);
                        targetFov=37;
                    }
                }
                case 4 -> { // AC8 "REPLAY CAMERA PASS" — fixed tripod ahead with dynamic telephoto zoom-breath!
                    if(locked==null){
                        locked=findPassTripod(center,forward,flatRight,scale,height,aloft,side);
                        if(locked==null){
                            mountedFallback=true;
                            return sample(dt);
                        }
                    }
                    double separation=locked.distanceTo(center);
                    double give=ease((scale*1.95-separation)/(scale*1.05));
                    Vec3 retreat=locked.subtract(center).add(flatRight.scale(side*.001)).normalize();
                    desiredEye=locked.add(retreat.scale(give*scale*1.35));
                    // Telephoto when far (20 deg) -> widens dramatically as jet/convoy screams past (46 deg) -> zooms back in (21 deg)
                    double closeFactor=Math.exp(-Math.pow(separation/Math.max(12,scale*4.2),1.6));
                    targetFov=Mth.lerp(closeFactor,aloft?19.5:21.5,aloft?47.0:43.0);
                    // Dynamic whip-pan roll impulse right at closest approach
                    double along=center.subtract(locked).dot(forward);
                    roll=aloft?side*Mth.clamp(-along/Math.max(10,scale*3.5),-1,1)*9.5*closeFactor:0;
                    aim=center.add(forward.scale(scale*(.18-.10*turn)));
                }
                case 2 -> { // Low telephoto 3/4 chase-plane sweep (compresses skyscrapers behind formation!)
                    double dist=scale*(aloft?3.65:3.10);
                    double a=Math.toRadians(side*(36+74*glide));
                    desiredEye=center.add(forward.scale(Math.cos(a)*dist))
                            .add(flatRight.scale(Math.sin(a)*dist))
                            .add(0,aloft?-scale*.42:Math.max(.65,height*.35),0);
                    roll=-bank*.18+side*(3.5-7*glide)*(aloft?1:0);
                    targetFov=aloft?26:29;
                }
                case 3 -> { // High urban-canyon telephoto drone looking diagonally across the formation
                    double dist=scale*(aloft?4.4:3.6);
                    desiredEye=center.add(flatRight.scale(side*dist*(.68-.85*glide)))
                            .subtract(forward.scale(dist*(.62+.25*glide)))
                            .add(0,scale*(aloft?2.55:2.25)-scale*.35*glide,0);
                    roll=aloft?side*(6-12*glide):0;
                    targetFov=aloft?24:28;
                }
                case 6 -> { // Low head-on underbelly / grille charge
                    desiredEye=center.add(forward.scale(scale*(3.65-1.15*glide)))
                            .add(flatRight.scale(side*scale*(.45+.75*turn)))
                            .add(0,aloft?-scale*(.32+.12*glide):height*(.28-.14*glide),0);
                    roll=-bank*.20;
                    targetFov=aloft?30:33;
                }
                default -> { // Shot 7: Wide telephoto formation showcase framing all wingmen in depth
                    Vec3 lo=center,hi=center;
                    for(var actor:actors)if(actor.isAlive()&&lead.distanceToSqr(actor)<96*96){
                        Vec3 pt=at(actor,dt);
                        lo=new Vec3(Math.min(lo.x,pt.x),Math.min(lo.y,pt.y),Math.min(lo.z,pt.z));
                        hi=new Vec3(Math.max(hi.x,pt.x),Math.max(hi.y,pt.y),Math.max(hi.z,pt.z));
                    }
                    aim=lo.lerp(hi,.5);
                    double radius=lo.distanceTo(hi)*.5;
                    double d=Math.min(108,(Math.max(scale,2.4)*2.85+radius*2.15)*(1.05+turn*.22));
                    double arc=Math.toRadians(new double[]{26,48,34,58,22,40}[style%6]+turn*(aloft?28:22));
                    desiredEye=aim.add(flatRight.scale(side*d*Math.sin(arc)))
                            .add(forward.scale(d*Math.cos(arc)))
                            .add(0,d*(aloft?.12+turn*.10:.24+turn*.06),0);
                    roll=-bank*.10+side*(aloft?2.5:0);
                    targetFov=actors.size()>1?(aloft?30:33):(aloft?25:29);
                }
            }

            // Spring-lagged tracking inertia for telephoto / pass / chase cameras; crisp fuselage lock for GoPros
            boolean fresh=boom==null;
            double posGain=fresh?1:(rigidMount?1:-Math.expm1(-(activeShot==4?.85:.36)*elapsed));
            double aimGain=fresh?1:(rigidMount?1:-Math.expm1(-(activeShot==4?.22:.19)*elapsed));
            double fovGain=fresh?1:-Math.expm1(-.26*elapsed);

            Vec3 relEye=desiredEye.subtract(center), relAim=aim.subtract(center);
            boom=fresh||activeShot==4||rigidMount?relEye:boom.lerp(relEye,posGain);
            framing=fresh||rigidMount?relAim:framing.lerp(relAim,aimGain);
            // World-space telephoto tracking lag on Pass camera so vehicle slides naturally across rule-of-thirds
            if(activeShot==4){
                worldAim=worldAim==null?aim:worldAim.lerp(aim,aimGain);
            }else worldAim=null;
            steadyRoll=fresh?roll:steadyRoll+(roll-steadyRoll)*Math.min(1,rigidMount?1:-Math.expm1(-.28*elapsed));
            liveFov=fresh?targetFov:liveFov+(targetFov-liveFov)*fovGain;
            sampled=time;

            Vec3 eye=activeShot==4?desiredEye:center.add(boom);
            Vec3 lookAt=worldAim!=null?worldAim:center.add(framing);
            if(!aloft)eye=new Vec3(eye.x,Math.max(lead.getY()+.52,eye.y),eye.z);

            // Subtle speed-scaled air-buffet / asphalt vibration
            double sec=time*.05;
            double shake=Mth.clamp(speed*.025,0,.045)*(rigidMount?.45:1.0);
            if(shake>.004){
                eye=eye.add(flatRight.scale(Math.sin(sec*19.3)*shake*.65+Math.sin(sec*7.1)*shake*.35))
                       .add(0,Math.cos(sec*15.7)*shake*.55,0);
            }

            // Clean skyscraper / obstacle protection: switch to crisp airframe GoPro instead of boring top-down view
            if(!rigidMount){
                double clearance=scale*1.08;
                Vec3 offset=eye.subtract(center);
                double frac=EntryCamera.clearance(lead,center,offset);
                if(frac<.64||offset.length()*frac<clearance){
                    mountedFallback=true;
                    boom=framing=worldAim=null;
                    return sample(dt);
                }
                if(frac<.98)eye=center.add(offset.scale(frac));
            }

            Vec3 look=lookAt.subtract(eye);
            return cached=new Frame(eye,
                    (float)Math.toDegrees(Math.atan2(-look.x,look.z)),
                    -(float)Math.toDegrees(Math.atan2(look.y,look.horizontalDistance())),
                    (float)steadyRoll);
        }
    }
}

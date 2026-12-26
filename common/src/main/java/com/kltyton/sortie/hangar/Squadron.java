package com.kltyton.sortie.hangar;

import com.kltyton.sortie.Network;
import com.kltyton.sortie.Sortie;
import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** All orders are authoritative on the server. Only vehicle NBT survives unloading.
 * The transient passenger never owns equipment, inventory or a second vehicle. */
public final class Squadron {
    private Squadron(){}
    static final int COVER=0, HUNT=1, SCREEN=2, HOLD=3, REGROUP=4, DISMISS=5;
    private static final String TAG="BoardingEscort";
    private static final Map<UUID,Flight> active=new LinkedHashMap<>();
    private static final Map<ServerPlayer,Long> radio=new WeakHashMap<>();
    static boolean assigned(Entity v){return v.getPersistentData().contains(TAG);}
    static Flight flight(Entity v){
        var wing=active.get(v.getUUID());
        return wing!=null&&wing.v==v?wing:null;
    }
    static boolean reserved(Entity v,Entity rider){
        if(!assigned(v))return false;
        var wing=flight(v);
        return wing==null||wing.pilot!=rider;
    }
    static void assign(Entity v,UUID owner,UUID lead,int bay,CrewAssignment crew){
        if(!crew.enabled()||bay<1||bay>3||owner==null)return;
        var plan=crew.write();
        plan.putUUID("owner",owner);plan.putUUID("lead",lead);plan.putInt("bay",bay);
        plan.putInt("order",COVER);
        v.getPersistentData().put(TAG,plan);
        track(v);
    }
    static void track(Entity v){
        if(!assigned(v)||!Vehicles.isVehicle(v))return;
        var order=v.getPersistentData().getCompound(TAG);
        if(!order.hasUUID("owner")||!order.hasUUID("lead")||!CrewAssignment.read(order).enabled()
                ||order.getInt("bay")<1||order.getInt("bay")>3){v.getPersistentData().remove(TAG);return;}
        active.compute(v.getUUID(),(id,old)->old!=null&&old.v==v?old:new Flight(v,order));
    }
    static void cancel(Entity v){
        var wing=active.get(v.getUUID());
        if(wing==null||wing.v!=v)return;
        active.remove(v.getUUID());
        v.getPersistentData().remove(TAG);
        if(wing.pilot!=null)wing.pilot.discard();
        if(v.isAlive()&&!v.isVehicle())wing.brake();
    }
    public static boolean takeover(ServerPlayer player,Entity v){
        if(!assigned(v)||!player.isShiftKeyDown()||player.isPassenger()||!player.getMainHandItem().isEmpty())return false;
        var wing=active.get(v.getUUID());
        if(wing==null||wing.v!=v||!player.getUUID().equals(wing.owner)||player.isSpectator()||
                Departure.towing(v)||player.level()!=v.level()||v.getBoundingBox().distanceToSqr(player.getEyePosition())>36)return false;
        wing.report(player,15,true);cancel(v);
        if(!player.startRiding(v,true)){
            assign(v,wing.owner,wing.lead,wing.bay,wing.crew);
            return true;
        }
        for(Flight f:active.values())if(f.owner.equals(wing.owner)&&f.lead.equals(wing.lead)){
            f.lead=v.getUUID();f.plan.putUUID("lead",v.getUUID());
        }
        var team=new Entity[4];team[0]=v;
        for(Flight f:active.values())if(f.owner.equals(wing.owner)&&f.lead.equals(v.getUUID()))
            team[f.bay]=f.v;
        Network.reply(player,remember(player,team));
        return true;
    }
    static CompoundTag remember(ServerPlayer captain,Entity[] team){
        var n=new CompoundTag();
        for(int i=0;i<team.length;i++)if(team[i]!=null)n.putUUID("unit"+i,team[i].getUUID());
        var saved=n.copy();saved.putUUID("captain",captain.getUUID());
        team[0].getPersistentData().put("BoardingRoster",saved);
        return n;
    }
    static void refresh(ServerPlayer captain){
        var lead=captain.getVehicle();
        if(!Vehicles.isVehicle(lead)||!Departure.driving(lead,captain))return;
        var saved=lead.getPersistentData().getCompound("BoardingRoster");
        if(!saved.hasUUID("captain")||!captain.getUUID().equals(saved.getUUID("captain")))return;
        var n=new CompoundTag();
        n.putUUID("unit0",lead.getUUID());
        for(int i=1;i<=3;i++)if(saved.hasUUID("unit"+i))n.putUUID("unit"+i,saved.getUUID("unit"+i));
        Network.reply(captain,n);
    }
    static void command(ServerPlayer player,int mode,int bay){
        if(mode<COVER||mode>DISMISS||bay<0||bay>3)return;
        var lead=player.getVehicle();
        if(lead==null||!Vehicles.isVehicle(lead)||!Departure.driving(lead,player))return;
        int changed=0;
        for(var wing:List.copyOf(active.values())){
            if(!wing.owner.equals(player.getUUID())||!wing.lead.equals(lead.getUUID())||wing.v.level()!=player.level()
                    ||bay!=0&&bay!=wing.bay)continue;
            changed++;
            if(mode==DISMISS){cancel(wing.v);continue;}
            wing.plan.putInt("order",mode);
            wing.target=null;wing.recall=0;wing.hold=wing.v.position();
            wing.retarget=true;
            wing.report(player,mode==HOLD?11:mode==REGROUP?13:mode==HUNT?3:5,false);
        }
        player.displayClientMessage(Component.translatable(changed==0?"sortie.wing.none":"sortie.wing.order"+mode),true);
    }
    static void tick(MinecraftServer server){
        if(active.isEmpty())return;
        for(var wing:List.copyOf(active.values())){
            var v=wing.v;
            if(v.isRemoved()||v.level().getServer()!=server){active.remove(v.getUUID(),wing);continue;}
            if(!assigned(v)||!v.isAlive()||Vehicles.wreck(v)||Vehicles.hp(v)<=0){cancel(v);continue;}
            if(!Departure.towing(v))wing.think(server);
        }
    }
    static final class Flight {
        final Entity v;
        final UUID owner;
        UUID lead;
        final int bay;
        final CrewAssignment crew;
        final CompoundTag plan;
        final EscortPath path;
        boolean retarget;
        WingPilot pilot;
        LivingEntity target;
        Vec3 hold,lastSeen;
        int recall,lost,quiet,delay,empty;
        float hp;
        boolean low,reportReady,breaking;
        Flight(Entity v,CompoundTag plan){
            this.v=v;this.plan=plan;this.owner=plan.getUUID("owner");this.lead=plan.getUUID("lead");
            crew=CrewAssignment.read(plan);bay=plan.getInt("bay");hp=Vehicles.hp(v);
            path=new EscortPath(v,bay);hold=v.position();quiet=300+v.level().getRandom().nextInt(400);
        }
        void brake(){
            path.stop();
            if(pilot!=null)pilot.setTarget(null);
            target=null;recall=0;
        }
        void report(ServerPlayer captain,int line,boolean forced){
            long now=v.level().getGameTime();
            if(!forced&&now<radio.getOrDefault(captain,-1L))return;
            radio.put(captain,now+54);
            CompoundTag n=new CompoundTag();
            n.putInt("wingLine",line);n.putString("call",crew.call(bay));n.putBoolean("slim",crew.slim());
            n.put("speaker",crew.write());n.putInt("bay",bay);
            Network.reply(captain,n);
            quiet=360+v.level().getRandom().nextInt(401);
        }
        boolean deploy(){
            if(pilot!=null)return pilot.isAlive()&&pilot.getVehicle()==v;
            if(v.isVehicle())return false;
            pilot=new WingPilot(Sortie.PILOT.get(),v.level());
            pilot.moveTo(v.getX(),v.getY(),v.getZ(),v.getYRot(),0);
            pilot.outfit(crew,bay);
            return v.level().addFreshEntity(pilot)&&pilot.startRiding(v,true);
        }
        boolean friendly(Entity e,ServerPlayer captain){
            return e==captain||e instanceof Player||e instanceof WingPilot||e.isAlliedTo(captain)||captain.isAlliedTo(e)
                    ||e instanceof TamableAnimal pet&&pet.isTame()||e.getRootVehicle()==captain.getRootVehicle()
                    ||assigned(e.getRootVehicle());
        }
        boolean valid(LivingEntity other,ServerPlayer captain){
            return other!=null&&other.level()==v.level()&&other.isAlive()&&!other.isSpectator()&&!other.isInvulnerable()
                    &&!friendly(other,captain)&&v.distanceToSqr(other)<112*112&&captain.distanceToSqr(other)<128*128;
        }
        int priority(LivingEntity e,ServerPlayer captain,int mode){
            if(!valid(e,captain))return 0;
            if(captain.getLastHurtByMob()==e&&captain.tickCount-captain.getLastHurtByMobTimestamp()<160)return 7;
            if(e instanceof Mob mob&&(mob.getTarget()==captain||mob.getTarget()==pilot))return 6;
            if(captain.getLastHurtMob()==e&&captain.tickCount-captain.getLastHurtMobTimestamp()<160)return 5;
            if(e==pilot.getLastHurtByMob()&&pilot.tickCount-pilot.getLastHurtByMobTimestamp()<100)return 4;
            if(!(e instanceof Enemy)||mode==SCREEN)return 0;
            if(mode==HUNT)return 3;
            return captain.distanceToSqr(e)<38*38||v.distanceToSqr(e)<22*22?2:0;
        }
        void acquire(ServerPlayer captain,int mode){
            double best=-Double.MAX_VALUE;
            LivingEntity chosen=null;
            int rank=0;
            var nearby=v.level().getEntitiesOfClass(LivingEntity.class,v.getBoundingBox().inflate(mode==HUNT?88:60,50,mode==HUNT?88:60),
                    e->e instanceof Enemy||e==captain.getLastHurtByMob()||e==captain.getLastHurtMob()||e==pilot.getLastHurtByMob());
            for(var e:nearby){
                int r=priority(e,captain,mode);
                if(r==0)continue;
                double cost=v.distanceTo(e)+.3*captain.distanceTo(e);
                // Disperse on the first attack pass, but concentrate fire on immediate threats.
                if(mode==HUNT&&r<6||r<5)for(var other:active.values())
                    if(other!=this&&other.target==e&&other.lead.equals(lead))cost+=mode==HUNT?155:46;
                double score=r*64-cost+(target==e?18:0);
                if(score>best&&path.visible(e.getBoundingBox().getCenter())){
                    best=score;chosen=e;rank=r;
                }
            }
            if(chosen==null){
                if(target!=null&&recall==0)report(captain,7,false);
                target=null;return;
            }
            if(chosen!=target)report(captain,rank>=6?5:rank==5?4:2+v.level().getRandom().nextInt(2),false);
            target=chosen;lastSeen=target.position();recall=42;
        }
        void think(MinecraftServer server){
            var captain=server.getPlayerList().getPlayer(owner);
            if(pilot!=null&&(!pilot.isAlive()||pilot.getVehicle()!=v)){cancel(v);return;}
            if(captain==null||captain.level()!=v.level()||!captain.isAlive()||captain.getVehicle()==null
                    ||!lead.equals(captain.getVehicle().getUUID())||!Departure.driving(captain.getVehicle(),captain)){
                if(++lost>600)cancel(v);else if(lost==1)brake();
                return;
            }
            lost=0;
            if(!deploy()){cancel(v);return;}
            Entity chief=captain.getVehicle();
            if(!reportReady){report(captain,path.air?0:1,false);reportReady=true;}
            float health=Vehicles.hp(v);
            if(health<hp-.1)report(captain,8+v.level().getRandom().nextInt(2),false);
            hp=health;
            long capacity=Vehicles.capacity(v),fuel=Vehicles.energy(v);
            boolean reserve=capacity>0&&fuel<capacity*.08;
            if(reserve&&!low)report(captain,10,false);
            low=reserve;
            boolean danger=health<Math.max(1,Vehicles.maxHp(v)*.22)||reserve;
            if(danger&&!breaking)report(captain,6,false);
            breaking=danger;
            int mode=plan.getInt("order");
            if(mode==REGROUP&&chief.distanceToSqr(v)<24*24){
                mode=COVER;plan.putInt("order",mode);report(captain,13,false);
            }
            if(delay>0)delay--;
            if(recall>0)recall--;
            if(mode>=HOLD||danger||chief.distanceToSqr(v)>128*128){target=null;recall=0;}
            else if(retarget||(v.tickCount+bay*3)%9==0){
                retarget=false;
                acquire(captain,mode);
            }
            if(target!=null&&!valid(target,captain)){target=null;recall=0;report(captain,7,false);}
            Vec3 aim=null;
            if(target!=null){
                Vec3 center=target.getBoundingBox().getCenter();
                if(path.visible(center)){
                    lastSeen=center;recall=42;
                    aim=center.add(target.getDeltaMovement().scale(Math.min(5,v.distanceTo(target)/14)));
                    pilot.lookAt(target,24,18);
                    if(delay<=0&&path.clearShot(aim,target,captain)){
                        int result=Vehicles.superb(v)?Superb.fire(v,pilot,target,aim):Limitless.fire(v,pilot,aim);
                        if(result>0){delay=result;empty=0;}
                        else if(result<0&&++empty==30)report(captain,14,false);
                    }
                }
            }else {pilot.setYHeadRot(v.getYRot());pilot.setXRot(0);}
            Vec3 objective=aim!=null?aim:recall>0?lastSeen:null;
            if(capacity>0&&fuel<=0)path.stop();
            else if(mode==HOLD)path.station(hold);
            else path.follow(chief,objective,danger,mode==HUNT);
            if(path.diverted)report(captain,12,false);
            if(--quiet<=0){
                if(target!=null)report(captain,v.level().getRandom().nextBoolean()?3:4,false);
                else if(mode==HOLD)report(captain,11,false);
                else if(!low&&chief.distanceToSqr(v)<50*50)report(captain,path.air&&v.level().getRandom().nextBoolean()?0:1,false);
                quiet=360+v.level().getRandom().nextInt(401);
            }
        }
    }
}

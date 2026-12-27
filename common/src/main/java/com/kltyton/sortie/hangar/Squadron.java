package com.kltyton.sortie.hangar;

import com.kltyton.sortie.Network;
import com.kltyton.sortie.Sortie;
import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** All orders are authoritative on the server. Only vehicle NBT survives unloading.
 * The transient passenger never owns equipment, inventory or a second vehicle. */
public final class Squadron {
    private Squadron(){}
    private static final String ROSTER="BoardingRoster";
    private static final TicketType<UUID> REJOIN=TicketType.create("sortie_rejoin",UUID::compareTo,100);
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
        plan.putBoolean("hold",false);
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
        Entity chief=v.level() instanceof ServerLevel level?level.getEntity(wing.lead):null;
        if(chief!=null){
            var roster=chief.getPersistentData().getCompound(ROSTER);
            if(roster.hasUUID("unit"+wing.bay)&&v.getUUID().equals(roster.getUUID("unit"+wing.bay)))
                roster.remove("escort"+wing.bay);
        }
        if(wing.pilot!=null)wing.pilot.discard();
        if(v.isAlive()&&!v.isVehicle())wing.brake();
    }
    public static boolean takeover(ServerPlayer player,Entity v){
        if(!assigned(v)||!player.isShiftKeyDown()||player.isPassenger()||!player.getMainHandItem().isEmpty())return false;
        var wing=active.get(v.getUUID());
        if(wing==null||wing.v!=v||!player.getUUID().equals(wing.owner)||player.isSpectator()||
                Departure.towing(v)||player.level()!=v.level()||v.getBoundingBox().distanceToSqr(player.getEyePosition())>36)return false;
        var savedPlan=wing.plan.copy();
        cancel(v);
        if(!player.startRiding(v,true)){
            v.getPersistentData().put(TAG,savedPlan);
            track(v);
            var restored=flight(v);
            if(restored!=null)restored.trackRoute(player.getServer());
            return true;
        }
        wing.report(player,15,true);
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
        for(int i=1;i<team.length;i++)if(team[i]!=null&&assigned(team[i])){
            saved.putLong("escort"+i,team[i].chunkPosition().toLong());
            saved.putBoolean("hold",team[i].getPersistentData().getCompound(TAG).getBoolean("hold"));
        }
        team[0].getPersistentData().put(ROSTER,saved);
        return n;
    }
    static void snapshot(ServerPlayer captain,Entity lead,CompoundTag sample){
        var roster=lead.getPersistentData().getCompound(ROSTER);
        for(int i=0;i<4;i++){
            if(i>0&&!roster.hasUUID("unit"+i))continue;
            var v=i==0?lead:captain.serverLevel().getEntity(roster.getUUID("unit"+i));
            if(v==null||!v.isAlive()||lead.distanceToSqr(v)>128*128)continue;
            sample.putInt("id"+i,v.getId());
            sample.putDouble("x"+i,v.getX());
            sample.putDouble("y"+i,v.getY());
            sample.putDouble("z"+i,v.getZ());
        }
    }
    static void refresh(ServerPlayer captain){
        var lead=captain.getVehicle();
        if(!Vehicles.isVehicle(lead)||!Departure.driving(lead,captain))return;
        var saved=lead.getPersistentData().getCompound(ROSTER);
        if(!saved.hasUUID("captain")||!captain.getUUID().equals(saved.getUUID("captain")))return;
        var n=new CompoundTag();
        n.putUUID("unit0",lead.getUUID());
        for(int i=1;i<=3;i++)if(saved.hasUUID("unit"+i))n.putUUID("unit"+i,saved.getUUID("unit"+i));
        Network.reply(captain,n);
    }
    static void toggle(ServerPlayer player){
        var lead=player.getVehicle();
        if(!Vehicles.isVehicle(lead)||!Departure.driving(lead,player)||Departure.towing(lead))return;
        var saved=lead.getPersistentData().getCompound(ROSTER);
        if(!saved.hasUUID("captain")||!player.getUUID().equals(saved.getUUID("captain"))){
            player.displayClientMessage(Component.translatable("sortie.wing.none"),true);return;
        }
        boolean hold=!saved.getBoolean("hold");
        boolean changed=false;
        for(int i=1;i<=3;i++){
            if(!saved.hasUUID("unit"+i)||!saved.contains("escort"+i))continue;
            UUID id=saved.getUUID("unit"+i);
            var wing=active.get(id);
            if(wing==null||wing.v.isRemoved()){
                // A parked unit may have unloaded. Wake only its last known chunk,
                // once on recall, never force the entire route or spawn a copy.
                if(!hold)player.serverLevel().getChunkSource().addRegionTicket(
                        REJOIN,new ChunkPos(saved.getLong("escort"+i)),2,id);
            }else{
                if(!wing.belongs(player,lead))continue;
                wing.setHold(hold);
                wing.report(player,hold?11:13,false);
            }
            changed=true;
        }
        if(changed)saved.putBoolean("hold",hold);
        player.displayClientMessage(Component.translatable(!changed?"sortie.wing.none":
                hold?"sortie.wing.hold":"sortie.wing.follow"),true);
    }
    /** Vehicle weapons can attribute a hit to the hull instead of updating the
     * player's melee counters. Feed successful hits into the same target list. */
    public static void damaged(LivingEntity victim,Entity attacker){
        if(active.isEmpty()||attacker==null||victim.level().isClientSide)return;
        var root=attacker.getRootVehicle();
        if(!(victim instanceof ServerPlayer)&&!(attacker instanceof ServerPlayer)&&!Vehicles.isVehicle(root))return;
        for(var wing:active.values()){
            if(wing.v.level()!=victim.level()||wing.held())continue;
            if(victim.getUUID().equals(wing.owner)&&attacker instanceof LivingEntity hostile){
                wing.threat=hostile;wing.threatUntil=victim.level().getGameTime()+160;
            }else if(attacker.getUUID().equals(wing.owner)||root.getUUID().equals(wing.lead)){
                wing.focus=victim;wing.focusUntil=victim.level().getGameTime()+160;
            }else continue;
            wing.retarget=true;
        }
    }
    static void tick(MinecraftServer server){
        if(active.isEmpty())return;
        for(var wing:List.copyOf(active.values())){
            var v=wing.v;
            if(v.isRemoved()||v.level().getServer()!=server){active.remove(v.getUUID(),wing);continue;}
            if(!assigned(v)||!v.isAlive()||Vehicles.wreck(v)||Vehicles.hp(v)<=0){cancel(v);continue;}
            if(!Departure.towing(v))wing.think(server);
            else wing.trackRoute(server);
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
        LivingEntity target,focus,threat;
        long focusUntil,threatUntil;
        Vec3 hold,lastSeen;
        int recall,lost,quiet,delay,empty,occluded;
        float hp;
        boolean low,reportReady,breaking;
        Flight(Entity v,CompoundTag plan){
            this.v=v;this.plan=plan;this.owner=plan.getUUID("owner");this.lead=plan.getUUID("lead");
            crew=CrewAssignment.read(plan);bay=plan.getInt("bay");hp=Vehicles.hp(v);
            path=new EscortPath(v,bay);quiet=300+v.level().getRandom().nextInt(400);
            hold=held()&&plan.contains("anchorX")?new Vec3(plan.getDouble("anchorX"),
                    plan.getDouble("anchorY"),plan.getDouble("anchorZ")):v.position();
            retarget=true;
        }
        boolean belongs(ServerPlayer player,Entity chief){
            return owner.equals(player.getUUID())&&lead.equals(chief.getUUID())&&player.level()==v.level();
        }
        boolean held(){return plan.getBoolean("hold");}
        void setHold(boolean wait){
            if(held()==wait)return;
            plan.putBoolean("hold",wait);
            target=focus=threat=null;recall=0;retarget=!wait;
            path.reset();
            if(wait){
                anchor();
                if(!Departure.towing(v)&&!path.air)brake();
            }
        }
        private void anchor(){
            hold=v.position();
            plan.putDouble("anchorX",hold.x);plan.putDouble("anchorY",hold.y);plan.putDouble("anchorZ",hold.z);
        }
        void trackRoute(MinecraftServer server){
            if(!(v.level() instanceof ServerLevel level))return;
            Entity chief=level.getEntity(lead);
            if(chief==null)return;
            var roster=chief.getPersistentData().getCompound(ROSTER);
            if(!roster.hasUUID("unit"+bay)||!roster.getUUID("unit"+bay).equals(v.getUUID()))return;
            roster.putLong("escort"+bay,v.chunkPosition().toLong());
            setHold(roster.getBoolean("hold"));
            if(held()&&Departure.towing(v))anchor();
            var captain=server.getPlayerList().getPlayer(owner);
            if(captain!=null&&captain.getVehicle()==chief&&(!held()||Departure.towing(v))
                    &&(v.tickCount+bay)%24==0&&chief.distanceToSqr(v)>40*40)
                level.getChunkSource().addRegionTicket(REJOIN,v.chunkPosition(),2,v.getUUID());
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
        int priority(LivingEntity e,ServerPlayer captain){
            if(held()||!valid(e,captain))return 0;
            long now=v.level().getGameTime();
            if(e==threat&&now<threatUntil||captain.getLastHurtByMob()==e&&captain.tickCount-captain.getLastHurtByMobTimestamp()<160)return 7;
            if(e instanceof Mob mob&&(mob.getTarget()==captain||pilot!=null&&mob.getTarget()==pilot
                    ||mob.getTarget() instanceof WingPilot friend&&friend.getVehicle()!=null
                    &&flight(friend.getVehicle())!=null&&owner.equals(flight(friend.getVehicle()).owner)))return 6;
            if(e==focus&&now<focusUntil||captain.getLastHurtMob()==e&&captain.tickCount-captain.getLastHurtMobTimestamp()<160)return 5;
            if(pilot!=null&&e==pilot.getLastHurtByMob()&&pilot.tickCount-pilot.getLastHurtByMobTimestamp()<100)return 4;
            return e instanceof Enemy&&(captain.distanceToSqr(e)<64*64||v.distanceToSqr(e)<36*36)?2:0;
        }
        double score(LivingEntity candidate,ServerPlayer captain,int rank){
            double cost=v.distanceTo(candidate)+.35*captain.distanceTo(candidate)-(target==candidate?8:0);
            // Share ordinary contacts. A direct attack on the captain or
            // a captain-designated target can still draw the entire team.
            if(rank==2||rank==6)for(var ally:active.values()){
                if(ally==this||ally.held()||ally.target!=candidate||!lead.equals(ally.lead)
                        ||!owner.equals(ally.owner))continue;
                cost+=rank==2?29:14;
            }
            return cost;
        }
        void acquire(ServerPlayer captain){
            double best=Double.POSITIVE_INFINITY;
            LivingEntity chosen=null;
            int rank=0;
            long now=v.level().getGameTime();
            if(now>=focusUntil)focus=null;
            if(now>=threatUntil)threat=null;
            Set<LivingEntity> candidates=new LinkedHashSet<>();
            Collections.addAll(candidates,threat,focus,captain.getLastHurtByMob(),captain.getLastHurtMob(),pilot.getLastHurtByMob(),target);
            candidates.addAll(v.level().getEntitiesOfClass(Mob.class,captain.getBoundingBox().inflate(64,52,64),
                    e->e instanceof Enemy||e.getTarget()==captain||e.getTarget() instanceof WingPilot));
            for(var e:candidates){
                int r=priority(e,captain);
                if(r==0||r<rank)continue;
                double cost=score(e,captain,r);
                if((r>rank||cost<best)&&path.visible(e.getBoundingBox().getCenter())){
                    best=cost;chosen=e;rank=r;
                }
            }
            if(chosen==null){
                if(recall>0&&priority(target,captain)>0)return;
                if(target!=null)report(captain,7,false);
                target=null;recall=occluded=0;return;
            }
            if(chosen!=target){
                occluded=0;
                report(captain,rank>=6?5:rank==5?4:2+v.level().getRandom().nextInt(2),false);
            }
            target=chosen;lastSeen=target.getBoundingBox().getCenter();recall=42;
        }
        void think(MinecraftServer server){
            var captain=server.getPlayerList().getPlayer(owner);
            if(pilot!=null&&(!pilot.isAlive()||pilot.getVehicle()!=v)){cancel(v);return;}
            trackRoute(server);
            if(captain==null||captain.level()!=v.level()||!captain.isAlive()||captain.getVehicle()==null
                    ||!lead.equals(captain.getVehicle().getUUID())||!Departure.driving(captain.getVehicle(),captain)){
                if(lost++==0){brake();path.reset();}
                if(held()&&path.air)path.station(hold);
                else if(!held()&&lost>600)cancel(v);
                return;
            }
            lost=0;
            // Limitless clears passengers on its first entity tick. On a
            // reload the assignment may already exist before that tick.
            if(pilot==null&&Vehicles.limitless(v)&&v.tickCount<2)return;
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
            if(delay>0)delay--;
            if(recall>0)recall--;
            boolean wait=held();
            boolean recovering=path.outOfFormation(chief);
            if(wait||danger||recovering||capacity>0&&fuel<=0){target=null;recall=0;retarget=true;}
            else if(retarget||(v.tickCount+bay*3)%9==0){
                retarget=false;
                acquire(captain);
            }
            if(target!=null&&!valid(target,captain)){target=null;recall=0;report(captain,7,false);}
            Vec3 aim=null;
            if(target!=null){
                Vec3 center=target.getBoundingBox().getCenter();
                if(path.visible(center)){
                    lastSeen=center;recall=42;
                    aim=center.add(target.getDeltaMovement().scale(Math.min(5,v.distanceTo(target)/14)));
                    pilot.lookAt(target,24,18);
                    boolean open=delay<=0&&path.clearShot(aim,target,captain);
                    if(open)occluded=0;
                    else if(delay<=0&&++occluded>=6)path.seekLane(aim,target,captain);
                    if(open){
                        int result=Vehicles.superb(v)?Superb.fire(v,pilot,target,aim):Limitless.fire(v,pilot,aim);
                        if(result>0){delay=result;empty=0;}
                        else if(result<0&&++empty==30)report(captain,14,false);
                    }
                }else if(recall>0&&lastSeen!=null&&++occluded>=6){
                    path.seekLane(lastSeen,target,captain);
                }
            }else {pilot.setYHeadRot(v.getYRot());pilot.setXRot(0);}
            Vec3 objective=aim!=null?aim:recall>0?lastSeen:null;
            if(capacity>0&&fuel<=0)path.stop();
            else if(wait)path.station(hold);
            else path.follow(chief,EntryDrive.forming(chief)?null:objective,danger);
            if(!wait&&path.diverted)report(captain,12,false);
            if(--quiet<=0){
                if(target!=null)report(captain,v.level().getRandom().nextBoolean()?3:4,false);
                else if(wait)report(captain,11,false);
                else if(!low&&chief.distanceToSqr(v)<50*50)report(captain,path.air&&v.level().getRandom().nextBoolean()?0:1,false);
                quiet=360+v.level().getRandom().nextInt(401);
            }
        }
    }
}

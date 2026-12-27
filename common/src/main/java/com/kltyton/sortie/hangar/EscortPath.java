package com.kltyton.sortie.hangar;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;

/** Steer in vehicle space. The leader's heading, span and recent motion define
 * a moving formation point. Probe the entire hull before changing heading. */
final class EscortPath {
    private final Entity v;
    private final int bay;
    private final VehicleGeometry.Profile size;
    final boolean air;
    private final boolean boat,rotor;
    boolean diverted;
    private int bias,avoid,blocked;
    private final EscortPursuit pursuit=new EscortPursuit();
    private Vec3 commandedAt,requested;
    private int retry,constrained,reverse,flankTicks;
    private Vec3 flank,flankTarget;
    private boolean rallying;
    private float formationPitch=Float.NaN;
    private double cruise,climbRate;
    private boolean rolling,launched,settled;
    private Vec3 threshold;
    EscortPath(Entity v,int bay){
        this.v=v;this.bay=bay;size=VehicleGeometry.profile(v);
        String kind=Vehicles.kind(v);
        rotor=kind.equals("HELICOPTER");air=rotor||kind.equals("AIRPLANE");
        boat=kind.equals("BOAT");bias=bay==2?-1:1;
    }
    void reset(){
        pursuit.reset();commandedAt=requested=null;
        threshold=null;launched=diverted=rallying=settled=false;
        retry=constrained=avoid=blocked=reverse=flankTicks=0;flank=flankTarget=null;
    }
    private double radius(Entity lead){
        var chief=VehicleGeometry.profile(lead);
        double reach=Math.max(chief.halfWidth()+size.halfWidth()+4,chief.halfLength()+size.halfLength()+4);
        return Math.max(26,reach*(bay==3?2.25:1.6)+14);
    }
    boolean outOfFormation(Entity lead){
        var gap=lead.position().subtract(v.position());
        rallying=pursuit.regroup(air?gap.length():gap.horizontalDistance(),radius(lead));
        return rallying;
    }
    void stop(){
        commandedAt=requested=null;
        Vehicles.drive(v,false,false,false,false,false);
        if(!air&&!boat&&Vehicles.superb(v))Superb.brake(v);
        var motion=v.getDeltaMovement();
        v.setDeltaMovement(0,motion.y,0);
        if(air&&!rotor&&!airborne(v)){
            Departure.levelTow(v);
            Departure.gear(v,false);
        }
        cruise=climbRate=0;
        if(rolling){Departure.motion(v,false);rolling=false;}
    }
    private Vec3 eyes(){return v.position().add(0,Math.max(1,size.height()*.63),0);}
    private boolean visible(Vec3 from,Vec3 to){
        if(!v.level().hasChunksAt(BlockPos.containing(from),BlockPos.containing(to)))return false;
        return v.level().clip(new ClipContext(from,to,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,v)).getType()==HitResult.Type.MISS;
    }
    boolean visible(Vec3 to){return visible(eyes(),to);}
    boolean clearShot(Vec3 aim,LivingEntity target,ServerPlayer captain){
        return clearShot(eyes(),aim,target,captain);
    }
    private boolean clearShot(Vec3 origin,Vec3 aim,LivingEntity target,ServerPlayer captain){
        if(origin.distanceToSqr(aim)<36||!visible(origin,aim))return false;
        // Refuse fire through the convoy or into a group of bystanders.
        for(var unit:v.level().getEntities(v,new AABB(origin,aim).inflate(5),e->e!=target&&e.getRootVehicle()!=v
                &&(e instanceof LivingEntity||Vehicles.isVehicle(e)))){
            if(unit instanceof Enemy&&!unit.isAlliedTo(captain))continue;
            var hull=Vehicles.isVehicle(unit)?VehicleGeometry.bounds(unit,unit.position()):unit.getBoundingBox();
            if(hull.inflate(1.1).clip(origin,aim).isPresent()||hull.distanceToSqr(aim)<16)return false;
        }
        return true;
    }
    // Stay with the team. When a friendly blocks the barrel, find
    // cover on our own side of the road with a clear firing lane.
    void seekLane(Vec3 aim,LivingEntity target,ServerPlayer captain){
        if(air||flankTicks>0||captain.getVehicle()==null||captain.getVehicle().getDeltaMovement().horizontalDistance()>.19)return;
        flankTicks=14;
        Vec3 line=aim.subtract(eyes()).multiply(1,0,1);
        if(line.lengthSqr()<49||line.lengthSqr()>55*55)return;
        Vec3 across=new Vec3(line.z,0,-line.x).normalize().scale(bay==1?-1:1);
        for(int side:new int[]{1,-1})for(int step:new int[]{4,8,12}){
            var delta=across.scale(side*step).subtract(line.normalize().scale(step*.18));
            var at=v.position().add(delta);
            if(at.distanceToSqr(captain.position())>30*30||!free(delta,false)
                    ||!clearShot(eyes().add(delta),aim,target,captain))continue;
            flank=at;flankTarget=aim;flankTicks=36;return;
        }
    }
    void station(Vec3 at){
        formationPitch=Float.NaN;
        if(air&&!v.onGround()&&v.getY()>at.y-3&&airborne(v)){
            double a=v.level().getGameTime()*.014+bay;
            steer(rotor?at:at.add(25*Math.cos(a),0,25*Math.sin(a)),true,.57,0);
        }else stop();
    }
    private static boolean airborne(Entity vehicle){
        return !vehicle.onGround()&&!vehicle.isInWater()&&vehicle.level().noCollision(vehicle,
                vehicle.getBoundingBox().move(0,-1.6,0).deflate(.03));
    }
    void follow(Entity lead,Vec3 target,boolean retreat){
        formationPitch=Float.NaN;
        if(air&&!rotor&&Departure.towing(lead)){reset();stop();return;}
        if(threshold==null)threshold=lead.position();
        if(air&&!rotor&&!launched){
            // A parked flight should face down the runway until the leader rolls.
            launched=airborne(lead)||rallying||lead.distanceToSqr(threshold)>3*3
                    ||!Departure.towing(lead)&&lead.getDeltaMovement().horizontalDistanceSqr()>.015;
            if(!launched&&target==null){stop();return;}
        }
        var speed=pursuit.observe(lead.position(),lead.getDeltaMovement());
        var heading=pursuit.course(Vec3.directionFromRotation(0,lead.getYRot()),air);
        var right=new Vec3(heading.z,0,-heading.x);
        var span=VehicleGeometry.profile(lead);
        boolean flying=air&&(airborne(lead)||airborne(v)||lead.getY()-v.getY()>3.5);
        double side=bay==3?0:bay==1?-1:1;
        double width=(span.halfWidth()+size.halfWidth()+3)*(flying?1.55:1);
        double back=(span.halfLength()+size.halfLength()+4)*(bay==3?2.25:1.1);
        double lift=flying?3+bay*2:0;
        Vec3 station=lead.position().add(right.scale(width*side)).subtract(heading.scale(back)).add(0,lift,0);
        double gapToSlot=air?station.distanceTo(v.position()):station.subtract(v.position()).horizontalDistance();
        boolean jam=pursuit.stuck(v.position(),gapToSlot,Math.max(9,back*.65));
        // Like a tamed companion, recover only after genuine separation or
        // failed steering. Never replace the vehicle or bypass fuel checks.
        if(retry>0)retry--;
        var separation=lead.position().subtract(v.position());
        boolean far=(air?separation.length():separation.horizontalDistance())>Math.max(73,radius(lead)+32);
        if(retry==0&&(jam||far)&&!Departure.towing(lead)){
            retry=20;
            if(rejoin(lead,station,heading,right,width,flying))return;
        }
        if(air&&!rotor&&!flying&&target==null){
            // Do not turn across a parallel runway to reach a station which
            // is still behind us. Join laterally only after rotation.
            double ahead=lead.position().subtract(v.position()).dot(heading);
            if(ahead<3&&!rallying){stop();return;}
            steer(v.position().add(heading.scale(Math.max(6,ahead))),false,
                    Math.max(.23,speed.horizontalDistance()),lead.getYRot());
            return;
        }
        Vec3 point=station.add(speed.scale(flying?7:3));
        if(!flying&&!air){
            if(constrained>0)constrained--;
            if(blocked>4||!free(station.subtract(v.position()),false)
                    ||speed.horizontalDistance()>.24&&pursuit.bend()>.042)constrained=24;
            if(constrained>0||rallying){
                double spacing=(span.halfLength()+size.halfLength()+2.5)*bay;
                Vec3 road=pursuit.trail(spacing,v.position());
                if(road!=null&&road.distanceToSqr(lead.position())>Math.pow(span.halfLength()+size.halfLength()+1,2))
                    point=road;
                else if(constrained>0)point=lead.position().subtract(heading.scale(spacing));
            }
        }
        if(flankTicks>0)flankTicks--;
        if(flankTicks==0||retreat||target==null||speed.horizontalDistance()>.22
                ||flankTarget!=null&&target.distanceToSqr(flankTarget)>49)flank=null;
        if(retreat)point=point.subtract(heading.scale(8));
        else if(flank!=null)point=flank;
        else if(target!=null){
            double gap=target.subtract(v.position()).horizontalDistance();
            double stand=flying?22:boat?27:23;
            // Close only to firing range. Recomputing a lateral flank offset
            // at point-blank range made wheeled and tracked vehicles circle.
            if(!flying&&gap>=7&&gap<=stand+6&&speed.horizontalDistance()<.08&&gapToSlot<6&&visible(target)){
                stop();diverted=false;return;
            }
            if(speed.horizontalDistance()<.13&&gap>stand+6&&target.distanceToSqr(lead.position())<34*34)
                point=target.subtract(target.subtract(v.position()).multiply(1,0,1).normalize().scale(stand))
                        .add(right.scale(side*Math.min(4,(gap-stand)*.22))).add(0,flying?12:0,0);
            if(flying&&gap<stand)point=v.position().add(Vec3.directionFromRotation(0,v.getYRot()).scale(24)).add(0,7,0);
        }
        if(flying&&!rotor&&(target==null||speed.horizontalDistance()>.16)){
            // Aim along the leader's flight path, adding a bounded intercept
            // velocity for our station error. Seeking the marker directly
            // makes a fast jet orbit it every time it overshoots.
            double pace=Math.max(.42,speed.horizontalDistance());
            Vec3 error=station.subtract(v.position());
            if(airborne(lead)&&airborne(v)){
                formationPitch=pursuit.pitch(lead.getXRot(),error.y);
            }
            double along=error.dot(heading);
            Vec3 intercept=heading.scale(Math.max(14,pace*12))
                    .add(right.scale(Mth.clamp(error.dot(right),-30,30)));
            point=v.position().add(intercept).add(0,error.y+speed.y*12,0);
            steer(point,true,Math.max(.42,pace+Mth.clamp(along*.051,-pace*.46,Math.max(1.14,pace*.48))),lead.getYRot());
        }else steer(point,flying,Math.max(.13,speed.horizontalDistance()),lead.getYRot());
    }
    private void steer(Vec3 point,boolean flying,double pace,float align){
        Vec3 delta=point.subtract(v.position());
        double gap=delta.horizontalDistance();
        diverted=false;
        // A long wheelbase cannot turn inside its own length. Start braking
        // on arrival and do not circle a parked leader to erase tyre drift.
        boolean parking=!flying&&pace<=.131;
        double margin=Math.max(1.8,Math.min(3.1,size.halfLength()*.62));
        double arrive=parking?margin+(settled?1.65:0):1.7;
        settled=parking&&gap<arrive;
        if(!flying&&gap<arrive){
            stop();
            float old=v.getYRot();v.setYRot(Mth.approachDegrees(old,align,.86f));
            if(!free(Vec3.ZERO,false))v.setYRot(old);
            return;
        }
        float bearing=(float)Math.toDegrees(Math.atan2(-delta.x,delta.z));
        float yaw=v.getYRot();
        float rudder=Mth.wrapDegrees(bearing-yaw);
        float limit=flying?3.5f:boat?2.35f:4f;
        double goal=EscortPursuit.speed(pace,gap,rudder,flying,rotor,boat,air&&!rotor);
        double desiredRise=flying?Mth.clamp(delta.y*.081,-2.4,2.7):0;
        double rise=flying?Mth.clamp(desiredRise,climbRate-.058,climbRate+.058):0;
        double probe=Math.min(flying?13:5,Math.max(1.1,cruise*(flying?2.6:5)));
        if(!flying&&!boat&&!air&&reverse>0){
            reverse--;
            var back=Vec3.directionFromRotation(0,yaw).scale(-.16);
            if(clearMove(back,false)){
                v.setYRot(yaw-bias*limit*.58f);
                if(!free(back,false))v.setYRot(yaw);
                compensate(false);
                Vehicles.drive(v,false,false,false,false,false);
                v.setDeltaMovement(back.x,v.getDeltaMovement().y,back.z);
                commandedAt=v.position();requested=back;cruise=0;
                if(!rolling){Departure.motion(v,true);rolling=true;}
                return;
            }
            reverse=0;
        }
        if(avoid>0)avoid--;
        float turn=Mth.clamp(rudder,-limit,limit);
        Vec3 dir=Vec3.directionFromRotation(0,yaw+turn);
        v.setYRot(yaw+turn);
        if(!clearMove(dir.scale(probe).add(0,rise*2.6,0),flying)){
            if(flying&&clearMove(dir.scale(probe).add(0,1.25,0),true))rise=Math.max(.48,rise);
            else {
                if(avoid==0){
                    int preferred=rudder<0?-1:1;
                    if(blocked>=16)preferred=-bias;
                    bias=sideClear(yaw,preferred,probe,flying)?preferred:-preferred;
                    avoid=16;
                }
                turn=limit*bias;
                v.setYRot(yaw+turn);
                dir=Vec3.directionFromRotation(0,yaw+turn);
                if(!free(Vec3.ZERO,flying)){v.setYRot(yaw);turn=0;}
                if(!free(dir.scale(Math.min(probe,.8)),flying))goal=0;
                else goal=Math.min(.13,goal);
                diverted=++blocked==12;
                if(!air&&!boat&&blocked>=12&&goal==0&&free(dir.scale(-.78),false)){
                    reverse=10;blocked=0;avoid=22;
                }
            }
        }else blocked=0;
        cruise=Mth.clamp(goal,Math.max(0,cruise-.06),cruise+(flying?.089:boat?.034:.043));
        if(goal==0)cruise=0;
        boolean forward=cruise>.008;
        boolean jet=air&&!rotor&&Vehicles.superb(v);
        if(air&&!rotor&&!flying)Departure.levelTow(v);
        if(air&&!rotor){
            // Superb Warfare treats a rising input as a landing gear toggle.
            // Test the column below the hull, with a separate lowering threshold.
            double clearance=rise<0?8:5;
            Departure.gear(v,flying&&Departure.clearance(v,clearance));
        }
        Vehicles.drive(v,forward,false,false,!jet&&flying&&rise>.06,!jet&&flying&&rise<-.06);
        Vec3 velocity=v.getDeltaMovement();
        if(!forward&&!flying){stop();return;}
        Vec3 step=dir.scale(cruise).add(0,flying?rise:0,0);
        compensate(flying);
        if(!clearMove(step,flying)){stop();return;}
        // Keep native suspension, tyre animation, energy and collision integration.
        // Some upstream chassis only integrate controls for a local human driver.
        Vec3 motion=new Vec3(step.x,flying?step.y:velocity.y,step.z);
        climbRate=rise;
        commandedAt=v.position();requested=step;
        v.setDeltaMovement(motion);
        if(flying){
            float pitch=(float)-Math.toDegrees(Math.atan2(rise,Math.max(.48,cruise)));
            if(Float.isFinite(formationPitch))pitch=formationPitch;
            v.setXRot(Mth.approachDegrees(v.getXRot(),pitch,1.8f));
        }
        if(!rolling||v.tickCount%15==0){Departure.motion(v,true);rolling=true;}
    }
    private boolean sideClear(float yaw,int sign,double range,boolean flying){
        return free(Vec3.directionFromRotation(0,yaw+sign*44).scale(range),flying);
    }
    private boolean clearMove(Vec3 step,boolean flying){
        int slices=Math.max(1,(int)Math.ceil(step.length()/Math.max(.7,Math.min(1.55,size.halfWidth()*1.35))));
        for(int i=1;i<=slices;i++)if(!free(step.scale(i/(double)slices),flying))return false;
        return true;
    }
    // Some chassis overwrite the AI driver's movement in their native tick.
    // Supply only the missing displacement and let collision resolution run.
    private void compensate(boolean flying){
        if(requested==null||commandedAt==null)return;
        Vec3 actual=v.position().subtract(commandedAt);
        if(requested.lengthSqr()<.0001||actual.lengthSqr()>requested.lengthSqr()*2)return;
        double fraction=actual.dot(requested)/requested.lengthSqr();
        if(fraction>=.86)return;
        var shortfall=requested.scale(1-Mth.clamp(fraction,0,1));
        if(!flying)shortfall=shortfall.multiply(1,0,1);
        if(clearMove(shortfall,flying))v.move(MoverType.SELF,shortfall);
    }
    private boolean rejoin(Entity lead,Vec3 slot,Vec3 heading,Vec3 right,double width,boolean flying){
        if(v.isPassenger()||v.getPassengers().stream().anyMatch(p->!(p instanceof WingPilot)))return false;
        boolean inSky=air&&airborne(lead);
        if(flying&&!inSky&&airborne(v))return false;
        float yaw=v.getYRot();
        v.setYRot(lead.getYRot());
        for(int i=0;i<9;i++){
            double shift=i%3==0?0:i%3==1?1:-1;
            var pos=slot.add(right.scale(shift*width)).subtract(heading.scale((i/3)*(size.halfLength()*2+3)));
            if(!inSky){
                pos=surface(pos,lead);
                if(pos==null)continue;
            }
            if(!free(pos.subtract(v.position()),inSky))continue;
            var box=VehicleGeometry.bounds(v,pos).deflate(.02);
            var world=v.level();
            if(world.getBlockCollisions(v,box).iterator().hasNext()||!world.noCollision(v,box)
                    ||!world.getEntities(v,box.inflate(1),e->e.getRootVehicle()!=v&&e instanceof LivingEntity).isEmpty())continue;
            if(!inSky&&!supported(pos,heading,right))continue;
            // moveTo keeps the same passengers, cargo, health and energy.
            v.moveTo(pos.x,pos.y,pos.z,lead.getYRot(),inSky?lead.getXRot():0);
            if(air&&!rotor)Departure.gear(v,inSky&&Departure.clearance(v,5));
            reset();launched=true;
            var momentum=lead.getDeltaMovement();
            if(momentum.lengthSqr()>100)momentum=Vec3.ZERO;
            v.setDeltaMovement(inSky?momentum:momentum.multiply(1,0,1));
            cruise=momentum.horizontalDistance();climbRate=inSky?momentum.y:0;
            return true;
        }
        v.setYRot(yaw);
        return false;
    }
    private Vec3 surface(Vec3 at,Entity chief){
        var world=v.level();
        var block=BlockPos.containing(at);
        if(!world.hasChunkAt(block))return null;
        if(boat){
            if(!chief.isInWater()&&!"BOAT".equals(Vehicles.kind(chief)))return null;
            return at;
        }
        if(airborne(chief))return null;
        for(int i=0;i<5;i++){
            var floor=block.offset(0,i%2==0?i/2-1:-(i+1)/2-1,0);
            var state=world.getBlockState(floor);
            if(!state.getFluidState().isEmpty())continue;
            var shape=state.getCollisionShape(world,floor);
            if(shape.isEmpty())continue;
            double y=floor.getY()+shape.max(net.minecraft.core.Direction.Axis.Y);
            if(Math.abs(y-at.y)<=1.15)return new Vec3(at.x,y,at.z);
        }
        return null;
    }
    private boolean supported(Vec3 at,Vec3 heading,Vec3 right){
        var level=v.level();
        for(int i=-1;i<=1;i++)for(int k=-1;k<=1;k++){
            var pos=at.add(heading.scale(i*size.halfLength()*.72)).add(right.scale(k*size.halfWidth()*.73));
            BlockPos below=BlockPos.containing(pos.add(0,-.32,0));
            if(boat){
                if(!level.getFluidState(below).is(FluidTags.WATER))return false;
            }else if(!level.getFluidState(below).isEmpty()||level.getBlockState(below).getCollisionShape(level,below).isEmpty())return false;
        }
        return true;
    }
    private boolean free(Vec3 step,boolean flying){
        var floor=v.position().add(step);
        var box=VehicleGeometry.runningBounds(v,floor).deflate(.025);
        var level=v.level();
        if(!level.hasChunksAt(BlockPos.containing(box.minX,box.minY,box.minZ),BlockPos.containing(box.maxX,box.maxY,box.maxZ))
                ||!level.getWorldBorder().isWithinBounds(box)||box.maxY>=level.getMaxBuildHeight()
                ||level.getBlockCollisions(v,box).iterator().hasNext())return false;
        if(boat&&!level.getFluidState(BlockPos.containing(floor.add(0,-.32,0))).is(FluidTags.WATER)
                &&!level.getFluidState(BlockPos.containing(floor)).is(FluidTags.WATER))return false;
        if(!boat&&!flying&&step.lengthSqr()>.01){
            var below=BlockPos.containing(floor.add(0,-.32,0));
            if(level.getFluidState(below).is(FluidTags.WATER)||level.isEmptyBlock(below)&&level.isEmptyBlock(below.below()))return false;
        }
        for(var e:level.getEntities(v,box.inflate(3),e->e.getRootVehicle()!=v&&(e instanceof Player||Vehicles.isVehicle(e)))){
            var unit=Vehicles.isVehicle(e)?VehicleGeometry.bounds(e,e.position()):e.getBoundingBox();
            if(unit.inflate(.34).intersects(box))return false;
        }
        return true;
    }
}

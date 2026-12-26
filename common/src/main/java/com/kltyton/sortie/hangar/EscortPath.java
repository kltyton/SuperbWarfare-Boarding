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
    private Vec3 previous, filteredVelocity;
    private float formationPitch=Float.NaN;
    private double cruise,climbRate;
    private boolean rolling,launched;
    private Vec3 threshold;
    EscortPath(Entity v,int bay){
        this.v=v;this.bay=bay;size=VehicleGeometry.profile(v);
        String kind=Vehicles.kind(v);
        rotor=kind.equals("HELICOPTER");air=rotor||kind.equals("AIRPLANE");
        boat=kind.equals("BOAT");bias=bay==2?-1:1;
    }
    void stop(){
        Vehicles.drive(v,false,false,false,false,false);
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
        var origin=eyes();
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
    void station(Vec3 at){
        formationPitch=Float.NaN;filteredVelocity=null;previous=null;
        if(air&&!v.onGround()&&v.getY()>at.y-3&&airborne(v)){
            double a=v.level().getGameTime()*.014+bay;
            steer(rotor?at:at.add(25*Math.cos(a),0,25*Math.sin(a)),true,.57,0);
        }else stop();
    }
    private static boolean airborne(Entity vehicle){
        return !vehicle.onGround()&&!vehicle.isInWater()&&vehicle.level().noCollision(vehicle,
                vehicle.getBoundingBox().move(0,-1.6,0).deflate(.03));
    }
    void follow(Entity lead,Vec3 target,boolean retreat,boolean hunt){
        formationPitch=Float.NaN;
        if(air&&!rotor&&Departure.towing(lead)){threshold=null;previous=null;stop();return;}
        if(threshold==null)threshold=lead.position();
        if(air&&!rotor&&!launched){
            // A parked flight should face down the runway until the leader rolls.
            launched=airborne(lead)||lead.distanceToSqr(threshold)>3*3
                    ||!Departure.towing(lead)&&lead.getDeltaMovement().horizontalDistanceSqr()>.015;
            if(!launched&&target==null){stop();return;}
        }
        var heading=Vec3.directionFromRotation(0,lead.getYRot());
        var right=new Vec3(heading.z,0,-heading.x);
        var span=VehicleGeometry.profile(lead);
        boolean flying=air&&(airborne(lead)||airborne(v)||lead.getY()-v.getY()>3.5);
        double side=bay==3?0:bay==1?-1:1;
        double width=(span.halfWidth()+size.halfWidth()+3)*(flying?1.55:1);
        double back=(span.halfLength()+size.halfLength()+4)*(bay==3?2.25:1.1);
        var speed=previous==null?lead.getDeltaMovement():lead.position().subtract(previous);
        previous=lead.position();
        if(speed.lengthSqr()>36){speed=Vec3.ZERO;filteredVelocity=null;}
        if(flying&&!rotor&&target==null){
            filteredVelocity=filteredVelocity==null?speed:filteredVelocity.lerp(speed,.24);
            speed=filteredVelocity;
        }else filteredVelocity=null;
        if(air&&!rotor&&!flying&&target==null){
            // Do not turn across a parallel runway to reach a station which
            // is still behind us. Join laterally only after rotation.
            double ahead=lead.position().subtract(v.position()).dot(heading);
            if(ahead<3){stop();return;}
            steer(v.position().add(heading.scale(Math.max(6,ahead))),false,
                    Math.max(.23,speed.horizontalDistance()),lead.getYRot());
            return;
        }
        double lift=flying?3+bay*2:0;
        Vec3 point=lead.position().add(speed.scale(flying?7:3))
                .add(right.scale(width*side)).subtract(heading.scale(back)).add(0,lift,0);
        if(retreat)point=point.subtract(heading.scale(8));
        else if(target!=null){
            double gap=target.subtract(v.position()).horizontalDistance();
            double stand=flying?22:boat?27:23;
            // Close only to firing range. Recomputing a lateral flank offset
            // at point-blank range made wheeled and tracked vehicles circle.
            if(!flying&&gap>=7&&gap<=stand+6&&lead.distanceToSqr(v)<68*68&&visible(target)){
                stop();diverted=false;return;
            }
            if((hunt||gap>30)&&gap>stand&&target.distanceToSqr(lead.position())<90*90)
                point=target.subtract(target.subtract(v.position()).multiply(1,0,1).normalize().scale(stand))
                        .add(right.scale(side*Math.min(4,(gap-stand)*.22))).add(0,flying?12:0,0);
            if(flying&&gap<stand)point=v.position().add(Vec3.directionFromRotation(0,v.getYRot()).scale(24)).add(0,7,0);
        }
        if(flying&&!rotor&&target==null){
            // Aim along the leader's flight path, adding a bounded intercept
            // velocity for our station error. Seeking the marker directly
            // makes a fast jet orbit it every time it overshoots.
            double pace=Math.max(.42,speed.horizontalDistance());
            Vec3 station=point.subtract(speed.scale(7));
            Vec3 error=station.subtract(v.position());
            if(airborne(lead)&&airborne(v)){
                // A slow aircraft can sink with its nose level. Match attitude independently of climb rate.
                formationPitch=Mth.clamp(lead.getXRot()+(float)Mth.clamp(-error.y*.8,-9,9),-78,78);
            }
            double along=error.dot(heading);
            Vec3 pursuit=heading.scale(Math.max(14,pace*16))
                    .add(right.scale(Mth.clamp(error.dot(right),-30,30)));
            point=v.position().add(pursuit).add(0,error.y+speed.y*12,0);
            steer(point,true,Math.max(.42,pace+Mth.clamp(along*.035,-pace*.46,.92)),lead.getYRot());
        }else steer(point,flying,Math.max(.28,speed.horizontalDistance()+.085),lead.getYRot());
    }
    private void steer(Vec3 point,boolean flying,double pace,float align){
        Vec3 delta=point.subtract(v.position());
        double gap=delta.horizontalDistance();
        diverted=false;
        if(!flying&&gap<1.7){
            stop();
            float old=v.getYRot();v.setYRot(Mth.approachDegrees(old,align,.86f));
            if(!free(Vec3.ZERO,false))v.setYRot(old);
            return;
        }
        float bearing=(float)Math.toDegrees(Math.atan2(-delta.x,delta.z));
        float yaw=v.getYRot();
        float rudder=Mth.wrapDegrees(bearing-yaw);
        float limit=flying?3.5f:boat?2.35f:4f;
        double cap=flying?rotor?1.85:4.5:air?.39:boat?.49:.51;
        double goal=Math.min(cap,Math.min(pace+gap*.011,Math.sqrt(gap*.023)));
        if(flying&&!rotor)goal=Mth.clamp(pace,.42,cap);
        else goal*=Mth.clamp(1-Math.abs(rudder)/78,0,1);
        double desiredRise=flying?Mth.clamp(delta.y*.065,-.55,.72):0;
        double rise=flying?Mth.clamp(desiredRise,climbRate-.058,climbRate+.058):0;
        double probe=Math.min(4,Math.max(1.1,cruise*5));
        if(avoid>0)avoid--;
        float turn=Mth.clamp(rudder,-limit,limit);
        Vec3 dir=Vec3.directionFromRotation(0,yaw+turn);
        v.setYRot(yaw+turn);
        if(!free(dir.scale(probe).add(0,rise*3,0),flying)){
            if(flying&&free(dir.scale(probe).add(0,1.25,0),true))rise=.4;
            else {
                if(avoid==0){
                    bias=sideClear(yaw,-1,probe,flying)?-1:1;
                    if(!sideClear(yaw,bias,probe,flying)&&blocked>16)bias=-bias;
                    avoid=16;
                }
                turn=limit*bias;
                v.setYRot(yaw+turn);
                dir=Vec3.directionFromRotation(0,yaw+turn);
                if(!free(Vec3.ZERO,flying)){v.setYRot(yaw);turn=0;}
                if(!free(dir.scale(Math.min(probe,.8)),flying))goal=0;
                else goal=Math.min(.13,goal);
                diverted=++blocked==12;
            }
        }else blocked=0;
        cruise=Mth.clamp(goal,Math.max(0,cruise-.06),cruise+(flying?.055:.013));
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
        if(!free(step,flying)){stop();return;}
        // Keep native suspension, tyre animation, energy and collision integration.
        // Some upstream chassis only integrate controls for a local human driver.
        Vec3 motion=new Vec3(step.x,flying?step.y:velocity.y,step.z);
        climbRate=rise;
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

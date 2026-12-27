package com.kltyton.sortie.hangar;

import com.kltyton.sortie.Sortie;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Two telescopic hangar doors. Only a prefab with both rail headers owns them. */
public final class HangarDoors {
    public static final int TRAVEL = 70;

    /** Four fixed tracks behind each jamb. Track 0 closes at the centre seal.
     * Even the raised mouldings fit inside one 0.14-block envelope. */
    public static final int TRACKS=4;
    public static final double PITCH=12.5/TRACKS, DEPTH=.124;
    public static double railDepth(int track) { return .615+track*.184; }
    public static double innerEdge(int track,double fraction) {
        double closed=PITCH*track;
        return closed+(12.54+track*.041-closed)*fraction;
    }
    // The outer leaf folds back to the jamb. Its return has to clear the
    // other three leaves even when all four are stacked inside the pocket.
    public static final double JAMB=12.5, STOP=.522, RETURN=.14, SEAL=.074;
    public static double width(int track) { return PITCH+(track==TRACKS-1?.39:.185); }
    public static double tip(int track,double fraction){return innerEdge(track,fraction)+width(track);}
    public static double returnEdge(double fraction){return tip(TRACKS-1,fraction)-RETURN;}

    private final Hangar home;
    private final Leaf front = new Leaf(), rear = new Leaf();
    private Direction heading;
    private int inset=Airfield.INSET;
    private long inspect;
    private boolean intact;

    HangarDoors(Hangar home) { this.home=home; }
    public boolean installed(){return heading!=null && intact;}
    int inset(){return inset;}
    public Direction heading(){return heading;}
    public BlockPos portal(boolean exit) {
        return home.getBlockPos().relative(heading.getClockWise(),14).relative(heading, (exit?36:0)-inset);
    }
    public double opening(boolean exit, float delta) {
        var leaf=exit?front:rear;
        double time=home.getLevel().getGameTime()+(double)delta;
        double t=home.getLevel().isClientSide?leaf.sample(time):leaf.fraction(time);
        return t*t*(3-2*t);
    }
    void configure(Direction face){heading=face;inspect=0;}

    private enum Rails { PRESENT, MISSING, UNLOADED }
    private Rails rails(Direction face,int offset){
        var level=home.getLevel();
        for(int z:new int[]{-1-offset,37-offset}){
            var center=home.getBlockPos().relative(face.getClockWise(),14).relative(face,z);
            for(int x:new int[]{-13,0,13}){
                var pos=center.relative(face.getClockWise(),x).above(9);
                if(!level.hasChunkAt(pos))return Rails.UNLOADED;
                if(!level.getBlockState(pos).is(Sortie.PORTAL.get()))return Rails.MISSING;
            }
        }
        return Rails.PRESENT;
    }
    void tick(boolean staged) {
        var level=home.getLevel();
        long now=level.getGameTime();
        if(now>=inspect){
            inspect=now+80;
            Direction candidate=heading;
            if(candidate==null && home.bays[0]!=null)candidate=home.bays[0].facing;
            var status=candidate==null?Rails.MISSING:rails(candidate,inset);
            boolean found=status==Rails.PRESENT;
            int prior=inset;
            // Infer the actual distance from the paired lintels. Moving the console
            // along the service aisle must never offset either door into the apron.
            if(candidate!=null&&status==Rails.MISSING){
                for(int i=1;i<=8;i++)if(i!=inset&&rails(candidate,i)==Rails.PRESENT){
                    inset=i;found=true;break;
                }
            }
            if(found)heading=candidate;
            // A chunk boundary is not a demolition. Never remove both leaves
            // just because the far lintel dropped out of simulation distance.
            if(status==Rails.UNLOADED)inspect=now+10;
            else if(intact!=found||prior!=inset){intact=found;notifyClients();}
        }
        if(!installed())return;
        if(now%4!=0)return;
        boolean convoy=staged||Departure.using(home);
        if(move(front,true,convoy,now)|move(rear,false,false,now))notifyClients();
    }
    private boolean move(Leaf leaf,boolean exit,boolean hold,long now){
        var pos=portal(exit);
        var level=home.getLevel();
        if(!hold){
            var center=Vec3.atBottomCenterOf(pos).add(0,4.5,0);
            boolean ns=heading.getAxis()==Direction.Axis.Z;
            var lane=AABB.ofSize(center,ns?25:8,9,ns?8:25);
            var approach=lane.inflate(ns?0:12,0,ns?12:0);
            for(Entity e:level.getEntities((Entity)null,approach)){
                if(e.isSpectator()||!e.isAlive())continue;
                if(Vehicles.isVehicle(e)){
                    var body=VehicleGeometry.bounds(e,e.position());
                    if(body.intersects(lane)||e.getDeltaMovement().horizontalDistanceSqr()>.0004&&body.intersects(approach)){hold=true;break;}
                }else if(e instanceof LivingEntity&&lane.intersects(e.getBoundingBox())){hold=true;break;}
            }
        }
        if(hold)leaf.until=now+36;
        boolean open=hold || now<leaf.until;
        if(open==leaf.open)return false;
        leaf.origin=leaf.fraction(now);
        leaf.since=now;leaf.open=open;
        level.playSound(null,pos.above(3),open?SoundEvents.PISTON_EXTEND:SoundEvents.PISTON_CONTRACT,SoundSource.BLOCKS,.65f,.56f);
        return true;
    }
    private void notifyClients(){
        home.setChanged();
        var state=home.getBlockState();
        home.getLevel().sendBlockUpdated(home.getBlockPos(),state,state,2);
    }
    void write(CompoundTag tag){
        if(heading==null)return;
        tag.putInt("rail",heading.get2DDataValue());tag.putInt("railInset",inset);
        tag.putBoolean("panels",intact);
        tag.put("frontDoor",front.save());tag.put("rearDoor",rear.save());
    }
    void read(CompoundTag tag){
        inset=tag.contains("railInset")?Mth.clamp(tag.getInt("railInset"),1,8):Airfield.INSET;
        heading=tag.contains("rail")?Direction.from2DDataValue(tag.getInt("rail")):null;
        intact=tag.getBoolean("panels");
        front.load(tag.getCompound("frontDoor"));rear.load(tag.getCompound("rearDoor"));
    }
    private static final class Leaf{
        long since,until;
        double origin;
        boolean open;
        private double last=Double.NaN, displayed;
        double sample(double now){
            double t=fraction(now);
            if(Double.isNaN(last)||Math.abs(now-last)>TRAVEL)displayed=t;
            else if(now>last){
                // Paused ticks, shadow passes and a time correction must not
                // make a leaf travel backwards for one frame.
                double travel=(now-last)*1.15/TRAVEL;
                displayed+=open?Mth.clamp(t-displayed,0,travel):Mth.clamp(t-displayed,-travel,0);
            }
            if(Double.isNaN(last)||now>last||last-now>TRAVEL)last=now;
            return displayed;
        }
        double fraction(double now){return Mth.clamp(origin+(open?1:-1)*Math.max(0,now-since)/TRAVEL,0,1);}
        CompoundTag save(){
            var n=new CompoundTag();
            n.putBoolean("open",open);n.putDouble("from",origin);n.putLong("since",since);n.putLong("hold",until);
            return n;
        }
        void load(CompoundTag n){
            open=n.getBoolean("open");origin=n.getDouble("from");since=n.getLong("since");until=n.getLong("hold");
        }
    }
}

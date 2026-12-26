package com.kltyton.sortie.hangar;

import com.kltyton.sortie.Sortie;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;

/** A job is assigned to one crew and a specific contact tick. The server and
 * spectators reconstruct the same schedule from the blueprint, even on rejoin. */
final class Construction {
    private record Step(BlockPos pos,BlockState state,int crew) {}
    private record Job(int stage,int crew,int time,int column,int row,int height,int width) {}
    private final Airfield design;
    private final TreeMap<Integer,List<Step>> jobs=new TreeMap<>();
    private final List<Map<Integer,NavigableMap<Integer,Job>>> stations=new ArrayList<>();
    private final int[] starts=new int[PASSES];
    private final int[] lengths=new int[PASSES];
    private int clock,index;
    private boolean stalled;
    private int duration;

    Construction(Airfield design){
        this.design=design;
        for(int i=0;i<PASSES;i++)stations.add(new TreeMap<>());
        var work=new LinkedHashMap<BlockPos,Job>();
        for(var entry:design.plan.entrySet()){
            var pos=entry.getKey();
            if(pos.equals(design.desk))continue;
            var d=pos.subtract(design.origin);
            int x=d.getX()*design.right.getStepX()+d.getZ()*design.right.getStepZ();
            int z=d.getX()*design.forward.getStepX()+d.getZ()*design.forward.getStepZ();
            var job=assign(x,d.getY(),z,entry.getValue());
            work.put(pos,job);
            int s=job.stage;
            lengths[s]=Math.max(lengths[s],job.time+1);
            stations.get(s).computeIfAbsent(job.crew,k->new TreeMap<>()).putIfAbsent(job.time,job);
        }
        dispatch();
        work.forEach((pos,q)->jobs.computeIfAbsent(contactStart[q.stage]+q.time,k->new ArrayList<>())
                .add(new Step(pos,design.plan.get(pos),q.crew)));
    }
    private Job assign(int x,int y,int z,BlockState state){
        int a=Math.abs(x-14),side=x<14?0:1,sign=side==0?-1:1;
        if(design.dock){
            int id=x<14?x+2:x-21;
            return new Job(0,id,z*9,x,z,0,1);
        }
        if(y<0){
            int left=x< -3?-24:x<32?-3:x<=52?32:56;
            int width=left==-3?5:7;
            int start=left+(x-left)/width*width;
            int id=start+24;
            return new Job(0,id,5*(z+13)+(id%3)*3,start+width/2,z,0,width);
        }
        if(0<=z&&z<=36){
            boolean door=z==0||z==36;
            int roof=design.course(a);
            if(y==roof)return new Job(3,(x+3)/3,z*6,Math.min(30,(x+3)/3*3-2),z,y,3);
            if(z%6==0&&(a==16&&y<roof-1||state.is(Sortie.POST.get())||state.is(Sortie.FRAME.get())&&y>=roof-2)){
                int t=a==16&&y<roof-1?y*9:96+8*(17-a);
                return new Job(1,z/3+side,t,x,z,y,1);
            }
            if(a==17||a>=15&&!door&&y>=6){
                int section=Math.min(5,z/6);
                int pair=Math.min(2,(z-6*section)/2);
                int order=y%2==0?pair:2-pair;
                return new Job(2,side*6+section,(y*3+order)*10,14+sign*17,6*section+1+2*pair,y,2);
            }
            if(door){
                int group=(x+3)/5;
                return new Job(4,(z==0?0:8)+group,y*10,group*5-1,z==0?-1:37,y,5);
            }
            if(y>=5){
                int group=(x+3)/4;
                if(z==12||z==13&&y==8)
                    return new Job(5,group,10*(y-3),group*4-1,12,y,4);
                return new Job(3,(x+3)/3,z*6,Math.min(30,(x+3)/3*3-2),z,roof,3);
            }
            int section=z/6;
            return new Job(6,side*6+section,9*(2*y+z%2),14+sign*15,section*6+3,y,3);
        }
        if(z==-1||z==37){
            int group=(x+3)/5;
            return new Job(4,(z==-1?0:8)+group,y*10,group*5-1,z==-1?-1:37,y,5);
        }
        int sector=a<12?0:1;
        return new Job(6,12+side*2+sector,(z==-8?0:45)+y*9,14+sign*(9+sector*5),z,y,5);
    }
    int stage(){for(int i=PASSES-1;i>=0;i--)if(lengths[i]>0&&clock>=starts[i])return phase(i);return 0;}
    int percent(){return clock*100/duration;}
    CompoundTag save(){
        var tag=new CompoundTag();
        tag.putLong("start",design.origin.asLong());tag.putInt("dir",design.forward.get2DDataValue());
        tag.putBoolean("sloped",design.sloped);
        tag.putBoolean("dock",design.dock);tag.putInt("time",clock);tag.putInt("step",index);
        tag.putInt("schedule",2);tag.putBoolean("paused",stalled);
        return tag;
    }
    static Construction read(CompoundTag tag){
        var job=new Construction(new Airfield(BlockPos.of(tag.getLong("start")),
                Direction.from2DDataValue(tag.getInt("dir")),tag.getBoolean("dock"),tag.getBoolean("sloped")));
        job.update(tag);
        return job;
    }
    void update(CompoundTag tag){
        // An earlier schedule used different batch boundaries. Replay the
        // idempotent plan to pick up any unfinished cells, never reuse an old index.
        boolean legacy=tag.getInt("schedule")<2;
        clock=legacy?0:Math.max(0,Math.min(duration,tag.getInt("time")));
        index=legacy?0:Math.max(0,tag.getInt("step"));
        stalled=tag.getBoolean("paused");
    }
    private static double smooth(double t){
        t=Math.max(0,Math.min(1,t));return t*t*(3-2*t);
    }
    private Vec3 at(double x,double y,double z){
        return Vec3.atBottomCenterOf(design.origin).add(x*design.right.getStepX()+z*design.forward.getStepX(),y,
                x*design.right.getStepZ()+z*design.forward.getStepZ());
    }
    // A worker keeps the same carrier from the first pour to the last inspection.
    // Waypoints are in blueprint coordinates. Lifts lower before turning or travelling.
    private record Pose(double x,double z,double y,double yaw) {
        Pose ground(){return new Pose(x,z,.56,yaw);}
        Pose interpolate(Pose b,double t){
            double turn=net.minecraft.util.Mth.wrapDegrees(b.yaw-yaw);
            return new Pose(x+(b.x-x)*t,z+(b.z-z)*t,y+(b.y-y)*t,yaw+turn*t);
        }
    }
    private record Mark(Pose pose,int phase,int width,boolean work){}
    private static final int PASSES=7;
    private final List<NavigableMap<Integer,Mark>> tracks=new ArrayList<>();
    private final int[] contactStart=new int[PASSES];
    private int lastDrive;
    private Pose workPose(Job a){
        int s=a.stage;
        double x=a.column,z=a.row,lift=.56,yaw=0;
        int sign=x<14?-1:1;
        if(design.dock)return new Pose(x,z+.86,0,180);
        if(s==0){
            z+=1.10;
            if(Math.abs(x)<2.0&&Math.abs(z-2)<3.2)x-=2.5*smooth((3.2-Math.abs(z-2))/1.7);
        }else{
            double target=a.height;
            if(s==2){x+=1.22*sign;yaw=-sign*90;}
            else if(s==6&&z>=0){x-=sign*1.54;yaw=sign*90;}
            else if(s==4&&z<=0||s==6&&z<0){z-=1.25;}
            else{z+=s==3?.96:1.24;yaw=180;}
            if(s==3&&design.sloped){
                int span=Math.min(17,Math.abs(a.column-14));
                target=RoofPanel.top(span)-(span==0?0:.21);
            }
            lift=Math.max(.56,target-(s==3?3.48:s==1?1.37:.95));
        }
        return new Pose(x,z,lift,yaw);
    }
    private static int phase(int pass){return pass<5?pass:pass-1;}
    private int operator(Job job,int order){
        if(design.dock)return job.stage==0?order:job.column<14?0:8;
        int n=job.crew;
        return switch(job.stage){
            case 0 -> order;
            case 1 -> (n&1)==0?n/2:15-n/2;
            case 2 -> n<6?n:15-(n-6);
            case 3 -> order<6?5-order:15-(11-order);
            case 4 -> n;
            case 5 -> 4+n;
            case 6 -> n<12?n<6?5-n:10+n-6:n==12?6:n==13?7:n==14?8:9;
            default -> throw new IllegalArgumentException("invalid station");
        };
    }
    private static int move(NavigableMap<Integer,Mark> track,int time,Pose point){
        var a=track.lastEntry().getValue().pose;
        double travel=Math.hypot(point.x-a.x,point.z-a.z);
        double lift=Math.abs(point.y-a.y);
        double turn=Math.abs(net.minecraft.util.Mth.wrapDegrees(point.yaw-a.yaw));
        int span=(int)Math.ceil(Math.max(Math.max(travel*3.75,lift*7.7),turn/9));
        if(span==0)return time;
        track.put(time+span,new Mark(point,-1,1,false));
        return time+span;
    }
    private static int drive(NavigableMap<Integer,Mark> track,int time,double x,double z){
        Pose a=track.lastEntry().getValue().pose;
        if(Math.hypot(x-a.x,z-a.z)<.12)return time;
        double heading=Math.toDegrees(Math.atan2(-(x-a.x),z-a.z));
        time=move(track,time,new Pose(a.x,a.z,a.y,heading));
        return move(track,time,new Pose(x,z,a.y,heading));
    }
    private int transfer(NavigableMap<Integer,Mark> track,int time,int pass,Pose target){
        Pose a=track.lastEntry().getValue().pose;
        time=move(track,time,a.ground());
        // The side wall is closed from pass 2 on. Enter through an open door.
        // Get clear of the pillars and the jambs before changing lanes.
        boolean outside=Math.abs(a.x-14)>16.5;
        boolean across=pass>=3&&outside&&Math.abs(target.x-14)<16.5;
        if(across){
            double lane=target.z<18?-4:40;
            time=drive(track,time,a.x,lane);
            time=drive(track,time,target.x,lane);
        }else if(pass==2){
            time=drive(track,time,target.x,a.z);
        }else if(pass>=4&&(a.z<=0||a.z>=36||target.z<=0||target.z>=36)){
            double start=a.z>18?40:-4,end=target.z>18?40:-4;
            if(a.z<=0||a.z>=36)time=drive(track,time,a.x,start);
            double via=Math.max(3,Math.min(25,target.x));
            if(a.z<=0||a.z>=36)time=drive(track,time,via,start);
            if(target.z<=0||target.z>=36){
                time=drive(track,time,via,end);
                time=drive(track,time,target.x,end);
            }
        }
        time=drive(track,time,target.x,target.z);
        time=move(track,time,target.ground());
        return move(track,time,target);
    }
    private void dispatch(){
        int count=design.dock?9:16;
        for(int i=0;i<count;i++)tracks.add(new TreeMap<>());
        for(int s=0;s<PASSES;s++){
            starts[s]=duration;
            if(lengths[s]==0)continue;
            int order=0,ready=duration+20;
            var assigned=new HashMap<Integer,NavigableMap<Integer,Job>>();
            for(var route:stations.get(s).values()){
                int id=operator(route.firstEntry().getValue(),order++);
                if(assigned.put(id,route)!=null)throw new IllegalStateException("Double assignment "+s+"/"+id);
            }
            for(int id=0;id<count;id++){
                var track=tracks.get(id);
                var jobs=assigned.get(id);
                Pose to;
                if(jobs!=null)to=workPose(jobs.firstEntry().getValue());
                else if(design.dock)continue;
                else to=new Pose(id<8?-7:35,42+(id<8?id:15-id)*2.1,.56,180);
                int t=duration;
                if(track.isEmpty()){
                    track.put(0,new Mark(new Pose(to.x,to.z-6,to.y,design.dock?180:0),-1,1,false));
                    t=move(track,0,to);
                }else if(design.dock){
                    t=move(track,t,to);
                }else{
                    t=transfer(track,t,s,to);
                }
                ready=Math.max(ready,t+6);
            }
            contactStart[s]=ready;
            duration=ready+lengths[s]+10;
            for(int i=0;i<count;i++){
                var track=tracks.get(i);
                var route=assigned.get(i);
                if(route!=null)for(var step:route.values()){
                    track.put(ready+step.time,new Mark(workPose(step),phase(s),step.width,true));
                }
                var last=track.lastEntry().getValue();
                track.put(duration,new Mark(last.pose,last.phase,last.width,false));
            }
        }
        for(int id=0;id<tracks.size();id++){
            var track=tracks.get(id);
            var tail=track.lastEntry().getValue().pose;
            int t=duration;
            if(design.dock){
                t=move(track,t,new Pose(tail.x,-8,0,180));
            }else{
                t=move(track,t,tail.ground());
                double side=id<8?-1:1;
                if(tail.z>0){
                    double lane=14+side*(2+(id%6)*1.56);
                    t=drive(track,t,lane,tail.z);
                    t=drive(track,t,lane,41);
                }else{
                    t=drive(track,t,tail.x,-5);
                    t=drive(track,t,14+side*(21+id%2*2),-5);
                }
                var exit=track.lastEntry().getValue().pose;
                t=drive(track,t,exit.x,149);
            }
            lastDrive=Math.max(lastDrive,t);
        }
    }
    int clock(){return clock;}
    int total(){return duration;}
    int endOfTravel(){return lastDrive;}
    void render(double delay,Hangar.ConstructionView view){
        double now=clock+(stalled?0:Math.max(0,delay));
        for(int id=0;id<tracks.size();id++){
            var track=tracks.get(id);
            if(now>track.lastKey())continue;
            var lo=track.floorEntry((int)Math.floor(now));
            if(lo==null)lo=track.firstEntry();
            var hi=track.higherEntry(lo.getKey());
            if(hi==null)hi=lo;
            Mark a=lo.getValue(),b=hi.getValue();
            int span=hi.getKey()-lo.getKey();
            double t=span==0?0:(now-lo.getKey())/span;
            boolean working=a.work&&b.work;
            double u=working?t:smooth(t);
            Pose point=a.pose.interpolate(b.pose,u);
            var current=now-lo.getKey()<hi.getKey()-now?a:b;
            int phase=current.phase;
            double beat=stalled||!current.work?0:smooth(1-Math.min(now-lo.getKey(),hi.getKey()-now)/4.5);
            double action=0;
            var first=a.work?lo:b.work?hi:null;
            if(first!=null){
                action=working?1:a.work?smooth((hi.getKey()-now)/Math.min(9,span)):smooth(1-(hi.getKey()-now)/Math.min(9,span));
                phase=first.getValue().phase;
                current=first.getValue();
            }
            float walk=(float)Math.min(1,Math.hypot(b.pose.x-a.pose.x,b.pose.z-a.pose.z)*5/Math.max(span,1));
            view.worker(phase,id,at(point.x,0,point.z),point.y,design.forward.toYRot()+(float)point.yaw,
                    current.width,(float)beat,design.dock,(float)action,walk);
        }
    }
    boolean tick(ServerLevel w,ServerPlayer p,Hangar h){
        List<Step> batch=jobs.getOrDefault(clock,List.of());
        int stage=stage();
        boolean wasPaused=stalled;stalled=false;
        Set<Integer> effects=new HashSet<>();
        while(index<batch.size()){
            Step step=batch.get(index);var pos=step.pos;
            if(!w.hasChunkAt(pos)){stalled=true;if(w.getGameTime()%60==0)Hangar.tell(p,"area");break;}
            BlockState current=w.getBlockState(pos);
            if(step.state.equals(current)){index++;continue;}
            boolean ground=stage==0&&(current.is(Blocks.GRASS_BLOCK)||current.is(Blocks.DIRT)||current.is(Blocks.STONE)
                    ||current.is(Blocks.SAND)||current.is(Blocks.GRAVEL));
            if(!w.getWorldBorder().isWithinBounds(pos)||!p.mayBuild()||!p.mayInteract(w,pos)
                    ||current.hasBlockEntity()||!current.canBeReplaced()&&!ground
                    ||!w.getEntities((Entity)null,new AABB(pos),e->e.isAlive()&&e.isPickable()&&!e.isSpectator()).isEmpty()
                    ||!w.setBlock(pos,step.state,3)){
                stalled=true;
                if(w.getGameTime()%30==0){
                    p.displayClientMessage(Component.translatable("sortie.obstacle",pos.toShortString()),true);
                    w.sendParticles(ParticleTypes.ANGRY_VILLAGER,pos.getX()+.5,pos.getY()+1,pos.getZ()+.5,4,.2,.2,.2,0);
                }
                break;
            }
            index++;
            if(effects.add(step.crew)){
                w.sendParticles(stage==0?ParticleTypes.CLOUD:ParticleTypes.ELECTRIC_SPARK,pos.getX()+.5,pos.getY()+.85,pos.getZ()+.5,3,.22,.16,.21,.027);
                if(effects.size()==1&&clock%3==0)w.playSound(null,pos,stage==0?SoundEvents.STONE_PLACE:SoundEvents.ANVIL_PLACE,SoundSource.BLOCKS,.32f,1.1f);
            }
        }
        if(!stalled){index=0;clock++;}
        if(!stalled||!wasPaused)h.setChanged();
        if(clock>=duration){design.configure(h);Hangar.tell(p,"built");return true;}
        if(stalled!=wasPaused||!stalled&&clock%4==0)h.sync();
        if(!stalled&&clock%20==0)p.displayClientMessage(Component.translatable("sortie.build."+stage(),percent()),true);
        return false;
    }
}

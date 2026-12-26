package com.kltyton.sortie.client;

import com.kltyton.sortie.hangar.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.*;

/** Standby uses local render models only. The server's berths and tow routes stay intact. */
final class ApronFormation {
    final List<Entity> flight;
    final Entity lead;
    final Vec3 center;
    final double span, depth, height, flank;
    final boolean distributed;

    private ApronFormation(List<Entity> aircraft,boolean distributed){
        flight=List.copyOf(aircraft);
        this.distributed=distributed;
        lead=flight.get(0);
        Vec3 x=GroundCrew.at(lead,1,0,0).subtract(lead.position());
        Vec3 z=GroundCrew.at(lead,0,0,1).subtract(lead.position());
        double left=0,right=0,low=0,high=0,tall=0;
        for(var v:flight){
            var spec=VehicleGeometry.profile(v);
            Vec3 p=v.position().subtract(lead.position());
            double w=spec.halfWidth(),d=spec.halfLength();
            if(distributed)w=d=Math.max(w,d);
            left=Math.min(left,p.dot(x)-w);
            right=Math.max(right,p.dot(x)+w);
            low=Math.min(low,p.dot(z)-d);
            high=Math.max(high,p.dot(z)+d);
            tall=Math.max(tall,spec.height()+Math.abs(p.y));
        }
        center=GroundCrew.at(lead,(left+right)*.5,0,(low+high)*.5);
        span=right-left;depth=high-low;height=tall;
        flank=left+right>0?-1:1;
        prepareRoll();
    }
    private static Vec3 end(BlockPos base,Berth b){
        return b.route.isEmpty()?b.at(base):Vec3.atBottomCenterOf(base.offset(b.route.get(b.route.size()-1)));
    }
    private final List<Vec3> stops=new ArrayList<>();
    private final List<Vec3> entries=new ArrayList<>();
    private int clock;
    private void prepareRoll(){
        for(Entity v:flight){
            Vec3 end=v.position(),from=end;
            for(double n=.5;n<=Math.min(3,VehicleGeometry.profile(v).halfLength()*.40+1);n+=.5){
                Vec3 a=GroundCrew.at(v,0,0,-n);
                if(!clear(v,a,v.getYRot()))break;
                from=a;
            }
            stops.add(end);entries.add(from);
            place(v,from,v.getYRot());
        }
    }
    private Vec3 sample(int index,double time){
        double u=Math.max(0,Math.min(1,(time-index*5)/57.));
        return entries.get(index).lerp(stops.get(index),u*(2-u));
    }
    void advance(int frame){
        clock=frame;
        if(frame>104)return;
        for(int i=0;i<flight.size();i++){
            Entity v=flight.get(i);
            Vec3 now=sample(i,frame);
            TowMotion.preview(v,now.distanceTo(entries.get(i)),now.distanceTo(sample(i,frame-1)));
            v.setPos(now);
        }
    }
    void interpolate(float partial){
        if(clock>104)return;
        double time=Math.max(0,clock-1+partial);
        for(int i=0;i<flight.size();i++){
            Entity v=flight.get(i);
            v.setPos(sample(i,time));
            double u=Math.max(0,Math.min(1,(time-23-i*6)/59.));
            Canopy.apron(v,(float)(1-u*u*(3-2*u)));
        }
    }
    Vec3 mark(int i,double x,double y,double z){
        Entity v=flight.get(i);
        return GroundCrew.at(v,x,y,z).add(stops.get(i).subtract(v.position()));
    }
    static ApronFormation arrange(BlockPos base,Berth[] bays,Entity[] selected){
        if(selected[0]==null)return null;
        var members=new ArrayList<Entity>();
        var destinations=new ArrayList<Vec3>();
        for(int i=0;i<selected.length;i++)if(selected[i]!=null){
            members.add(selected[i]);destinations.add(end(base,bays[i]));
        }

        Entity lead=selected[0];
        // The outer taxi strip of a multi-lane airfield is long enough to
        // park a flight broadside. Keep two elements with a service aisle
        // between them. Never rotate the server's actual departure berths.
        if(members.size()>1&&members.stream().allMatch(v->Vehicles.kind(v).equals("AIRPLANE"))){
            var line=flightLine(base,bays,members);
            if(line!=null)return line;
        }
        Vec3 exit=destinations.get(0);
        double apron=Math.min(4.35,exit.distanceTo(lead.position())*.14);
        Vec3 origin=exit.add(new Vec3(0,0,-apron).yRot((float)Math.toRadians(-lead.getYRot())));
        // Keep the noses in a shallow echelon. Try either side of the lead before
        // falling back to the actual separate land/water exits of a custom base.
        for(int side:new int[]{-1,1}){
            var row=new ArrayList<Vec3>();
            double offset=0,previous=0;
            var first=VehicleGeometry.profile(lead);
            for(var v:members){
                var spec=VehicleGeometry.profile(v);
                if(!row.isEmpty())offset+=previous+spec.halfWidth()+(row.size()==2?4.1:2.7);
                previous=spec.halfWidth();
                double stagger=Math.min(apron,row.size()*1.26);
                Vec3 point=origin.add(new Vec3(side*offset,0,(first.halfLength()-spec.halfLength())*.65+stagger)
                        .yRot((float)Math.toRadians(-lead.getYRot())));
                if(!clear(v,point,lead.getYRot()))break;
                row.add(point);
            }
            if(row.size()==members.size()){
                for(int i=0;i<members.size();i++)place(members.get(i),row.get(i),lead.getYRot());
                return new ApronFormation(members,false);
            }
        }
        var reserved=new ArrayList<AABB>();
        for(int i=0;i<members.size();i++){
            var v=members.get(i);
            var dest=destinations.get(i);
            AABB box=VehicleGeometry.bounds(v,dest);
            if(!clear(v,dest,v.getYRot())||reserved.stream().anyMatch(box::intersects)){
                dest=v.position();box=VehicleGeometry.bounds(v,dest);
            }
            reserved.add(box);
            place(v,dest,v.getYRot());
        }
        return new ApronFormation(members,true);
    }
    private static ApronFormation flightLine(BlockPos base,Berth[] bays,List<Entity> members){
        var lead=members.get(0);
        Vec3 axis=GroundCrew.at(lead,1,0,0).subtract(lead.position());
        Vec3 forward=GroundCrew.at(lead,0,0,1).subtract(lead.position());
        // Find the outermost parallel strip on the port side in local space.
        Berth strip=null;
        double separation=26;
        for(var bay:bays)if(bay!=null&&bay.facing==bays[0].facing&&!bay.route.isEmpty()){
            double distance=lead.position().subtract(bay.at(base)).dot(axis);
            if(distance>separation){strip=bay;separation=distance;}
        }
        if(strip==null)return null;
        double[] stations=new double[members.size()];
        for(int i=1;i<stations.length;i++){
            double gap=i==2?3.45:1.12;
            stations[i]=stations[i-1]+VehicleGeometry.profile(members.get(i-1)).halfWidth()
                    +VehicleGeometry.profile(members.get(i)).halfWidth()+gap;
        }
        Vec3 exit=end(base,strip);
        double run=exit.subtract(strip.at(base)).dot(forward);
        if(run<18||stations[stations.length-1]>run+17.5)return null;
        var first=VehicleGeometry.profile(lead);
        float yaw=lead.getYRot()+90;
        var last=VehicleGeometry.profile(members.get(members.size()-1));
        // Centre the entire span over the apron. The reference point of a
        // long jet is aft of its canopy, not at the main landing wheels.
        double start=Math.max(1.6,(run+15-stations[stations.length-1]+first.halfWidth()-last.halfWidth())*.5);
        Vec3 anchor=exit.add(axis.scale(first.halfLength()*.18)).subtract(forward.scale(start));
        List<Vec3> positions=new ArrayList<>();
        for(int i=0;i<members.size();i++){
            Entity v=members.get(i);
            var spec=VehicleGeometry.profile(v);
            // Align the forward wheels and noses by length, allowing a slight
            // setback between partners instead of lining up entity origins.
            double nose=(first.halfLength()-spec.halfLength())*.95+(i%2)*.61+i*.53;
            Vec3 point=anchor.subtract(forward.scale(stations[i])).subtract(axis.scale(nose));
            if(!clear(v,point,yaw))return null;
            for(double dz:new double[]{-.25,.52}){
                var floor=BlockPos.containing(point.subtract(axis.scale(dz*spec.halfLength())).add(0,-.1,0));
                if(v.level().getBlockState(floor).getCollisionShape(v.level(),floor).isEmpty())return null;
            }
            positions.add(point);
        }
        for(int i=0;i<members.size();i++)place(members.get(i),positions.get(i),yaw);
        return new ApronFormation(members,false);
    }
    private static boolean clear(Entity v,Vec3 point,float yaw){
        float saved=v.getYRot();
        try{
            v.setYRot(yaw);
            return VehicleGeometry.displaySpace(v,point);
        }finally{v.setYRot(saved);}
    }
    private static void place(Entity v,Vec3 pos,float yaw){
        Vehicles.park(v,pos,yaw);
    }
    Vec3 at(double x,double y,double z){
        return center.add(new Vec3(x*flank,y,z).yRot((float)Math.toRadians(-lead.getYRot())));
    }
}

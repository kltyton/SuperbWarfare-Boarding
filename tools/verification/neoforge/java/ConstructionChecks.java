package com.kltyton.sortie.hangar;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.phys.Vec3;
import net.minecraft.gametest.framework.*;
import net.neoforged.neoforge.gametest.*;
@GameTestHolder("sortie")
@PrefixGameTestTemplate(false)
public class ConstructionChecks {
 @GameTest(template="pad") public static void continuousCrew(GameTestHelper h) {
    for(Direction dir: Direction.Plane.HORIZONTAL)for(boolean dock:new boolean[]{false,true}){
        var plan=new Airfield(BlockPos.ZERO,dir,dock);
        if(!dock)for(int z:new int[]{0,36})for(int u=-17;u<=17;u++)for(int y=0;y<9;y++){
            boolean wall=plan.plan.containsKey(plan.at(14+u,y,z));
            h.assertTrue(wall==(Math.abs(u)>=13),"portal "+dir+" at "+u+","+y+","+z);
        }
        var mesh=new SitePlan(dir,dock);
        double area=0;
        for(var face:mesh.faces){
            var xy=face.xyz();if(xy[1]!=.035f)continue;
            area+=Math.abs((xy[6]-xy[0])*(xy[8]-xy[2]));
        }
        long expected=plan.plan.keySet().stream().filter(pos->pos.getY()==-1).count();
        h.assertTrue(area==expected&&area>0,"projection area "+area+" expected "+expected);
        Construction job=new Construction(plan);
        var last=new Vec3[dock?9:16];
        int[] pass=new int[6];
        Arrays.fill(pass,-1);
        double[] worst={0,0,0};
        for(int i=0;i<job.total();i++){
            var n=job.save();n.putInt("time",i);job.update(n);
            if(pass[job.stage()]<0)pass[job.stage()]=i;
            var count=new HashSet<Integer>();
            int at=i;
            job.render(0,(s,id,p,y,yaw,width,beat,pier,work,speed)->{
                if(!count.add(id))throw new IllegalArgumentException("Duplicate id");
                var q=p.add(0,y,0);
                if(last[id]!=null){
                    double hop=last[id].distanceTo(q);
                    if(hop>worst[0]){worst[0]=hop;worst[1]=at;worst[2]=id;}
                }
                last[id]=q;
            });
            h.assertTrue(count.size()==last.length,"missing crew");
        }
        System.out.println("Route check "+dir+" pier="+dock+" phases="+Arrays.toString(pass)+" duration="+job.total()+" maxDelta/tick="+Arrays.toString(worst));
        h.assertTrue(worst[0]<.52,"jump "+Arrays.toString(worst));
    }
    h.succeed();
 }
}

package com.kltyton.sortie.hangar;
import net.neoforged.neoforge.gametest.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.core.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.server.level.TicketType;
import net.minecraft.nbt.*;
import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import org.ywzj.vehicle.entity.vehicle.AbstractVehicle;
import net.minecraft.world.level.block.Blocks;
import com.kltyton.sortie.Sortie;
@GameTestHolder("sortie")
@PrefixGameTestTemplate(false)
public class EscortDriveChecks {
    private static final TicketType<ChunkPos> ROAD=TicketType.create("sortie_test_road",(a,b)->Long.compare(a.toLong(),b.toLong()),340);
    private static Entity make(GameTestHelper h,String id,BlockPos base,int x,int z) {
        var n=new CompoundTag();
        n.putString("EntityType",id);
        n.putBoolean("Limitless",id.startsWith("ywzj_vehicle:"));
        var v=Vehicles.create(h.getLevel(),n,base,new Berth(new BlockPos(x,0,z),Direction.SOUTH));
        if(v instanceof AbstractVehicle lv)lv.setEnergy(lv.energyInfo.energyCapacity);
        else if(v instanceof VehicleEntity sw)sw.setEnergy(sw.getMaxEnergy());
        return v;
    }
    @GameTest(template="pad",timeoutTicks=315)
    public static void convoy(GameTestHelper h){
        var world=h.getLevel();
        var marker=h.absolutePos(BlockPos.ZERO);
        var base=new BlockPos(marker.getX(),world.getMaxBuildHeight()-40,marker.getZ());
        // Random GameTest origins can put a lane outside the pad's ticking
        // chunks. Keep the whole road live, including the first vehicle tick.
        var chunks=ChunkPos.rangeClosed(new ChunkPos(base.offset(-14,0,-6)),new ChunkPos(base.offset(15,0,115))).toList();
        for(var pos:chunks)world.getChunkSource().addRegionTicket(ROAD,pos,2,pos);
        for(int z=-6;z<116;z++)for(int x=-14;x<16;x++)world.setBlock(base.offset(x,-1,z),Blocks.STONE.defaultBlockState(),2);
        int x=-9;
        for(String id:new String[]{"ywzj_vehicle:hiace","superbwarfare:sodayo_pick_up"}){
            var v=make(h,id,base,x,0);
            var captain=make(h,id,base,x+5,17);
            h.assertTrue(world.addFreshEntity(v),"spawn "+id);
            var pilot=new WingPilot(Sortie.PILOT.get(),world);
            h.runAfterDelay(20,()->{
                h.assertTrue(v.tickCount>=2,id+" road not ticking at mount "+v.tickCount);
                pilot.moveTo(v.getX(),v.getY(),v.getZ(),v.getYRot(),0);
                h.assertTrue(world.addFreshEntity(pilot)&&pilot.startRiding(v,true),"mount "+id);
            });
            var path=new EscortPath(v,1);
            var start=captain.position();
            var origin=v.position();
            var last=new double[]{origin.z,0,0,0,0,0};
            for(int i=1;i<=275;i++){
                int t=i;
                h.runAfterDelay(t+20,()->{
                    if(t<=106)captain.setPos(start.x,start.y,start.z+t*.78);
                    path.outOfFormation(captain);
                    path.follow(captain,null,false);
                    double delta=v.getZ()-last[0];
                    last[0]=v.getZ();last[1]=Math.max(last[1],Math.abs(delta));
                    if(t==106)last[2]=v.getZ()-origin.z;
                    if(t==175){last[3]=v.getX();last[4]=v.getZ();}
                    if(t>175)last[5]=Math.max(last[5],Math.hypot(v.getX()-last[3],v.getZ()-last[4]));
                    if(t==106||t==275)System.out.println("FOLLOW "+id+" t="+t+" dx="+(v.getX()-origin.x)+" dz="+(v.getZ()-origin.z)+" gap="+captain.distanceTo(v)+" maxStep="+last[1]+" drift="+last[5]+" ticks="+v.tickCount);
                    if(t==275){
                        h.assertTrue(pilot.isAlive()&&pilot.getVehicle()==v,id+" lost pilot");
                        h.assertTrue(last[1]<2.6,id+" rejoin during normal drive "+last[1]);
                        h.assertTrue(last[2]>73,id+" moving follow "+last[2]);
                        h.assertTrue(last[5]<.15,id+" circling parked leader "+last[5]);
                        h.assertTrue(captain.distanceTo(v)<16,id+" not caught up "+captain.distanceTo(v));
                        pilot.discard();v.discard();captain.discard();
                    }
                });
            }
            x+=16;
        }
        h.runAfterDelay(298,()->{
            for(var pos:chunks)world.getChunkSource().removeRegionTicket(ROAD,pos,2,pos);
            h.succeed();
        });
    }
}

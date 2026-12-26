package com.kltyton.sortie.hangar;

import com.mojang.authlib.GameProfile;
import net.minecraft.gametest.framework.*;
import net.minecraft.core.*;
import net.minecraft.world.entity.*;
import net.minecraftforge.gametest.*;
import net.minecraftforge.common.util.FakePlayerFactory;
import java.util.UUID;

@GameTestHolder("sortie")
@PrefixGameTestTemplate(false)
public class DepartureChecks {
    // Forge places its test templates below the terrain surface. Give the
    // isolated test lanes their own clear volume, independent of world seed.
    private static void clearLane(GameTestHelper h,BlockPos base){
        for(int x=-3;x<=9;x++)for(int z=-2;z<=9;z++)for(int y=0;y<4;y++)
            h.getLevel().setBlock(base.offset(x,y,z),net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(),2);
    }
    @GameTest(template="pad",timeoutTicks=205)
    public static void emptyVehiclesFollowSeparateRoutes(GameTestHelper h){
        var w=h.getLevel();
        var base=h.absolutePos(BlockPos.ZERO).above(26);
        clearLane(h,base);
        for(int x=-3;x<=9;x++)for(int z=-2;z<=9;z++)
            w.setBlockAndUpdate(base.offset(x,-1,z),net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        var clerk=FakePlayerFactory.get(w,new GameProfile(UUID.randomUUID(),"ReliefDriver"));
        Entity[] cars=new Entity[2];
        for(int i=0;i<2;i++){
            var bay=new Berth(new BlockPos(i*6,0,0),Direction.SOUTH);
            bay.route.add(bay.offset.south(6-i));
            var car=EntityType.byString("superbwarfare:wheel_chair").orElseThrow().create(w);
            Vehicles.park(car,bay.at(base),0);
            h.assertTrue(VehicleGeometry.clear(car,bay,base,true),"route "+i);
            h.assertTrue(w.addFreshEntity(car),"spawn "+i);
            Departure.start(car,base,bay,i+1,null);
            cars[i]=car;
        }
        clerk.moveTo(cars[0].position());
        h.assertTrue(!clerk.startRiding(cars[0],true),"boarded a moving vehicle");
        h.assertTrue(!Vehicles.safe(cars[0]),"packed during tow");
        h.runAfterDelay(75,()->{
            h.assertTrue(cars[0].getZ()>base.getZ()+.8,"first vehicle did not leave");
            h.assertTrue(Math.abs(cars[1].getZ()-base.getZ()-.5)<.05,"second vehicle started too early");
        });
        h.runAfterDelay(175,()->{
            for(int i=0;i<2;i++){
                var car=cars[i];
                h.assertTrue(car.getPassengers().isEmpty()&&!Departure.towing(car),"vehicle still reserved "+i);
                h.assertTrue(Math.abs(car.getZ()-(base.getZ()+6.5-i))<.09,"missed stop "+i+" "+car.position());
                h.assertTrue(car.getDeltaMovement().horizontalDistanceSqr()<.0001,"still rolling "+i);
            }
            clerk.moveTo(cars[1].position());
            h.assertTrue(clerk.startRiding(cars[1],true)&&Departure.driving(cars[1],clerk),"could not board after release");
            clerk.stopRiding();
            for(var car:cars)car.discard();
            h.succeed();
        });
    }
    @GameTest(template="pad")
    public static void retiredOrdersAndRouteObstacles(GameTestHelper h){
        var w=h.getLevel();
        var base=h.absolutePos(BlockPos.ZERO).above(44);
        clearLane(h,base);
        var car=EntityType.byString("superbwarfare:wheel_chair").orElseThrow().create(w);
        var bay=new Berth(BlockPos.ZERO,Direction.SOUTH);
        bay.route.add(BlockPos.ZERO.south(6));
        Vehicles.park(car,bay.at(base),0);
        var stone=net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
        for(int i=0;i<=6;i++)w.setBlockAndUpdate(base.south(i).below(),stone);
        h.assertTrue(VehicleGeometry.clear(car,bay,base,true),"flat path");
        w.setBlockAndUpdate(base.south(3),stone);
        h.assertTrue(!VehicleGeometry.clear(car,bay,base,true),"obstacle skipped");
        w.removeBlock(base.south(3),false);w.removeBlock(base.south(4).below(),false);
        h.assertTrue(!VehicleGeometry.clear(car,bay,base,true),"floor gap skipped");
        car.getPersistentData().put("SortieOrders",new net.minecraft.nbt.CompoundTag());
        Departure.track(car);
        h.assertTrue(!car.getPersistentData().contains("SortieOrders")&&!Departure.towing(car),"retired orders survived");
        h.succeed();
    }
}

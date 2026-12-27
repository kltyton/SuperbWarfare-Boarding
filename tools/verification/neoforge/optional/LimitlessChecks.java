package com.kltyton.sortie.check;
import net.neoforged.neoforge.gametest.*;
import com.kltyton.sortie.*;
import com.kltyton.sortie.hangar.*;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.atsuishio.superbwarfare.item.container.ContainerBlockItem;
import net.minecraft.gametest.framework.*;
import net.minecraft.core.*;
import net.minecraft.world.item.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.nbt.*;
import java.util.*;
@GameTestHolder("sortie")
@PrefixGameTestTemplate(false)
public class LimitlessChecks {
 static Berth berth(){return new Berth(new BlockPos(1,1,1),Direction.SOUTH);}
 static VehicleEntity make(GameTestHelper h,String name){
   var type=EntityType.byString("superbwarfare:"+name).orElseThrow();
   return (VehicleEntity)type.create(h.getLevel());
 }
 @GameTest(template="pad") public static void limitlessRoundTrip(GameTestHelper h) {
    var w=h.getLevel();
    var item=net.minecraft.core.registries.BuiltInRegistries.ITEM.stream()
       .filter(i->i instanceof org.ywzj.vehicle.item.VehicleSpawnItem).findFirst().orElseThrow();
    var prints=Workshop.list(w).stream().filter(Workshop.Order::printing).toList();
    h.assertTrue(!prints.isEmpty(),"missing native print orders");
    for(var order:prints){
       var output=order.output();
       var id=net.minecraft.resources.ResourceLocation.tryParse(order.vehicle());
       var nativeStack=((org.ywzj.vehicle.item.VehicleSpawnItem)item).createInstance(id);
       h.assertTrue(output.getHoverName().equals(nativeStack.getHoverName()),"print name "+id+" / "+output.getHoverName());
       h.assertTrue(Vehicles.box(output).equals(Vehicles.box(nativeStack)),"print identity "+id);
    }
    System.out.println("Native print names and identities: "+prints.size());
    int count=0;
    for(String type:"ah64d ah_6 assault_boat atv_coyoto atv_mrzr4 bgm_71_tow cssa5 dump_truck hiace htf5980 j10c j36 lav150 lav_ad m1a2 motorcycle quadcopter rafale z10 ztl11 ztz99a".split(" ")){
       String key="ywzj_vehicle:"+type;
       var spawn=((org.ywzj.vehicle.item.VehicleSpawnItem)item).createInstance(Platform.id("ywzj_vehicle",type));
       var entity=Vehicles.create(w,Vehicles.box(spawn),h.absolutePos(BlockPos.ZERO),berth());
       h.assertTrue(entity!=null&&Vehicles.key(entity).equals(key),"spawn "+key);
       var v=(org.ywzj.vehicle.entity.vehicle.AbstractVehicle)entity;
       // Standby turns the parked flight across the runway. Test every
       // sub-tick because AbstractVehicle keeps separate rotation history.
       Vehicles.park(v,v.position(),90f);
       for(int frame=0;frame<=8;frame++){
           float angle=v.getViewYRot(frame/8f);
           h.assertTrue(Math.abs(angle-90f)<.001f,"preview yaw "+key+" frame "+frame+" / "+angle);
       }
       if(Vehicles.seats(entity)==0){System.out.println("Non-boardable "+key);continue;}
       h.assertTrue(Vehicles.safe(v),"unusable "+key+" hp "+v.getHealth());
       float max=v.getMaxHealth();v.setHealth(max*.55f);v.setEnergy(29);

       var saved=Vehicles.pack(v);
       h.assertTrue(saved.is(Sortie.CASE.get()),"case "+key);
       var loaded=Vehicles.create(w,Vehicles.box(saved),h.absolutePos(BlockPos.ZERO),berth());
       h.assertTrue(loaded!=null&&Vehicles.key(loaded).equals(key),"reload "+key);
       h.assertTrue(Vehicles.hp(loaded)==max*.55f&&Vehicles.maxHp(loaded)==max&&Vehicles.energy(loaded)==29,"meter "+key+" / "+Vehicles.hp(loaded)+" / "+Vehicles.maxHp(loaded)+" / "+Vehicles.energy(loaded));
       if(type.equals("j10c"))h.assertTrue(VehicleGeometry.profile(loaded).halfWidth()>3&&Vehicles.kind(loaded).equals("AIRPLANE"),"J10C frame");
       if(type.equals("assault_boat"))h.assertTrue(Vehicles.kind(loaded).equals("BOAT"),"boat type");
       count++;
    }
    System.out.println("Limitless round trips: "+count);h.assertTrue(count>=18,"vehicle coverage");h.succeed();
 }
}

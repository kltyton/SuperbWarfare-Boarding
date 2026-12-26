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
public class SortieChecks {
 static Berth berth(){return new Berth(new BlockPos(1,1,1),Direction.SOUTH);}
 static VehicleEntity make(GameTestHelper h,String name){
   var type=EntityType.byString("superbwarfare:"+name).orElseThrow();
   return (VehicleEntity)type.create(h.getLevel());
 }
 @GameTest(template="pad") public static void profiles(GameTestHelper h){
    int count=0;
    for(String key:VehicleGeometry.defaults().keySet()){
      var v=make(h,key);
      h.assertTrue(v!=null,key);
      var profile=VehicleGeometry.profile(v);
      h.assertTrue(profile.halfLength()>0&&profile.halfWidth()>0&&profile.height()>0,key);
      var item=ContainerBlockItem.createInstance(v);
      h.assertTrue(Vehicles.accepts(item,h.getLevel()),"rack rejected "+key);
      var clone=Vehicles.create(h.getLevel(),Vehicles.box(item),h.absolutePos(BlockPos.ZERO),berth());
      h.assertTrue(clone!=null&&clone.getType()==v.getType(),"container "+key);
      count++;
    }
    h.assertTrue(count==31,"types "+count);
    h.succeed();
 }
 @GameTest(template="pad") public static void saveAndRestore(GameTestHelper h){
    var center=new BlockPos(1,1,1);
    h.setBlock(center,Sortie.BLOCK.get());
    Terminal t=(Terminal)h.getBlockEntity(center);
    var v=make(h,"j_16");v.setHealth(27);v.setEnergy(153);
    if(!v.getItems().isEmpty())v.getItems().set(0,new ItemStack(Items.GOLD_INGOT,7));
    t.bays[0]=berth();
    h.assertTrue(t.store(v,0)&&v.isRemoved(),"park");
    var tag=t.snapshot(true);
    var shown=t.snapshot(false);
    h.assertTrue(!shown.contains("item0")&&!shown.getCompound("shown0").getCompound("Entity").contains("Inventory"),"private");
    var next=(VehicleEntity)Vehicles.create(h.getLevel(),tag.getCompound("item0"),t.getBlockPos(),t.bays[0]);
    h.assertTrue(next!=null&&next.getHealth()==27&&next.getEnergy()==153,"energy and hp");
    if(!next.getItems().isEmpty())h.assertTrue(next.getItems().get(0).getCount()==7,"cargo");
    var reloaded=new Terminal(t.getBlockPos(),t.getBlockState());reloaded.setLevel(h.getLevel());
    reloaded.loadWithComponents(t.saveWithFullMetadata(h.getLevel().registryAccess()),h.getLevel().registryAccess());
    h.assertTrue(reloaded.snapshot(true).getCompound("item0").equals(tag.getCompound("item0")),"reloaded");
    h.succeed();
 }
 @GameTest(template="pad") public static void customHangarSurvivesReload(GameTestHelper h){
    var center=new BlockPos(1,1,1);
    h.setBlock(center,Sortie.BLOCK.get());
    Terminal t=(Terminal)h.getBlockEntity(center);
    t.bays[1]=new Berth(new BlockPos(3,0,6),Direction.SOUTH);
    t.bays[1].route.add(new BlockPos(3,0,24));
    var saved=t.saveWithFullMetadata(h.getLevel().registryAccess());
    saved.putBoolean("manual",true);
    saved.putLong("cornerA",new BlockPos(7,16,15).asLong());
    saved.putLong("cornerB",new BlockPos(-5,0,1).asLong());
    var clone=new Terminal(t.getBlockPos(),t.getBlockState());
    clone.setLevel(h.getLevel());
    clone.loadWithComponents(saved,h.getLevel().registryAccess());
    var origin=t.getBlockPos();
    var bounds=clone.area();
    h.assertTrue(bounds.minX==origin.getX()-5 && bounds.maxZ==origin.getZ()+16 && bounds.getYsize()==17,"custom footprint");
    h.assertTrue(clone.snapshot(false).getBoolean("manual"),"manual intake reset");
    h.assertTrue(clone.bays[1].route.equals(t.bays[1].route),"external exit lost");
    h.succeed();
 }
 @GameTest(template="pad") public static void dryDock(GameTestHelper h){
    var b=berth();var c=h.absolutePos(BlockPos.ZERO);
    h.setBlock(new BlockPos(1,0,1),Blocks.STONE);
    h.assertTrue(!VehicleGeometry.clear(make(h,"tiny_speedboat"),b,c,false),"boat on land");
    h.assertTrue(!VehicleGeometry.clear(make(h,"wheel_chair"),b,c,true),"missing exit");
    var w=make(h,"wheel_chair");w.setLocked(true);
    h.assertTrue(!Vehicles.safe(w),"locked");
    h.succeed();
 }
 @GameTest(template="pad") public static void previewDoesNotChangeVehicle(GameTestHelper h){
    var v=make(h,"j_16");
    v.setHealth(37);v.setEnergy(211);
    var data=Vehicles.box(ContainerBlockItem.createInstance(v));
    var original=data.copy();
    var base=h.absolutePos(BlockPos.ZERO);
    Set<UUID> copies=new HashSet<>();
    for(int i=0;i<6;i++){
       var view=Vehicles.create(h.getLevel(),data,base,berth());
       h.assertTrue(view!=null&&view.getTags().stream().noneMatch(k->k.startsWith("sortie.sp.")),"armed preview");
       h.assertTrue(copies.add(view.getUUID()),"copied crate reused a world UUID");
       h.assertTrue(data.equals(original),"changed stored vehicle");
    }
    h.assertTrue(Vehicles.hp(v)==37&&Vehicles.energy(v)==211,"changed vehicle");
    h.succeed();
 }
 }

package com.kltyton.sortie.hangar;

import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.Arrays;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.crafting.Ingredient;
import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.*;
import net.minecraft.core.*;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.*;
import net.minecraftforge.gametest.*;
import net.minecraftforge.common.util.FakePlayerFactory;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import com.kltyton.sortie.Platform;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.inventory.TransientCraftingContainer;
import com.kltyton.sortie.Sortie;
import com.kltyton.sortie.Terminal;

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
        var van=AccessCourse.find("ywzj_vehicle:hiace");
        var origin=new Vec3(-13.5,-59.99,18.5);
        var raw=new Vec3(-13,-60.099,20);
        var seat=van.seatAnchor(origin,raw);
        var foot=new Vec3(-11.92,-60,19.82);
        for(boolean exit:new boolean[]{false,true})for(int i=0;i<=120;i++){
            var pos=van.point(origin,seat,foot,new Vec3(1,0,0),exit,i/120.);
            h.assertTrue(pos.y>=foot.y-.001,"Hiace root below pavement at "+i+" exit="+exit);
        }
        h.assertTrue(van.seatAnchor(origin,raw.add(0,1,0)).equals(raw.add(0,1,0)),"raised seat offset");
        var w=h.getLevel();
        // Outside the test template the QA world can retain a vehicle from
        // a cancelled run. Use a dedicated, dry deck and clean only its two
        // test lanes before putting the new vehicles on them.
        var base=h.absolutePos(BlockPos.ZERO).atY(w.getMaxBuildHeight()-24);
        var lanes=new net.minecraft.world.phys.AABB(base).inflate(3,1,3).expandTowards(6,2,6);
        for(var leftover:w.getEntities((Entity)null,lanes,Vehicles::isVehicle)){
            if(Vehicles.key(leftover).equals("superbwarfare:wheel_chair"))leftover.discard();
        }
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
    public static void routeObstacles(GameTestHelper h){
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
        h.succeed();
    }

    @GameTest(template="pad")
    public static void markedPilotOnly(GameTestHelper h){
        var w=h.getLevel();
        var base=h.absolutePos(BlockPos.ZERO).above(55);
        var captain=FakePlayerFactory.get(w,new GameProfile(UUID.randomUUID(),"WingCaptain"));
        var other=FakePlayerFactory.get(w,new GameProfile(UUID.randomUUID(),"OtherDriver"));
        var car=EntityType.byString("superbwarfare:wheel_chair").orElseThrow().create(w);
        var lead=UUID.randomUUID();
        Vehicles.park(car,base.getCenter(),0);
        captain.moveTo(car.position());
        other.moveTo(car.position());
        h.assertTrue(w.addFreshEntity(car),"vehicle spawn");
        Squadron.assign(car,captain.getUUID(),lead,1,CrewAssignment.NONE);
        h.assertTrue(!Squadron.assigned(car)&&!Departure.protectedSeat(car,other,true),"idle seat was locked");
        var spec=new CrewAssignment(true,true,2,"  Viper  ","minecraft:iron_helmet");
        var decoded=CrewAssignment.read(spec.write());
        h.assertTrue(spec.equals(decoded)&&decoded.call(1).equals("Viper"),"crew load");
        Squadron.assign(car,captain.getUUID(),lead,1,decoded);
        h.assertTrue(Departure.protectedSeat(car,other,true)&&!other.startRiding(car,true),"AI seat stolen");
        other.setShiftKeyDown(true);
        h.assertTrue(!Squadron.takeover(other,car)&&Squadron.assigned(car),"unauthorized takeover");
        var wing=Squadron.flight(car);
        h.assertTrue(wing!=null&&wing.deploy()&&wing.pilot.getVehicle()==car,"AI did not mount");
        h.assertTrue(!wing.held(),"stale order in hangar assignment");
        var enemy=EntityType.HUSK.create(w);
        enemy.moveTo(car.position().add(53,0,0));
        h.assertTrue(wing.priority(enemy,captain)==2,"did not detect nearby hostile");
        wing.setHold(true);
        h.assertTrue(wing.priority(enemy,captain)==0&&wing.held(),"continued attacking on hold");
        wing.setHold(false);
        captain.setLastHurtMob(enemy);
        h.assertTrue(wing.priority(enemy,captain)==5,"no focus fire");
        enemy.setTarget(captain);
        h.assertTrue(wing.priority(enemy,captain)>=6,"no cover");
        h.assertTrue(wing.priority(other,captain)==0,"friendly target");
        Squadron.damaged(captain,enemy);
        h.assertTrue(wing.priority(enemy,captain)==7,"threat must override focus");
        wing.target=enemy;wing.recall=9;
        wing.setHold(true);
        h.assertTrue(wing.target==null&&wing.recall==0&&wing.threat==null,"hold retained combat state");
        wing.setHold(false);
        Squadron.damaged(enemy,captain);
        h.assertTrue(wing.focus==enemy&&wing.retarget,"assist did not reacquire captain's target");
        Squadron.cancel(car);
        h.assertTrue(!Squadron.assigned(car)&&!car.isVehicle()&&other.startRiding(car,true),"release did not clear seat");
        other.stopRiding();car.discard();enemy.discard();h.succeed();
    }
    @GameTest(template="pad")
    public static void workshopAllocation(GameTestHelper h){
        var flexible=new Workshop.Material(Ingredient.of(Items.IRON_INGOT,Items.COPPER_INGOT),4);
        var exact=new Workshop.Material(Ingredient.of(Items.IRON_INGOT),2);
        var bag=List.of(new ItemStack(Items.IRON_INGOT,3),new ItemStack(Items.COPPER_INGOT,3),new ItemStack(Items.DIAMOND));
        for(var bill:List.of(List.of(flexible,exact),List.of(exact,flexible))){
            int[] debit=Workshop.allocateMaterials(bag,bill);
            h.assertTrue(Arrays.equals(debit,new int[]{3,3,0}),"tag allocation "+Arrays.toString(debit));
            h.assertTrue(Workshop.allocateMaterials(bag.subList(0,1),bill)==null,"charged one stack twice");
        }
        h.assertTrue(bag.get(0).getCount()==3&&bag.get(1).getCount()==3,"mutating material preview");
        h.succeed();
    }
    private static ItemStack craft(ServerPlayer player,Item... pattern){
        var level=player.level();
        var grid=new TransientCraftingContainer(player.inventoryMenu,3,3);
        for(int n=0;n<pattern.length;n++)grid.setItem(n,new ItemStack(pattern[n]));
        var recipe=level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING,grid,level).orElseThrow();
        return recipe.assemble(grid,level.registryAccess());
    }

    @GameTest(template="pad")
    public static void survivalWorkshop(GameTestHelper h){
        var w=h.getLevel();
        var p=FakePlayerFactory.get(w,new GameProfile(UUID.randomUUID(),"HangarBuilder"));
        p.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        h.assertTrue(!p.isCreative()&&p.mayBuild(),"survival permissions");
        var book=w.getServer().getAdvancements();
        for(String entry:List.of("redstone/control_center","building/hangar_kit")){
            h.assertTrue(book.getAdvancement(Platform.id("sortie","recipes/"+entry))!=null,"missing recipe unlock "+entry);
        }
        Item i=Items.IRON_INGOT,r=Items.REDSTONE;
        ItemStack console=ItemStack.EMPTY;
        for(Item glass:List.of(Items.GLASS,Items.GLASS_PANE)){
            console=craft(p,i,glass,i,r,Items.CHEST,r,i,i,i);
            h.assertTrue(console.is(Sortie.CENTER.get())&&console.getCount()==1,"control center recipe "+glass);
        }
        ItemStack kit=ItemStack.EMPTY;
        for(Item stone:List.of(Items.STONE,Items.STONE_BRICKS)){
            kit=craft(p,i,i,i,stone,console.getItem(),stone,stone,stone,stone);
            h.assertTrue(kit.is(Sortie.KIT.get())&&kit.getCount()==1,"kit recipe "+stone);
        }
        // The kit validates every block of its footprint, even before confirmation.
        var origin=h.absolutePos(new BlockPos(3,2,3)).atY(w.getMaxBuildHeight()-33);
        var plan=new Airfield(origin,Direction.SOUTH,false);
        for(var pos:plan.plan.keySet())w.getChunkAt(pos);
        var ground=origin.below();
        var support=w.getBlockState(ground);
        var hit=new BlockHitResult(Vec3.atCenterOf(ground).add(0,.5,0),Direction.UP,ground,false);
        p.moveTo(origin.getX()+.5,origin.getY(),origin.getZ()-2,0,0);
        w.setBlockAndUpdate(ground,Blocks.STONE.defaultBlockState());
        try{
            p.setItemInHand(InteractionHand.MAIN_HAND,console);
            var use=new UseOnContext(p,InteractionHand.MAIN_HAND,hit);
            h.assertTrue(console.useOn(use).consumesAction()&&console.isEmpty(),"place and consume console");
            h.assertTrue(w.getBlockEntity(origin) instanceof Hangar desk&&desk.bays[0]!=null&&desk.outline,"manual desk setup");
            w.removeBlock(origin,false);
            p.setItemInHand(InteractionHand.MAIN_HAND,kit);
            use=new UseOnContext(p,InteractionHand.MAIN_HAND,hit);
            h.assertTrue(kit.useOn(use).consumesAction()&&kit.getCount()==1&&w.isEmptyBlock(plan.desk),"preview must not consume");
            h.assertTrue(kit.useOn(use).consumesAction()&&kit.isEmpty(),"confirmed kit must consume once");
            h.assertTrue(w.getBlockEntity(plan.desk) instanceof Hangar desk&&desk.snapshot(false).contains("build"),"missing build job");
        }finally{
            w.removeBlock(plan.desk,false);
            w.removeBlock(origin,false);
            w.setBlockAndUpdate(ground,support);
        }
        h.succeed();
    }

    @GameTest(template="pad")
    public static void doorTracksAndLayout(GameTestHelper h){
        var base=h.absolutePos(new BlockPos(8,2,8));
        for(var face:Direction.Plane.HORIZONTAL){
            var layout=new BayLayout(new BlockPos(-13,-2,14),face,33,17,37);
            var wire=layout.action(base,908,0);
            h.assertTrue(BayLayout.validWire(wire)&&BayLayout.decode(wire).equals(layout)&&layout.fits(),"layout encoding "+face);
            var box=layout.box(base);
            h.assertTrue(box.getYsize()==17&&box.getXsize()*box.getZsize()==33*37,"layout dimensions");
            h.assertTrue(layout.berth().route.get(0).equals(layout.offset().relative(face,22)),"exit direction");
            h.assertTrue(!new BayLayout(BlockPos.ZERO,face,32,11,37).fits(),"even width");
            h.assertTrue(!new BayLayout(new BlockPos(0,0,63),face,31,15,37).fits(),"invalid bounds");
            h.assertTrue(!BayLayout.validWire(new Action(base,908,Action.LAYOUT,0,wire.b()|1<<24,wire.c())),"invalid position bits");
            h.assertTrue(!BayLayout.validWire(new Action(base,908,Action.LAYOUT,0,wire.b(),wire.c()|1<<26)),"invalid dimension bits");
        }
        for(int track=0;track<HangarDoors.TRACKS;track++){
            double prev=HangarDoors.innerEdge(track,0);
            h.assertTrue(HangarDoors.railDepth(track)-.087>.5,"jamb penetration");
            if(track>0){
                h.assertTrue(HangarDoors.railDepth(track)-HangarDoors.railDepth(track-1)>.174,"overlapping mouldings");
                h.assertTrue(HangarDoors.innerEdge(track-1,0)+HangarDoors.width(track-1)>prev,"unsealed panel");
            }
            for(int n=1;n<=560;n++){
                double t=n/560.;
                double slide=t*t*(3-2*t);
                double x=HangarDoors.innerEdge(track,slide);
                h.assertTrue(HangarDoors.STOP<HangarDoors.railDepth(0)-.080,"jamb stop scrapes first rail");
                if(track==HangarDoors.TRACKS-1){
                    h.assertTrue(HangarDoors.returnEdge(0)>HangarDoors.JAMB&&
                            HangarDoors.tip(track,0)<HangarDoors.JAMB+1,"no contact between return and jamb");
                }else{
                    h.assertTrue(HangarDoors.tip(track,slide)<HangarDoors.returnEdge(slide),"return strikes nested leaf");
                    h.assertTrue(HangarDoors.tip(track,slide)-HangarDoors.SEAL>
                            HangarDoors.innerEdge(track+1,slide),"wiper misses next panel");
                }
                h.assertTrue(x>=prev&&x-prev<.035,"discontinuous panel movement");
                prev=x;
            }
            h.assertTrue(prev>12.50&&prev+HangarDoors.width(track)<16.45,"clear opening and jamb pocket");
        }
        h.succeed();
    }

    @GameTest(template="pad")
    public static void dispatchTransaction(GameTestHelper h){
        int[] slots={53,1,-1,0};
        var pilot=new CrewAssignment(true,true,2,"Echo 02","minecraft:diamond_helmet");
        CrewAssignment[] pilots={pilot,pilot,pilot,CrewAssignment.NONE};
        var plan=DispatchPlan.of(slots,pilots,true);
        var convoy=DispatchPlan.of(slots,pilots,false);
        slots[1]=8;
        h.assertTrue(!plan.get(0).pilot().enabled()&&!plan.get(2).pilot().enabled(),"invalid flight crew");
        h.assertTrue(plan.get(1).slot()==1&&plan.get(1).pilot().helmet().equals("minecraft:diamond_helmet"),"draft overwritten");
        h.assertTrue(convoy.positions().stream().noneMatch(row->row.pilot().enabled()),"crew assigned to empty tow");
        var base=h.absolutePos(BlockPos.ZERO);
        for(var packet:List.of(new Action(base,99,Action.SAVE,0,0,0,plan),new Action(base,100,Action.LAUNCH,0,0,0,convoy),
                Action.request(base,101,Action.ASSEMBLE,"ywzj_vehicle:example"),Action.request(base,102,Action.TRACK,"disc"))){
            var buf=new FriendlyByteBuf(Unpooled.buffer());
            try{
                packet.encode(buf);
                h.assertTrue(Action.decode(buf).equals(packet)&&buf.readableBytes()==0,"action codec "+packet.op());
            }finally{buf.release();}
        }
        boolean rejected=false;
        try{new Action(base,99,Action.SAVE,0,0,0);}catch(IllegalArgumentException ex){rejected=true;}
        h.assertTrue(rejected,"empty save payload accepted");
        h.succeed();
    }
    @GameTest(template="pad")
    public static void terminalStorage(GameTestHelper h){
        var w=h.getLevel();
        var pos=new BlockPos(1,1,1);
        h.setBlock(pos,Sortie.BLOCK.get());
        var t=(Terminal)h.getBlockEntity(pos);
        var p=FakePlayerFactory.get(w,new GameProfile(UUID.randomUUID(),"DeckUser"));
        p.moveTo(t.getBlockPos().getCenter());
        t.setup(p,Direction.SOUTH);
        var inv=p.getInventory();
        inv.clearContent();
        var rack=((Hangar)t).menu(1,inv,false);
        var deck=((Hangar)t).menu(2,inv,true);
        var disc=new ItemStack(Items.MUSIC_DISC_CAT);
        var stone=new ItemStack(Items.STONE,12);
        inv.setItem(0,stone);inv.setItem(9,disc);
        h.assertTrue(rack.slots.size()==90&&deck.slots.size()==37,"menu layouts");
        h.assertTrue(rack.quickMoveStack(p,54).isEmpty()&&inv.getItem(9)==disc,"CD moved into a vehicle slot");
        rack.clicked(1,0,ClickType.SWAP,p);
        h.assertTrue(rack.getSlot(1).getItem().isEmpty()&&inv.getItem(0).getCount()==12,"number key bypass");
        rack.setCarried(stone.copy());
        rack.clicked(2,0,ClickType.PICKUP,p);
        h.assertTrue(!rack.getSlot(2).hasItem()&&rack.getCarried().getCount()==12,"mouse bypass");
        rack.clicked(-999,0,ClickType.QUICK_CRAFT,p);
        rack.clicked(3,1,ClickType.QUICK_CRAFT,p);
        rack.clicked(4,1,ClickType.QUICK_CRAFT,p);
        rack.clicked(-999,2,ClickType.QUICK_CRAFT,p);
        h.assertTrue(!rack.getSlot(3).hasItem()&&!rack.getSlot(4).hasItem()&&rack.getCarried().getCount()==12,"drag bypass");
        rack.setCarried(ItemStack.EMPTY);
        rack.getSlot(0).set(stone.copy());
        h.assertTrue(!rack.getSlot(0).hasItem(),"direct write bypass");
        var chassis=EntityType.byString("superbwarfare:wheel_chair").orElseThrow().create(w);
        var item=Vehicles.pack(chassis);
        var boxType=item.getItem();
        inv.setItem(10,item);
        h.assertTrue(!deck.getSlot(0).mayPlace(item)&&!deck.getSlot(0).mayPlace(stone),"jukebox filter");
        h.assertTrue(!rack.quickMoveStack(p,55).isEmpty()&&rack.getSlot(0).hasItem()&&inv.getItem(10).isEmpty(),"vehicle insertion");
        h.assertTrue(!deck.quickMoveStack(p,1).isEmpty()&&deck.getSlot(0).getItem().is(Items.MUSIC_DISC_CAT)&&inv.getItem(9).isEmpty(),"disc insertion");
        var second=new Terminal(t.getBlockPos(),t.getBlockState());second.setLevel(w);
        second.load(t.saveWithFullMetadata());
        var next=((Hangar)second).menu(3,inv,true);
        h.assertTrue(next.getSlot(0).getItem().is(Items.MUSIC_DISC_CAT)&&second.snapshot(true).contains("item0"),"independent reload");
        h.assertTrue(!second.snapshot(false).contains("Items")&&!second.snapshot(false).contains("turntable"),"disc leaked");
        h.assertTrue(second.snapshot(false).contains("playback"),"nearby disc cue missing");
        h.assertTrue(!deck.quickMoveStack(p,0).isEmpty()&&!deck.getSlot(0).hasItem()&&rack.getSlot(0).hasItem(),"disc removal");
        h.assertTrue(!rack.quickMoveStack(p,0).isEmpty()&&!rack.getSlot(0).hasItem(),"vehicle removal");
        h.assertTrue(inv.countItem(Items.MUSIC_DISC_CAT)==1&&inv.countItem(boxType)==1&&inv.countItem(Items.STONE)==12,"inventory conservation");
        h.succeed();
    }
}

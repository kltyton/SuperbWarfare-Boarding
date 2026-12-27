package com.kltyton.sortie.hangar;

import com.kltyton.sortie.*;
import com.kltyton.sortie.hangar.VehicleGeometry;
import java.lang.ref.WeakReference;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;

public abstract class Hangar extends BlockEntity {
    private record Marker(WeakReference<Hangar> source, long revision, int bay, int op, long expiry, BlockPos first) {
        Hangar hangar(){return source.get();}
        boolean valid(ServerPlayer p) {
            Hangar hangar=hangar();
            return hangar!=null && p.isAlive() && !p.isSpectator() && p.level()==hangar.level
                    && p.level().getGameTime()<=expiry && !hangar.isRemoved()
                    && p.level().hasChunkAt(hangar.worldPosition) && hangar.revision==revision
                    && hangar.pending==null && hangar.work==null && hangar.manager(p)
                    && p.getMainHandItem().is(Items.STICK);
        }
    }
    private static final Map<ServerPlayer,Marker> MARKERS = new WeakHashMap<>();
    private BlockPos cornerA, cornerB;
    private boolean manual;
    private String track="";
    private final NonNullList<ItemStack> broadcast=NonNullList.withSize(1,ItemStack.EMPTY);
    public String track(){return track;}
    private CompoundTag playback;
    public ItemStack disc(){
        if(playback!=null&&level!=null){
            Platform.load(playback,broadcast,level);
            playback=null;
        }
        return broadcast.get(0);
    }
    private void setTrack(String next){
        if(next.equals(track))return;
        track=next;
        setChanged();
        // Changing the jukebox must not invalidate a vehicle draft.
        level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),2);
    }

    public AABB area(){
        if(cornerA!=null && cornerB!=null)
            return new AABB(worldPosition.offset(cornerA)).minmax(new AABB(worldPosition.offset(cornerB)));
        Direction forward=getBlockState().getValue(TerminalBlock.FACE).getOpposite();
        Direction lateral=forward.getClockWise();
        BlockPos start=doors.installed()
                ?worldPosition.relative(forward,-doors.inset()).relative(lateral,14)
                :worldPosition.relative(forward,-2);
        return new AABB(start.relative(lateral,-17)).minmax(new AABB(start.relative(lateral,17).relative(forward,36).above(16)));
    }
    private boolean inArea(BlockPos pos){return cornerA==null || area().contains(Vec3.atCenterOf(pos));}

    public static final Set<Hangar> VISIBLE = Collections.newSetFromMap(new WeakHashMap<>());
    public final Berth[] bays = new Berth[4];
    private final CrewAssignment[] crew={CrewAssignment.NONE,CrewAssignment.NONE,CrewAssignment.NONE,CrewAssignment.NONE};
    private void select(int bay,int slot){
        if(slots[bay]!=slot)crew[bay]=CrewAssignment.NONE;
        slots[bay]=slot;
    }
    public final int[] slots = {-1,-1,-1,-1};
    public final CompoundTag[] publicBoxes = new CompoundTag[4];
    public final HangarDoors doors=new HangarDoors(this);
    public long revision;
    private UUID owner, pilot, pending;
    private long deadline;
    private boolean awaitFirstTick;
    private final UUID[] staging=new UUID[4];
    private boolean sortie;
    private int access;
    public boolean outline;
    private CompoundTag deferred, deferredDisc;
    private Construction work;
    public int workStage=-1;
    private Construction previewWork;
    private long workTime;
    private boolean leaving;
    private double lastSample;
    @FunctionalInterface public interface ConstructionView {
        void worker(int stage,int crew,Vec3 base,double lift,float yaw,int width,float contact,boolean pier,float work,float speed);
    }
    public void showWork(float partial,ConstructionView view){
        if(previewWork==null||level==null)return;
        double elapsed=level.getGameTime()-workTime+partial;
        if(leaving){
            if(elapsed>previewWork.endOfTravel()-previewWork.total()){
                leaving=false;previewWork=null;return;
            }
            previewWork.render(previewWork.total()-previewWork.clock()+elapsed,view);
        }else{
            // Avoid rewinding a rig when two server updates arrive on neighbouring frames.
            lastSample=Math.max(lastSample,previewWork.clock()+Math.min(4,elapsed));
            previewWork.render(lastSample-previewWork.clock(),view);
        }
    }
    void startWork(Airfield plan){outline=false;work=new Construction(plan);sync();}
    private final NonNullList<ItemStack> items = NonNullList.withSize(54, ItemStack.EMPTY);
    private final NonNullList<ItemStack> record=NonNullList.withSize(1,ItemStack.EMPTY);
    private final NonNullList<ItemStack> product=NonNullList.withSize(1,ItemStack.EMPTY);
    private final NonNullList<ItemStack> inputs=NonNullList.withSize(36,ItemStack.EMPTY);
    private int reserved=-1,remaining,printDuration,deliverySlot=-1;
    private long jobId,deliveredAt;
    private Berth station;
    private CompoundTag deferredInputs;
    private Workshop.Display assembly;
    public Workshop.Display assembly(){return assembly;}
    private boolean presenting(){
        return deliverySlot>=0&&level!=null&&level.getGameTime()-deliveredAt<Workshop.REVEAL_TICKS;
    }
    private void showAssembly(CompoundTag n){
        if(level==null||station==null||reserved<0&&!presenting())return;
        var output=reserved>=0?product.get(0):items.get(deliverySlot);
        if(output.isEmpty())return;
        var info=new CompoundTag();
        info.putLong("id",jobId);
        info.putInt("duration",printDuration);
        info.putBoolean("delivered",reserved<0);
        info.putLong("finish",reserved<0?deliveredAt:level.getGameTime()+remaining);
        info.put("station",station.write());
        info.put("vehicle",Vehicles.display(Vehicles.box(output)));
        n.put("assembly",info);
    }
    private CompoundTag deferredProduct;
    private int freeSlot(){
        for(int i=0;i<items.size();i++)if(i!=reserved&&items.get(i).isEmpty())return i;
        return -1;
    }
    private void assemble(ServerPlayer p,String key){
        if(reserved>=0){tell(p,"printing");return;}
        int space=freeSlot();
        if(space==-1){tell(p,"full");return;}
        var order=Workshop.find(level,key);
        if(order==null){tell(p,"recipeGone");return;}
        int[] bill=order.allocate(p);
        if(bill==null){tell(p,"materialsMissing");return;}
        if(bays[0]==null||slots[0]!=-1){tell(p,"blocked");return;}
        var sample=Vehicles.create(level,Vehicles.box(order.output()),worldPosition,bays[0]);
        if(sample==null){tell(p,"recipeGone");return;}
        // The fabrication stand can support a dry hull. Seaworthiness is checked at launch.
        var envelope=VehicleGeometry.bounds(sample,sample.position());
        if(!level.noCollision(null,envelope.deflate(.06))||
                !level.getEntities((Entity)null,envelope,Vehicles::isVehicle).isEmpty()){
            tell(p,"blocked");return;
        }
        var bag=p.getInventory();
        inputs.clear();
        for(int i=0;i<bill.length;i++)if(bill[i]>0)inputs.set(i,bag.removeItem(i,bill[i]));
        bag.setChanged();p.containerMenu.broadcastChanges();
        deliverySlot=-1;
        station=Berth.read(bays[0].write());
        jobId=revision+1;
        reserved=space;remaining=printDuration=order.ticks();product.set(0,order.output());
        sync();open(p);tell(p,"printStart");
    }
    private void printTick(){
        if(reserved<0||product.get(0).isEmpty())return;
        if(remaining>0){remaining--;setChanged();}
        if(remaining>0)return;
        int space=items.get(reserved).isEmpty()?reserved:freeSlot();
        if(space<0)return;
        items.set(space,product.set(0,ItemStack.EMPTY));
        inputs.clear();
        reserved=-1;deliverySlot=space;deliveredAt=level.getGameTime();
        sync();
    }
    private final Container chest=new Rack(items,false), turntable=new Rack(record,true);
    private final class Rack implements Container {
        private final NonNullList<ItemStack> contents;
        private final boolean disc;
        Rack(NonNullList<ItemStack> contents,boolean disc){this.contents=contents;this.disc=disc;}
        public int getContainerSize(){return contents.size();}
        public boolean isEmpty(){return contents.stream().allMatch(ItemStack::isEmpty);}
        public ItemStack getItem(int i){return contents.get(i);}
        public boolean canPlaceItem(int i,ItemStack s){
            return (disc||i!=reserved)&&i>=0&&i<contents.size()&&pending==null&&work==null&&(disc?Discs.accepts(s):Vehicles.accepts(s,level));
        }
        private void updated(int i){if(disc){
            track=contents.get(0).isEmpty()?"off":"disc";
            sync();
        }else changed(i);}
        public int getMaxStackSize(){return 1;}
        public void setItem(int i,ItemStack s){
            if(!s.isEmpty()&&(s.getCount()!=1||!canPlaceItem(i,s)))return;
            contents.set(i,s);
            updated(i);
        }
        public ItemStack removeItem(int i,int amount){
            ItemStack out=ContainerHelper.removeItem(contents,i,amount);
            if(!out.isEmpty())updated(i);
            return out;
        }
        public ItemStack removeItemNoUpdate(int i){
            ItemStack old=contents.set(i,ItemStack.EMPTY);
            if(!old.isEmpty())updated(i);
            return old;
        }
        public void setChanged(){Hangar.this.setChanged();}
        public boolean stillValid(Player p){return pending==null&&work==null&&valid(p)&&permitted(p);}
        public void clearContent(){for(int i=0;i<contents.size();i++)removeItemNoUpdate(i);}
    }
    TerminalMenu menu(int id,net.minecraft.world.entity.player.Inventory inv,boolean disc){
        init();
        return new TerminalMenu(id,inv,disc?turntable:chest,disc,this);
    }
    void settings(ServerPlayer p){open(p,true);}
    protected Hangar(BlockPos pos,BlockState state){super(Sortie.TYPE.get(),pos,state);}
    public void setup(LivingEntity placer, Direction direction) {
        owner=placer.getUUID();outline=true;
        bays[0]=new Berth(BlockPos.ZERO.relative(direction,6),direction);
        bays[0].route.add(BlockPos.ZERO.relative(direction,18));
        sync();
    }
    Player builder(){return owner==null?null:level.getPlayerByUUID(owner);}
    private boolean manager(Player p){return p.getUUID().equals(owner)||p.hasPermissions(2);}
    private boolean permitted(Player p){
        return manager(p)||access==2||access==1&&owner!=null&&p.getTeam()!=null
                &&p.getTeam()==level.getScoreboard().getPlayersTeam(ownerName());
    }
    private String ownerName(){
        var profile=level.getServer().getProfileCache().get(owner);
        return profile.map(com.mojang.authlib.GameProfile::getName).orElse("");
    }
    private boolean valid(Player p){
        return level==p.level()&&!isRemoved()&&p.isAlive()&&!p.isSpectator()&&p.distanceToSqr(Vec3.atCenterOf(worldPosition))<64;
    }
    public static void tell(Player p,String reason){
        p.displayClientMessage(Component.translatable("sortie."+reason),true);
        if(p instanceof ServerPlayer sp){
            CompoundTag info=new CompoundTag(); info.putString("notice",reason); Network.reply(sp,info);
        }
    }
    private void changed(int slot) {
        if(slot==deliverySlot)deliverySlot=-1;
        for(int i=0;i<4;i++)if(slots[i]==slot) select(i,-1);
        sync();
    }
    public void sync(){
        revision++;
        setChanged();
        if(level!=null&&!level.isClientSide) level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),2);
    }
    public void use(ServerPlayer p){
        init();
        if(!valid(p)||!permitted(p)){tell(p,"denied");return;}
        if(work!=null){p.displayClientMessage(Component.translatable("sortie.build."+work.stage(),work.percent()),true);return;}
        if(pending!=null){tell(p,"busy");return;}
        if(p.isShiftKeyDown()){
            p.openMenu(new SimpleMenuProvider((id,inv,user)->menu(id,inv,false),Component.translatable("block.sortie.control_center")));
            return;
        }
        MARKERS.remove(p);
        if(track.isEmpty())setTrack("default");
        // A stick opens the editor without first consuming a nearby vehicle.
        if(reserved<0&&!manual&&!p.getMainHandItem().is(Items.STICK))
            for(int i=0;i<4;i++) if(slots[i]<0&&bays[i]!=null&&inArea(worldPosition.offset(bays[i].offset))) park(p,i);
        // Picking a saved formation back up releases its display. A disconnect,
        // Escape or a failed edit cannot leave an uncommitted vehicle occupying a bay.
        var draft=snapshot(true);
        if(Arrays.stream(slots).anyMatch(slot->slot>=0)){
            disband();
            sync();
            draft.putLong("rev",revision);
        }
        draft.putBoolean("manage",manager(p));
        draft.putInt("access",access);
        Network.reply(p,draft);
    }
    private void disband(){
        Arrays.fill(slots,-1);
        Arrays.fill(crew,CrewAssignment.NONE);
    }
    private void open(ServerPlayer p){open(p,false);}
    private void open(ServerPlayer p,boolean settings){
        CompoundTag n=snapshot(true);
        if(settings)n.putBoolean("settings",true);
        n.putBoolean("manage",manager(p)); n.putInt("access",access);
        Network.reply(p,n);
    }
    private void park(ServerPlayer p,int bay) {
        Vec3 point=bays[bay].at(worldPosition);
        List<Entity> candidates=level.getEntities((Entity)null,AABB.ofSize(point,8,6,8),
                v->Vehicles.isVehicle(v)&&inArea(v.blockPosition())&&v.distanceToSqr(point)<9 && !v.getPersistentData().contains("SortiePending"));
        if(candidates.isEmpty())return;
        if(candidates.size()!=1){tell(p,"multiple");return;}
        var v=candidates.get(0);
        if(!Vehicles.safe(v)||v.getDeltaMovement().horizontalDistanceSqr()>.005||!p.mayInteract(level,v.blockPosition())){tell(p,"occupied");return;}
        if(!store(v,bay))tell(p,"full");
    }
    public boolean store(Entity v,int bay){
        return insert(v,bay,null,false);
    }
    private boolean insert(Entity v,int bay,Berth berth,boolean picked){
        if(pending!=null||reserved>=0||!Vehicles.safe(v))return false;
        int free=freeSlot();
        if(free<0)return false;
        ItemStack stack=Vehicles.pack(v);
        var data=Vehicles.box(stack);
        if(!data.contains("Entity")||!data.contains("EntityType"))return false;
        items.set(free,stack);
        if(picked){
            bays[bay]=berth;
            manual=true;
        }
        if(bay>=0 && (picked||slots[bay]==-1))select(bay,free);
        v.discard();
        sync();
        return true;
    }
    public static boolean mark(ServerPlayer p,BlockPos hit,Direction face){
        Marker m=MARKERS.get(p);
        if(m==null || m.op()==Action.PICK || face==null)return false;
        MARKERS.remove(p);
        if(!m.valid(p)){tell(p,"stale");return true;}
        Hangar h=m.hangar();
        BlockPos target=hit.relative(face);
        BlockPos center=h.worldPosition;
        if(!target.closerThan(center,64)||!p.mayInteract(p.level(),target)||p.level().isOutsideBuildHeight(target)){
            tell(p,"denied");return true;
        }
        BlockPos offset=target.subtract(center);
        if(m.op()==Action.AREA){
            if(m.first()==null){
                MARKERS.put(p,new Marker(new WeakReference<>(h),m.revision(),m.bay(),m.op(),p.level().getGameTime()+2400,offset));
                tell(p,"secondCorner");return true;
            }
            BlockPos first=m.first();
            if(first.getX()==offset.getX()||first.getZ()==offset.getZ()){
                MARKERS.put(p,m);tell(p,"areaSmall");return true;
            }
            h.cornerA=first;
            h.cornerB=first.getY()==offset.getY()?offset.above(16):offset;
            h.outline=true;
            // Preserve all explicit parking and route data. Only re-center an
            // untouched, empty starter berth when the new site is elsewhere.
            Berth initial=h.bays[0];
            if(h.slots[0]<0&&initial!=null&&!h.inArea(center.offset(initial.offset))
                    &&initial.offset.equals(BlockPos.ZERO.relative(initial.facing,6))
                    &&initial.route.equals(List.of(BlockPos.ZERO.relative(initial.facing,18)))){
                AABB shell=h.area();
                BlockPos middle=BlockPos.containing(shell.getCenter().x,shell.minY,shell.getCenter().z);
                h.bays[0]=new Berth(middle.subtract(center),p.getDirection());
            }
        }else if(m.op()==Action.MARK){
            if(!h.inArea(target)){tell(p,"outside");return true;}
            h.bays[m.bay()]=new Berth(offset,p.getDirection());
        }else{
            Berth berth=h.bays[m.bay()];
            if(berth==null||berth.route.size()>=16){tell(p,"route");return true;}
            berth.route.add(offset);
        }
        h.sync();tell(p,"marked");
        return true;
    }
    private static void capture(ServerPlayer p,Action a){
        Marker m=MARKERS.remove(p);
        if(m==null || m.op()!=Action.PICK || !m.valid(p) || m.revision()!=a.version()
                || !m.hangar().worldPosition.equals(a.center())){tell(p,"stale");return;}
        Hangar h=m.hangar();
        Entity v=p.level().getEntity(a.c());
        if(!Vehicles.safe(v)||v.getDeltaMovement().lengthSqr()>.005){tell(p,"occupied");return;}
        Vec3 eye=p.getEyePosition(),end=p.pick(5,1,false).getLocation();
        AABB box=v.getBoundingBox().inflate(.15);
        if(!v.blockPosition().closerThan(h.worldPosition,64)||!p.mayInteract(p.level(),v.blockPosition())
                ||!box.contains(eye)&&box.clip(eye,end).isEmpty()){tell(p,"denied");return;}
        if(!h.inArea(v.blockPosition())){tell(p,"outside");return;}
        int bay=m.bay();
        Berth berth=h.bays[bay];
        if(berth==null)berth=new Berth(v.blockPosition().subtract(h.worldPosition),v.getDirection());
        if(!h.inArea(h.worldPosition.offset(berth.offset))){tell(p,"outside");return;}
        if(!VehicleGeometry.canStoreAt(v,berth,h.worldPosition)){tell(p,"blocked");return;}
        for(int i=0;i<h.bays.length;i++)if(i!=bay&&h.slots[i]>=0){
            Entity other=h.vehicle(h.slots[i],i);
            if(other!=null&&VehicleGeometry.parkedBounds(v,berth,h.worldPosition).intersects(bounds(other))){
                tell(p,"blocked");return;
            }
        }
        if(!h.insert(v,bay,berth,true)){tell(p,"full");return;}
        tell(p,"stored");
    }
    public static void handle(ServerPlayer p,Action a){
        if(p==null||!p.isAlive()||p.isSpectator())return;
        if(a.op()==Action.CAPTURE){capture(p,a);return;}
        if(a.op()==Action.ENTRY){EntryDrive.request(p,a);return;}
        if(a.op()==Action.ROSTER){Squadron.refresh(p);return;}
        if(a.op()==Action.ORDER){Squadron.toggle(p);return;}
        if(a.op()==Action.SKIP){Departure.skip(p);return;}
        if(!p.level().hasChunkAt(a.center())||!(p.level().getBlockEntity(a.center()) instanceof Hangar h))return;
        h.init();
        if(!h.permitted(p)){tell(p,"denied");return;}
        if(h.work!=null||h.pending!=null){tell(p,"busy");return;}
        if(a.op()==Action.BOARD){
            if(a.version()==h.revision&&a.a()>=0&&a.a()<4&&h.hit(p,a.a()))h.begin(p,a.a(),null);
            return;
        }
        if(!h.valid(p))return;
        if(a.op()==Action.REFRESH){
            var snapshot=h.snapshot(true);
            snapshot.putBoolean("refreshOnly",true);
            snapshot.putBoolean("manage",h.manager(p));snapshot.putInt("access",h.access);
            Network.reply(p,snapshot);return;
        }
        if(h.reserved>=0&&a.op()!=Action.DISC&&a.op()!=Action.TRACK){
            tell(p,"printing");return;
        }
        if(a.version()!=h.revision){
            tell(p,"stale");
            h.open(p);
            return;
        }
        int bay=a.a(), slot=a.b();
        if(bay<0||bay>=4)return;
        if(a.op()==Action.LAYOUT){
            if(!h.manager(p)||!BayLayout.validWire(a))return;
            var layout=BayLayout.decode(a);
            if(!layout.fits()){tell(p,"outside");return;}
            if(h.slots[bay]>=0&&(h.bays[bay]==null||!h.bays[bay].offset.equals(layout.offset())||h.bays[bay].facing!=layout.facing())){
                tell(p,"occupiedSite");return;
            }
            for(var point:List.of(layout.first(),layout.last(),layout.offset(),layout.berth().route.get(0))){
                BlockPos pos=h.worldPosition.offset(point);
                if(h.level.isOutsideBuildHeight(pos)||!h.level.getWorldBorder().isWithinBounds(pos)
                        ||!p.mayInteract(h.level,pos)){tell(p,"outside");return;}
            }
            var box=layout.box(h.worldPosition);
            for(int i=0;i<h.bays.length;i++)if(i!=bay&&h.slots[i]>=0&&h.bays[i]!=null
                    &&!box.contains(h.bays[i].at(h.worldPosition))){tell(p,"occupiedSite");return;}
            MARKERS.remove(p);
            h.cornerA=layout.first();h.cornerB=layout.last();h.outline=true;
            h.bays[bay]=layout.berth();h.sync();h.open(p);return;
        }
        if(slot< -1||slot>=54)return;
        switch(a.op()){
            case Action.TRACK -> {
                String key=a.key();
                if(key.matches("off|disc|random|[a-f0-9]{64}"))h.setTrack(key);
                return;
            }
            case Action.ASSEMBLE -> {h.assemble(p,a.key());return;}
            case Action.SAVE,Action.LAUNCH -> {
                if(!h.validPlan(p,a.plan()))return;
                h.deliverySlot=-1;
                if(a.op()==Action.LAUNCH){h.begin(p,0,a.plan());return;}
                h.applyPlan(a.plan());h.sync();
                var reply=new CompoundTag();
                reply.putLong("parkedAt",h.worldPosition.asLong());
                Network.reply(p,reply);return;
            }
            case Action.REPAIR -> {
                if(slot<0)return;
                var v=h.vehicle(slot,0);
                if(!Vehicles.superb(v)||!Superb.repair(p,v)){tell(p,"iron");return;}
                h.items.set(slot,Vehicles.pack(v));
            }
            case Action.MARK,Action.ROUTE,Action.AREA,Action.PICK -> {
                if(!h.manager(p))return;
                long expiry=p.level().getGameTime()+2400;
                MARKERS.put(p,new Marker(new WeakReference<>(h),h.revision,bay,a.op(),expiry,null));
                if(a.op()==Action.PICK){
                    CompoundTag pick=new CompoundTag();
                    pick.putLong("pickVehicle",h.worldPosition.asLong());pick.putLong("rev",h.revision);
                    pick.putLong("expiry",expiry);Network.reply(p,pick);
                }
                tell(p,a.op()==Action.AREA?"firstCorner":a.op()==Action.PICK?"aim":"mark");return;
            }
            case Action.INTAKE -> {
                if(!h.manager(p))return;
                h.manual=!h.manual;
            }
            case Action.RESET_AREA -> {
                if(!h.manager(p))return;
                h.cornerA=h.cornerB=null;
                h.outline=true;
            }
            case Action.CLEAR -> {
                if(!h.manager(p)||h.bays[bay]==null)return;
                h.bays[bay].route.clear();
            }
            case Action.OUTLINE -> {
                if(!h.manager(p))return;
                h.outline=!h.outline;
            }
            case Action.ACCESS -> {
                if(!h.manager(p))return;
                h.access=Math.floorMod(h.access+(a.c()<0?-1:1),3);
            }
            case Action.DISC -> {
                p.openMenu(new SimpleMenuProvider((id,inv,user)->h.menu(id,inv,true),Component.translatable("sortie.swapdisc")));
                return;
            }
            default -> {return;}
        }
        h.sync(); h.open(p);
    }
    private Entity vehicle(int slot,int bay){
        return slot<0?null:Vehicles.create(level,Vehicles.box(items.get(slot)),worldPosition,bays[bay]);
    }
    public static AABB bounds(Entity v){return VehicleGeometry.bounds(v,v.position()).inflate(.15);}
    private boolean hit(ServerPlayer p,int i){
        if(slots[i]<0 || !p.getMainHandItem().isEmpty())return false;
        var v=vehicle(slots[i],i);
        if(v==null)return false;
        Vec3 start=p.getEyePosition();
        Vec3 end=p.pick(5,1,false).getLocation();
        return bounds(v).contains(start)||bounds(v).clip(start,end).isPresent();
    }
    private void applyPlan(DispatchPlan plan){
        for(int i=0;i<4;i++){
            slots[i]=plan.get(i).slot();
            crew[i]=plan.get(i).pilot();
        }
    }
    private boolean validPlan(ServerPlayer p,DispatchPlan plan){
        var used=new HashSet<Integer>();
        var boxes=new ArrayList<AABB>();
        if(plan.get(0).slot()<0){tell(p,"route");return false;}
        for(int i=0;i<4;i++){
            var row=plan.get(i);
            int slot=row.slot();
            if(slot< -1||slot>=items.size()||(slot<0||i==0)&&row.pilot().enabled()){tell(p,"blocked");return false;}
            if(slot==-1)continue;
            if(!used.add(slot)){tell(p,"duplicate");return false;}
            if(bays[i]==null){tell(p,"route");return false;}
            if(items.get(slot).isEmpty()){tell(p,"stale");return false;}
            var v=vehicle(slot,i);
            if(v==null||!VehicleGeometry.clear(v,bays[i],worldPosition,false)){tell(p,"blocked");return false;}
            var box=bounds(v);
            if(boxes.stream().anyMatch(box::intersects)){tell(p,"blocked");return false;}
            boxes.add(box);
        }
        return true;
    }
    private void begin(ServerPlayer p,int bay,DispatchPlan draft){
        boolean launch=draft!=null;
        if((!launch&&slots[bay]<0)||p.isPassenger()||p.isShiftKeyDown()||!p.getMainHandItem().isEmpty()){tell(p,"emptyhand");return;}
        var units=new ArrayList<Entity>();
        var endpoints=new ArrayList<AABB>();
        var reserved=new HashSet<Integer>();
        Entity[] fleet=new Entity[4];
        for(int i=0;i<4;i++){
            int index=launch?draft.get(i).slot():slots[i];
            if(index<0||(!launch&&i!=bay))continue;
            if(!reserved.add(index)||bays[i]==null){tell(p,"duplicate");return;}
            var v=vehicle(index,i);
            if(v==null||!Vehicles.safe(v)||Vehicles.seats(v)<1||!VehicleGeometry.clear(v,bays[i],worldPosition,launch)
                    ||units.stream().anyMatch(u->bounds(u).intersects(bounds(v)))){tell(p,"blocked");return;}
            if(launch){
                var path=bays[i].route;
                var target=Vec3.atBottomCenterOf(worldPosition.offset(path.get(path.size()-1)));
                var end=VehicleGeometry.bounds(v,target).inflate(.15);
                if(endpoints.stream().anyMatch(end::intersects)){tell(p,"blocked");return;}
                endpoints.add(end);
            }
            units.add(v);fleet[i]=v;
        }
        if(launch)applyPlan(draft);
        var lead=fleet[bay];
        pendingBay=bay; pending=lead.getUUID(); pilot=p.getUUID(); sortie=launch; deadline=level.getGameTime()+400;
        // Spawn once, then commit the entire manifest only after the driver is seated.
        reserve(lead);
        lead.getPersistentData().putUUID("SortieBoarder",pilot);
        if(!level.addFreshEntity(lead)){cancel(lead);tell(p,"occupied");return;}
        awaitFirstTick=!Vehicles.superb(lead);
        if(launch)for(int i=1;i<4;i++){
            Entity extra=fleet[i];
            if(extra==null)continue;
            reserve(extra);
            if(!level.addFreshEntity(extra)){cancel(lead);tell(p,"occupied");return;}
            staging[i]=extra.getUUID();
        }
        sync();
        // Release the preview camera before AnimCue takes ownership of the approach.
        if(launch){var reply=new CompoundTag();reply.putLong("boarding",worldPosition.asLong());Network.reply(p,reply);}
        if(!awaitFirstTick&&!lead.interact(p,InteractionHand.MAIN_HAND).consumesAction()){cancel(lead);tell(p,"occupied");return;}
        checkMount();
    }
    private void reserve(Entity v){
        v.getPersistentData().putLong("SortiePending",worldPosition.asLong());
        v.setInvulnerable(true);
    }
    private static void unlock(Entity v){
        v.getPersistentData().remove("SortiePending");
        v.getPersistentData().remove("SortieBoarder");
        v.setInvulnerable(false);
    }
    private void cancel(Entity v){
        for(int i=1;i<4;i++)if(staging[i]!=null){
            Entity extra=((ServerLevel)level).getEntity(staging[i]);
            if(extra!=null&&extra.getPersistentData().contains("SortiePending"))extra.discard();
            staging[i]=null;
        }
        awaitFirstTick=false;
        if(sortie&&pilot!=null&&level.getPlayerByUUID(pilot) instanceof ServerPlayer sp){
            var reply=new CompoundTag();reply.putBoolean("depart",false);Network.reply(sp,reply);
        }
        if(v!=null&&v.getPersistentData().contains("SortiePending"))v.discard();
        if(sortie)disband();
        pending=pilot=null; sync();
    }
    private void checkMount(){
        var w=(ServerLevel)level;
        var v=w.getEntity(pending);
        if(!Vehicles.isVehicle(v)){
            if(level.getGameTime()>deadline)cancel(null);
            return;
        }
        var p=w.getPlayerByUUID(pilot);
        if(!(p instanceof ServerPlayer sp)||!p.isAlive()||!v.isAlive()||level.getGameTime()>deadline){cancel(v);return;}
        if(awaitFirstTick){
            if(v.tickCount<1)return;
            awaitFirstTick=false;
            if(p.isPassenger()||v.isVehicle()||!v.interact(sp,InteractionHand.MAIN_HAND).consumesAction()
                    ||v.getFirstPassenger()!=p&&!LimitlessBoarding.pending(v,p)){
                cancel(v);tell(p,"occupied");return;
            }
        }
        if(!Vehicles.superb(v)&&p.getVehicle()!=v&&!LimitlessBoarding.pending(v,p)){
            cancel(v);tell(sp,"occupied");return;
        }
        if(p.getVehicle()==v){
            if(!Departure.driving(v,p)||slots[pendingBay]<0){cancel(v);tell(sp,"occupied");return;}
            Entity[] batch=new Entity[4];
            batch[pendingBay]=v;
            if(sortie)for(int i=1;i<4;i++)if(slots[i]>=0){
                if(staging[i]==null){cancel(v);tell(sp,"blocked");return;}
                var extra=w.getEntity(staging[i]);
                if(extra==null||extra.tickCount<1)return;
                if(!extra.isAlive()||extra.isVehicle()||!extra.getPersistentData().contains("SortiePending")
                        ||Vehicles.wreck(extra)||Vehicles.hp(extra)<=0){
                    cancel(v);tell(sp,"blocked");return;
                }
                batch[i]=extra;
            }
            int order=0;
            for(int i=0;i<4;i++)if(batch[i]!=null){
                unlock(batch[i]);
                if(sortie&&i>0&&crew[i].enabled())Squadron.assign(batch[i],pilot,batch[0].getUUID(),i,crew[i]);
                if(sortie)Departure.start(batch[i],worldPosition,bays[i],order++,i==0?pilot:null);
                items.set(slots[i],ItemStack.EMPTY);
                select(i,-1);staging[i]=null;
            }
            pending=pilot=null;
            sync();
            CompoundTag reply=new CompoundTag();
            reply.putBoolean("depart",sortie);
            if(sortie)reply.merge(Squadron.remember(sp,batch));
            Network.reply(sp,reply);
        }
    }
    private int pendingBay;
    public void tick(){
        if(level.isClientSide){VISIBLE.add(this);return;}
        RampService.track(this);
        init();printTick();
        if(work!=null&&owner!=null&&level.getPlayerByUUID(owner) instanceof ServerPlayer p
                &&work.tick((ServerLevel)level,p,this)){work=null;sync();}
        if(work==null)doors.tick(pending!=null&&sortie||presenting()&&level.getGameTime()-deliveredAt>=12);
        if(pending!=null)checkMount();
    }
    public void breakOpen(){
        init();
        if(pending!=null) {
            checkMount();
            if(pending!=null)cancel(((ServerLevel)level).getEntity(pending));
        }
        for(ItemStack s:items)if(!s.isEmpty())Containers.dropItemStack(level,worldPosition.getX(),worldPosition.getY(),worldPosition.getZ(),s);
        if(!record.get(0).isEmpty())Containers.dropItemStack(level,worldPosition.getX(),worldPosition.getY(),worldPosition.getZ(),record.get(0));
        for(var input:inputs)if(!input.isEmpty())Containers.dropItemStack(level,worldPosition.getX(),worldPosition.getY(),worldPosition.getZ(),input);
        inputs.clear();product.clear();reserved=-1;items.clear();record.clear();
    }
    private void init(){
        if(deferred!=null&&level!=null){
            items.clear();record.clear();
            Platform.load(deferred,items,level);
            Platform.load(deferredDisc,record,level);
            product.clear();
            if(deferredProduct!=null)Platform.load(deferredProduct,product,level);
            inputs.clear();
            if(deferredInputs!=null)Platform.load(deferredInputs,inputs,level);
            deferredInputs=null;
            if(product.get(0).isEmpty())reserved=-1;
            deferredProduct=null;deferred=null;deferredDisc=null;
        }
    }
    private CompoundTag plan(){
        CompoundTag n=new CompoundTag();
        doors.write(n);
        n.putString("track",track);
        if(reserved>=0){
            n.putInt("printingSlot",reserved);
            n.putInt("printingLeft",remaining);
            if(level!=null)n.putLong("printingUntil",level.getGameTime()+remaining);
        }
        n.putBoolean("manual",manual);
        if(cornerA!=null&&cornerB!=null){
            n.putLong("cornerA",cornerA.asLong());n.putLong("cornerB",cornerB.asLong());
        }
        n.putBoolean("outline",outline);n.putLong("pos",worldPosition.asLong());n.putLong("rev",revision);n.putIntArray("slots",slots.clone());
        for(int i=1;i<4;i++)if(slots[i]>=0&&crew[i].enabled())n.put("pilot"+i,crew[i].write());
        for(int i=0;i<4;i++)if(bays[i]!=null)n.put("bay"+i,bays[i].write());
        return n;
    }
    public CompoundTag snapshot(boolean full){
        init();
        CompoundTag n=plan();
        n.putBoolean("view",true);
        showAssembly(n);
        if(work!=null){var job=work.save();job.putBoolean("paused",job.getBoolean("paused")||owner==null||level.getPlayerByUUID(owner)==null);n.put("build",job);}
        for(int i=0;i<4;i++) if(slots[i]>=0&&(pending==null||i!=pendingBay&&staging[i]==null))
            n.put("shown"+i,Vehicles.display(Vehicles.box(items.get(slots[i]))));
        if(full){
            for(int i=0;i<54;i++)if(!items.get(i).isEmpty())n.put("item"+i,Vehicles.box(items.get(i)));
        }
        if(full)Platform.save(n,record,level);
        else if((track.equals("disc")||track.equals("random"))&&!record.get(0).isEmpty()){
            var cue=new CompoundTag();
            var sound=NonNullList.withSize(1,ItemStack.EMPTY);
            sound.set(0,Discs.playback(record.get(0)));
            Platform.save(cue,sound,level);
            n.put("playback",cue);
        }
        return n;
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
    protected void write(CompoundTag n){
        init(); n.merge(plan());
        if(work!=null)n.put("construction",work.save());
        if(owner!=null)n.putUUID("owner",owner);
        n.putInt("access",access);
        if(pending!=null){
            n.putBoolean("awaitFirstTick",awaitFirstTick);
            for(int i=1;i<4;i++)if(staging[i]!=null)n.putUUID("staging"+i,staging[i]);
            n.putUUID("pending",pending);n.putUUID("pilot",pilot);n.putLong("until",deadline);n.putBoolean("team",sortie);n.putInt("reserved",pendingBay);}
        if(reserved>=0){
            var result=new CompoundTag();
            if(deferredProduct!=null)result=deferredProduct.copy();else Platform.save(result,product,level);
            n.put("printProduct",result);
            var parts=new CompoundTag();
            if(deferredInputs!=null)parts=deferredInputs.copy();else Platform.save(parts,inputs,level);
            n.put("printInputs",parts);
            if(station!=null)n.put("printStation",station.write());
            n.putInt("printDuration",printDuration);n.putLong("jobId",jobId);
        }
        if(deferred!=null){
            n.put("inventory",deferred.copy());n.put("turntable",deferredDisc.copy());
        }else{
            var inv=new CompoundTag();Platform.save(inv,items,level);n.put("inventory",inv);
            var disc=new CompoundTag();Platform.save(disc,record,level);n.put("turntable",disc);
        }
    }
    protected void read(CompoundTag n){
        doors.read(n);
        track=n.getString("track");
        manual=n.getBoolean("manual");
        cornerA=n.contains("cornerA")?BlockPos.of(n.getLong("cornerA")):null;
        cornerB=n.contains("cornerB")?BlockPos.of(n.getLong("cornerB")):null;
        revision=n.getLong("rev");outline=n.getBoolean("outline");
        int[] s=n.getIntArray("slots");
        for(int i=0;i<4;i++){
            slots[i]=s.length>i&&s[i]>=0&&s[i]<54?s[i]:-1;
            crew[i]=i>0&&slots[i]>=0?CrewAssignment.read(n.getCompound("pilot"+i)):CrewAssignment.NONE;
            bays[i]=n.contains("bay"+i)?Berth.read(n.getCompound("bay"+i)):null;
            publicBoxes[i]=n.getCompound("shown"+i);
        }
        if(n.getBoolean("view")){
            assembly=Workshop.Display.from(n);
            broadcast.clear();
            playback=n.contains("playback")?n.getCompound("playback"):null;
            if(n.contains("build")){
                var job=n.getCompound("build");
                if(previewWork==null||leaving){previewWork=Construction.read(job);lastSample=0;leaving=false;}
                else previewWork.update(job);
                workStage=previewWork.stage();
                workTime=level==null?0:level.getGameTime();
            }else{
                if(previewWork!=null&&!leaving){leaving=true;workTime=level==null?0:level.getGameTime();}
                workStage=-1;
            }
            return;
        }
        reserved=n.contains("printingSlot")?n.getInt("printingSlot"):-1;
        if(reserved<0||reserved>=items.size())reserved=-1;
        remaining=n.getInt("printingLeft");
        printDuration=Math.max(1,n.getInt("printDuration"));
        jobId=n.getLong("jobId");
        station=n.contains("printStation")?Berth.read(n.getCompound("printStation")):null;
        deliverySlot=-1;
        deferredInputs=n.getCompound("printInputs");
        deferredProduct=n.getCompound("printProduct");
        work=n.contains("construction")?Construction.read(n.getCompound("construction")):null;
        if(n.hasUUID("owner"))owner=n.getUUID("owner");
        access=n.getInt("access");
        if(n.hasUUID("pending")){
            awaitFirstTick=n.getBoolean("awaitFirstTick");
            for(int i=1;i<4;i++)if(n.hasUUID("staging"+i))staging[i]=n.getUUID("staging"+i);
            pending=n.getUUID("pending");pilot=n.getUUID("pilot");deadline=n.getLong("until");sortie=n.getBoolean("team");pendingBay=n.getInt("reserved");
        }
        deferred=n.getCompound("inventory");deferredDisc=n.getCompound("turntable");init();
    }
}

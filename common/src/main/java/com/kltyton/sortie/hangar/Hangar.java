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
import net.minecraft.world.inventory.ChestMenu;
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

    public AABB area(){
        if(cornerA!=null && cornerB!=null)
            return new AABB(worldPosition.offset(cornerA)).minmax(new AABB(worldPosition.offset(cornerB)));
        Direction forward=getBlockState().getValue(TerminalBlock.FACE).getOpposite();
        BlockPos start=worldPosition.relative(forward,-2);
        Direction lateral=forward.getClockWise();
        return new AABB(start.relative(lateral,-17)).minmax(new AABB(start.relative(lateral,17).relative(forward,36).above(16)));
    }
    private boolean inArea(BlockPos pos){return cornerA==null || area().contains(Vec3.atCenterOf(pos));}

    public static final Set<Hangar> VISIBLE = Collections.newSetFromMap(new WeakHashMap<>());
    public final Berth[] bays = new Berth[4];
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
    private CompoundTag deferred;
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
    private final NonNullList<ItemStack> items = NonNullList.withSize(55, ItemStack.EMPTY);
    private final Container chest = new Container() {
        public int getContainerSize(){return 54;}
        public boolean isEmpty(){return items.subList(0,54).stream().allMatch(ItemStack::isEmpty);}
        public ItemStack getItem(int i){return items.get(i);}
        public boolean canPlaceItem(int i,ItemStack s){return pending==null && !Vehicles.box(s).isEmpty();}
        public int getMaxStackSize(){return 1;}
        public void setItem(int i, ItemStack s){items.set(i,s); changed(i);}
        public ItemStack removeItem(int i,int amount){
            ItemStack out=ContainerHelper.removeItem(items,i,amount);
            if(!out.isEmpty()) changed(i);
            return out;
        }
        public ItemStack removeItemNoUpdate(int i){ItemStack s=items.set(i,ItemStack.EMPTY); changed(i); return s;}
        public void setChanged(){
            for(int i=0;i<4;i++) if(slots[i]>=0 && items.get(slots[i]).isEmpty()) slots[i]=-1;
            sync();
        }
        public boolean stillValid(Player p){return pending==null && valid(p) && permitted(p);}
        public void clearContent(){for(int i=0;i<54;i++) items.set(i,ItemStack.EMPTY);setChanged();}
    };
    protected Hangar(BlockPos pos,BlockState state){super(Sortie.TYPE.get(),pos,state);}
    public void setup(LivingEntity placer, Direction direction) {
        owner=placer.getUUID();outline=true;
        bays[0]=new Berth(BlockPos.ZERO.relative(direction,6),direction);
        bays[0].route.add(BlockPos.ZERO.relative(direction,18));
        sync();
    }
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
        for(int i=0;i<4;i++)if(slots[i]==slot) slots[i]=-1;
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
            p.openMenu(new SimpleMenuProvider((id,inv,user)->ChestMenu.sixRows(id,inv,chest),Component.translatable("block.sortie.control_center")));
            return;
        }
        MARKERS.remove(p);
        // A stick opens the editor without first consuming a nearby vehicle.
        if(!manual&&!p.getMainHandItem().is(Items.STICK))
            for(int i=0;i<4;i++) if(slots[i]<0&&bays[i]!=null&&inArea(worldPosition.offset(bays[i].offset))) park(p,i);
        open(p);
    }
    private void open(ServerPlayer p){
        CompoundTag n=snapshot(true);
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
        if(pending!=null||!Vehicles.safe(v))return false;
        int free=items.subList(0,54).indexOf(ItemStack.EMPTY);
        if(free<0)return false;
        ItemStack stack=Vehicles.pack(v);
        var data=Vehicles.box(stack);
        if(!data.contains("Entity")||!data.contains("EntityType"))return false;
        items.set(free,stack);
        if(picked){
            bays[bay]=berth;
            manual=true;
        }
        if(bay>=0 && (picked||slots[bay]==-1))slots[bay]=free;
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
        if(a.op()==Action.SKIP){Departure.skip(p);return;}
        if(!p.level().hasChunkAt(a.center())||!(p.level().getBlockEntity(a.center()) instanceof Hangar h))return;
        h.init();
        if(!h.permitted(p)){tell(p,"denied");return;}
        if(h.work!=null||h.pending!=null){tell(p,"busy");return;}
        if(a.op()==Action.BOARD){
            if(a.version()==h.revision&&a.a()>=0&&a.a()<4&&h.hit(p,a.a()))h.begin(p,a.a(),false);
            return;
        }
        if(!h.valid(p))return;
        if(a.version()!=h.revision){tell(p,"stale");h.open(p);return;}
        int bay=a.a(), slot=a.b();
        if(bay<0||bay>=4||slot< -1||slot>=54)return;
        switch(a.op()){
            case Action.SELECT -> {
                if(slot>=0){
                    if(h.bays[bay]==null){tell(p,"route");return;}
                    for(int i=0;i<4;i++)if(i!=bay&&h.slots[i]==slot){tell(p,"duplicate");return;}
                    var vehicle=h.vehicle(slot,bay);
                    if(vehicle==null || !VehicleGeometry.clear(vehicle,h.bays[bay],h.worldPosition,false)){tell(p,"blocked");return;}
                }
                h.slots[bay]=slot;
            }
            case Action.SOLO -> Arrays.fill(h.slots,1,4,-1);
            case Action.LAUNCH -> {h.begin(p,0,true);return;}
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
                ItemStack disc=h.items.get(54);
                if(!disc.isEmpty()){
                    if(!p.getInventory().add(disc))return;
                    h.items.set(54,ItemStack.EMPTY);
                }else{
                    var hand=p.getMainHandItem();
                    var id=net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(hand.getItem());
                    if(!Platform.disc(hand)&&!id.getNamespace().equals("netmusic")){tell(p,"disc");return;}
                    h.items.set(54,hand.split(1));
                }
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
    private void begin(ServerPlayer p,int bay,boolean launch){
        if(slots[bay]<0||p.isPassenger()||p.isShiftKeyDown()||!p.getMainHandItem().isEmpty()){tell(p,"emptyhand");return;}
        var units=new ArrayList<Entity>();
        var endpoints=new ArrayList<AABB>();
        var reserved=new HashSet<Integer>();
        Entity[] fleet=new Entity[4];
        for(int i=0;i<4;i++){
            if(slots[i]<0||(!launch&&i!=bay))continue;
            if(!reserved.add(slots[i])||bays[i]==null){tell(p,"duplicate");return;}
            var v=vehicle(slots[i],i);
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
                if(sortie)Departure.start(batch[i],worldPosition,bays[i],order++,i==0?pilot:null);
                items.set(slots[i],ItemStack.EMPTY);
                slots[i]=-1;staging[i]=null;
            }
            pending=pilot=null;
            sync();
            CompoundTag reply=new CompoundTag(); reply.putBoolean("depart",sortie);Network.reply(sp,reply);
        }
    }
    private int pendingBay;
    public void tick(){
        if(level.isClientSide){VISIBLE.add(this);return;}
        RampService.track(this);
        init();
        if(work!=null&&owner!=null&&level.getPlayerByUUID(owner) instanceof ServerPlayer p
                &&work.tick((ServerLevel)level,p,this)){work=null;sync();}
        if(work==null)doors.tick(pending!=null&&sortie);
        if(pending!=null)checkMount();
    }
    public void breakOpen(){
        init();
        if(pending!=null) {
            checkMount();
            if(pending!=null)cancel(((ServerLevel)level).getEntity(pending));
        }
        for(ItemStack s:items)if(!s.isEmpty())Containers.dropItemStack(level,worldPosition.getX(),worldPosition.getY(),worldPosition.getZ(),s);
        items.clear();
    }
    private void init(){
        if(deferred!=null&&level!=null){Platform.load(deferred,items,level);deferred=null;}
    }
    private CompoundTag plan(){
        CompoundTag n=new CompoundTag();
        doors.write(n);
        n.putBoolean("manual",manual);
        if(cornerA!=null&&cornerB!=null){
            n.putLong("cornerA",cornerA.asLong());n.putLong("cornerB",cornerB.asLong());
        }
        n.putBoolean("outline",outline);n.putLong("pos",worldPosition.asLong());n.putLong("rev",revision);n.putIntArray("slots",slots);
        for(int i=0;i<4;i++)if(bays[i]!=null)n.put("bay"+i,bays[i].write());
        return n;
    }
    public CompoundTag snapshot(boolean full){
        init();
        CompoundTag n=plan();
        n.putBoolean("view",true);
        if(work!=null){var job=work.save();job.putBoolean("paused",job.getBoolean("paused")||owner==null||level.getPlayerByUUID(owner)==null);n.put("build",job);}
        for(int i=0;i<4;i++) if(slots[i]>=0&&(pending==null||i!=pendingBay&&staging[i]==null))
            n.put("shown"+i,Vehicles.display(Vehicles.box(items.get(slots[i]))));
        if(full){
            for(int i=0;i<54;i++)if(!items.get(i).isEmpty())n.put("item"+i,Vehicles.box(items.get(i)));
            Platform.save(n,NonNullList.of(ItemStack.EMPTY,items.get(54)),level);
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
        if(deferred!=null)n.put("inventory",deferred.copy());
        else {var inv=new CompoundTag();Platform.save(inv,items,level);n.put("inventory",inv);}
    }
    protected void read(CompoundTag n){
        doors.read(n);
        manual=n.getBoolean("manual");
        cornerA=n.contains("cornerA")?BlockPos.of(n.getLong("cornerA")):null;
        cornerB=n.contains("cornerB")?BlockPos.of(n.getLong("cornerB")):null;
        revision=n.getLong("rev");outline=n.getBoolean("outline");
        int[] s=n.getIntArray("slots");
        for(int i=0;i<4;i++){
            slots[i]=s.length>i&&s[i]>=0&&s[i]<54?s[i]:-1;
            bays[i]=n.contains("bay"+i)?Berth.read(n.getCompound("bay"+i)):null;
            publicBoxes[i]=n.getCompound("shown"+i);
        }
        if(n.getBoolean("view")){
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
        work=n.contains("construction")?Construction.read(n.getCompound("construction")):null;
        if(n.hasUUID("owner"))owner=n.getUUID("owner");
        access=n.getInt("access");
        if(n.hasUUID("pending")){
            awaitFirstTick=n.getBoolean("awaitFirstTick");
            for(int i=1;i<4;i++)if(n.hasUUID("staging"+i))staging[i]=n.getUUID("staging"+i);
            pending=n.getUUID("pending");pilot=n.getUUID("pilot");deadline=n.getLong("until");sortie=n.getBoolean("team");pendingBay=n.getInt("reserved");
        }
        deferred=n.getCompound("inventory");init();
    }
}

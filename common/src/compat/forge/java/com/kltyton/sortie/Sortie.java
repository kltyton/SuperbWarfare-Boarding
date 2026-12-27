package com.kltyton.sortie;

import com.kltyton.sortie.hangar.*;
import net.minecraft.world.inventory.MenuType;
import net.minecraftforge.common.extensions.IForgeMenuType;
import java.util.function.Supplier;
import net.minecraft.world.entity.*;
import net.minecraftforge.event.entity.EntityMountEvent;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;

public final class Sortie {
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, "sortie");
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, "sortie");
    private static final DeferredRegister<BlockEntityType<?>> TYPES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, "sortie");
    private static final DeferredRegister<MenuType<?>> MENUS=DeferredRegister.create(Registries.MENU,"sortie");
    public static final Supplier<MenuType<TerminalMenu>> STORE=MENUS.register("vehicles",()->
            IForgeMenuType.create((id,inventory,extra)->TerminalMenu.client(id,inventory,false)));
    public static final Supplier<MenuType<TerminalMenu>> DECK=MENUS.register("disc",()->
            IForgeMenuType.create((id,inventory,extra)->TerminalMenu.client(id,inventory,true)));
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE,"sortie");
    public static final Supplier<EntityType<WingPilot>> PILOT=ENTITIES.register("crew_pilot",()->
            EntityType.Builder.of(WingPilot::new,MobCategory.MISC).sized(.6f,1.8f)
                    .clientTrackingRange(10).noSave().noSummon().build("sortie:crew_pilot"));
    private static void attributes(net.minecraftforge.event.entity.EntityAttributeCreationEvent event){
        event.put(PILOT.get(),Mob.createMobAttributes().build());
    }
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB,"sortie");
    public static final Supplier<Block> LINER = BLOCKS.register("cladding", () -> new RoofPanel(
            net.minecraft.world.level.block.state.BlockBehaviour.Properties.copy(net.minecraft.world.level.block.Blocks.IRON_BLOCK)));
    public static final Supplier<Item> WALL = ITEMS.register("cladding", () -> new BlockItem(LINER.get(),new Item.Properties()));
    public static final Supplier<Block> PORTAL=BLOCKS.register("portal",Portal::new);
    public static final Supplier<Item> JAMB=ITEMS.register("portal",()->new BlockItem(PORTAL.get(),new Item.Properties()));
    public static final Supplier<Block> FRAME = BLOCKS.register("truss", () -> new StructuralMember(false));
    public static final Supplier<Item> TRUSS = ITEMS.register("truss", () -> new BlockItem(FRAME.get(),new Item.Properties()));
    public static final Supplier<Block> LIGHT = BLOCKS.register("strip_light", () -> new StructuralMember(true));
    public static final Supplier<Item> STRIP = ITEMS.register("strip_light", () -> new BlockItem(LIGHT.get(),new Item.Properties()));
    public static final Supplier<Block> POST = BLOCKS.register("column", () -> new Block(
            net.minecraft.world.level.block.state.BlockBehaviour.Properties.copy(net.minecraft.world.level.block.Blocks.IRON_BLOCK).noOcclusion()));
    public static final Supplier<Item> COLUMN = ITEMS.register("column", () -> new BlockItem(POST.get(),new Item.Properties()));
    public static final Supplier<Block> BLOCK = BLOCKS.register("control_center", TerminalBlock::new);
    public static final Supplier<Item> CENTER = ITEMS.register("control_center", () -> new BlockItem(BLOCK.get(),new Item.Properties()));
    public static final Supplier<Block> APRON = BLOCKS.register("apron", () -> new Block(
            net.minecraft.world.level.block.state.BlockBehaviour.Properties.copy(net.minecraft.world.level.block.Blocks.SMOOTH_STONE)));
    public static final Supplier<Item> SLAB = ITEMS.register("apron", () -> new BlockItem(APRON.get(),new Item.Properties()));
    public static final Supplier<Block> GLASS = BLOCKS.register("hangar_glass", () ->
            new RoofPanel(
                    net.minecraft.world.level.block.state.BlockBehaviour.Properties.copy(net.minecraft.world.level.block.Blocks.LIGHT_GRAY_STAINED_GLASS)));
    public static final Supplier<Item> GLAZING = ITEMS.register("hangar_glass", () -> new BlockItem(GLASS.get(),new Item.Properties()));
    public static final Supplier<Item> CASE = ITEMS.register("vehicle_case", VehicleCase::new);
    public static final Supplier<Item> KIT = ITEMS.register("hangar_kit", () -> new HangarKit());
    public static final Supplier<BlockEntityType<Terminal>> TYPE = TYPES.register("control_center", () ->
            BlockEntityType.Builder.of(Terminal::new, BLOCK.get()).build(null));

    public Sortie() {
        IEventBus mod = net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext.get().getModEventBus();
        BLOCKS.register(mod); ITEMS.register(mod); TYPES.register(mod); MENUS.register(mod);
        TABS.register(mod); ENTITIES.register(mod);mod.addListener(Sortie::attributes);
        IEventBus bus = MinecraftForge.EVENT_BUS;
        bus.addListener(this::interact);bus.addListener(this::handover);
        bus.addListener(this::mount);bus.addListener(this::damage);
        bus.addListener((net.minecraftforge.event.server.ServerStoppingEvent e)->EntryDrive.clear(e.getServer()));
        bus.addListener(this::drive); bus.addListener(this::join);
        Network.register(mod);
        if (FMLEnvironment.dist == Dist.CLIENT) ClientHooks.install(mod,bus);
    }
    public static final Supplier<CreativeModeTab> TAB=TABS.register("hangar",()-> CreativeModeTab.builder()
            .title(net.minecraft.network.chat.Component.translatable("itemGroup.sortie"))
            .icon(()->new ItemStack(CENTER.get()))
            .displayItems((parameters,out)->{
                out.accept(KIT.get());out.accept(CENTER.get());out.accept(SLAB.get());out.accept(GLAZING.get());
                out.accept(WALL.get());out.accept(COLUMN.get());out.accept(TRUSS.get());out.accept(STRIP.get());out.accept(JAMB.get());
            }).build());
    private void join(net.minecraftforge.event.entity.EntityJoinLevelEvent e){
        if(Vehicles.isVehicle(e.getEntity()))Departure.track(e.getEntity());
    }
    private void drive(net.minecraftforge.event.TickEvent.ServerTickEvent event) {
        if(event.phase==net.minecraftforge.event.TickEvent.Phase.START){EntryDrive.beforeTick(event.getServer());return;}
        if(Platform.present("ywzj_vehicle"))com.kltyton.sortie.hangar.LimitlessBoarding.tick(event.getServer());
        Departure.tick(event.getServer());
    }
    private void damage(net.minecraftforge.event.entity.living.LivingDamageEvent event){
        if(event.getAmount()>0)Squadron.damaged(event.getEntity(),event.getSource().getEntity());
    }
    private void mount(EntityMountEvent e){
        if(e.getLevel().isClientSide||e.isCanceled())return;
        var v=e.getEntityBeingMounted();
        if(Departure.protectedSeat(v,e.getEntityMounting(),e.isMounting())
                ||Platform.present("ywzj_vehicle")&&com.kltyton.sortie.hangar.LimitlessBoarding.intercept(
                    v,e.getEntityMounting(),e.isMounting()))e.setCanceled(true);
    }
    private void handover(PlayerInteractEvent.EntityInteract e){
        if(e.getHand()!=InteractionHand.MAIN_HAND||!(e.getEntity() instanceof ServerPlayer p))return;
        if(Squadron.takeover(p,e.getTarget())){
            e.setCanceled(true);e.setCancellationResult(InteractionResult.SUCCESS);
        }
    }
    private void interact(PlayerInteractEvent.RightClickBlock e) {
        if (e.getHand()!=InteractionHand.MAIN_HAND) return;
        if (e.getLevel().getBlockEntity(e.getPos()) instanceof Terminal h) {
            if(e.getEntity() instanceof ServerPlayer p) h.use(p);
        } else if (e.getEntity().getMainHandItem().is(Items.STICK)) {
            if (!(e.getEntity() instanceof ServerPlayer p) || !Hangar.mark(p,e.getPos(),e.getFace())) return;
        } else return;
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.SUCCESS);
    }
}

package com.kltyton.sortie.client;

import net.minecraft.world.entity.Entity;

import static com.kltyton.sortie.client.FlightOverlay.*;

import com.kltyton.sortie.*;
import com.kltyton.sortie.hangar.*;
import com.kltyton.sortie.hangar.VehicleGeometry;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

public abstract class HangarScreen extends Screen {
    private final List<Integer> stock=new ArrayList<>();
    private final Entity[] instances=new Entity[54];
    private final Entity[] formation=new Entity[4];
    private final Berth[] bays=new Berth[4];
    private final CameraRig rig=new CameraRig();
    final DeckMusic music;
    public final BlockPos base;
    private CompoundTag state;
    private ApronFormation apron;
    private Workshop.Display run;
    private Entity workpiece;
    private int reveal=-1, lastRefresh=-100;
    private FlightOverlay workshopTitle;
    private boolean workshopReturn,skipRequested;
    boolean workshopOpen(){return page==WORKSHOP||onWorkshopFloor();}
    private boolean onWorkshopFloor(){
        return workshopReturn&&page==0&&finishedSlot>=0&&cursor<stock.size()&&stock.get(cursor)==finishedSlot;
    }
    boolean watchingAssembly(){return run!=null&&workpiece!=null;}
    // The block update can retire the job one frame earlier than the screen
    // tick. Own the finished vehicle for the whole reveal, even on that frame.
    boolean showingProduct(){return watchingAssembly()&&run.delivered();}
    private void follow(CompoundTag n){
        var job=Workshop.Display.from(n);
        if(job==null){run=null;workpiece=null;return;}
        if(run==null&&job.delivered())return;
        if(run==null||run.id()!=job.id()){
            workpiece=Vehicles.create(Minecraft.getInstance().level,job.vehicle(),base,job.station());
            reveal=-1;workshopTitle=null;workshopReturn=false;skipRequested=false;
            hits.clear();typing=false;listCursor=-1;apron=null;
            GroundCrew.stopIntro();
        }
        run=job;
    }
    private void skipAssembly(){
        // The delivery update precedes the inventory snapshot. Keep the
        // real workpiece on screen until its slot can be selected.
        if(finishedSlot>=0&&!state.contains("item"+finishedSlot)){
            if(!skipRequested){
                skipRequested=true;lastRefresh=age;
                Network.send(new Action(base,state.getLong("rev"),Action.REFRESH,0,0,0));
            }
            return;
        }
        finishAssembly();
    }
    private void finishAssembly(){
        skipRequested=false;
        rig.leaveWorkshop();
        run=null;workpiece=null;reveal=-1;workshopTitle=null;
        prepareSelection();
        frame=0;
    }
    // Prepare the next page while the last shot is still playing. Input
    // remains owned by the movie until the final frame or an explicit skip.
    private void prepareSelection(){
        if(!workshopReturn){page(0);workshopReturn=true;}
        if(finishedSlot>=0&&state.contains("item"+finishedSlot)){
            pick(stock.indexOf(finishedSlot));
            scroll=Math.max(0,cursor-ROWS+1);
        }
    }
    private int finishedSlot=-1;
    private void watch(Hangar h){
        var visible=h.assembly();
        long now=minecraft.level.getGameTime();
        if(visible!=null&&visible.id()==run.id()&&visible.delivered())run=visible;
        if(h.revision>state.getLong("rev")&&age-lastRefresh>12&&(!run.delivered()||now-run.finish()>88)){
            lastRefresh=age;
            Network.send(new Action(base,state.getLong("rev"),Action.REFRESH,0,0,0));
        }
        reveal=run.delivered()?(int)Math.max(0,now-run.finish()):-1;
        if(reveal>=Workshop.REVEAL_TICKS){
            finishAssembly();return;
        }
        if(reveal<0&&age%10==0)dirty=true;
        rig.assembly(workpiece,run.progress(now,0),reveal,run.duration(),AssemblyScene.floor(h));
    }
    private int[] slots;
    private int page,age,frame,bay,cursor,scroll,prior;
    private static final int ROWS=14;
    private int focus,priorFocus,priorSlot,priorScroll,priorBay,lastX=-1,lastY=-1;
    private static final int PREPARE=10, SOLO=11, MULTI=12, MEMBERS=13, WORKSHOP=14, LAYOUT=15, ADVANCED=16;
    private BayLayout layout;
    private Entity layoutVehicle;
    private int layoutSlot;
    BayLayout layout(){return page==LAYOUT?layout:null;}
    private boolean editingSite(){return page==6||page==LAYOUT||page==ADVANCED;}
    private final CrewAssignment[] pilots={CrewAssignment.NONE,CrewAssignment.NONE,CrewAssignment.NONE,CrewAssignment.NONE};
    private final PilotRoster roster;
    private final PilotShow cast=new PilotShow();
    private FlightOverlay dialogue;
    private String portraitLine="";
    private boolean squad,sending;
    private int standbyFrom,walkUntil,unlockAt,submittedAt;
    private boolean earlyMenu;
    private boolean preparing(int screen){return screen==7||screen>=PREPARE&&screen<=MEMBERS;}
    private List<String> helmets=List.of();
    private int listCursor=-1,listScroll;
    private enum Library { MUSIC, BADGES, SKINS, HELMETS, MODELS, RECIPES }
    private Library library=Library.MUSIC;
    private List<Integer> skinList=List.of();
    private int originalBadge;
    private int clickSlot=-2;
    private long clickTime;
    private void clickVehicle(int index){
        long now=net.minecraft.Util.getMillis();
        int slot=stock.get(index);
        boolean twice=cursor==index&&clickSlot==slot&&now-clickTime<=300;
        pick(index);
        clickSlot=twice?-2:slot;
        clickTime=now;
        if(twice||slot<0&&page==2)next();
    }
    private Entity preview;
    protected HangarScreen(CompoundTag n){
        super(Component.translatable("block.sortie.control_center"));
        base=BlockPos.of(n.getLong("pos"));
        roster=new PilotRoster(Minecraft.getInstance().player.getUUID());
        music=FlightClient.music(base);
        if(n.getBoolean("taxiView")){depart();return;}
        update(n);
        if(n.getBoolean("settings")){age=50;settings(4);}
    }
    private static String tr(String key,Object... args){return Component.translatable("sortie."+key,args).getString();}
    private String label(String key,Object... args){return DeckLabels.label(music.localized,key,args);}
    private String menu(String key){return label("menu."+key);}
    public void update(CompoundTag n){
        var mc=Minecraft.getInstance();
        boolean applied=page==LAYOUT&&sending&&layout!=null&&n.contains("cornerA")
                &&n.getLong("cornerA")==layout.first().asLong()&&n.getLong("cornerB")==layout.last().asLong()
                &&n.contains("bay0")&&Berth.read(n.getCompound("bay0")).facing==layout.facing();
        boolean keepProduct=n.getBoolean("refreshOnly")&&onWorkshopFloor();
        dirty=true;sending=false;
        if(state==null){
            slots=n.getIntArray("slots").clone();
            for(int i=1;i<4;i++){
                var parked=CrewAssignment.read(n.getCompound("pilot"+i));
                pilots[i]=roster.get(i,parked);
                squad|=parked.enabled();
            }
        }else for(int i=0;i<4;i++){
            int slot=slots[i];
            if(slot>=0&&!n.getCompound("item"+slot).equals(state.getCompound("item"+slot)))slots[i]=-1;
        }
        if(n.contains("printingSlot"))finishedSlot=n.getInt("printingSlot");
        follow(n);
        if(state==null||!state.getCompound("bay0").equals(n.getCompound("bay0")))Arrays.fill(instances,null);
        else for(int i=0;i<instances.length;i++){
            if(instances[i]!=null&&!state.getCompound("item"+i).equals(n.getCompound("item"+i)))instances[i]=null;
        }
        clickSlot=-2;state=n;
        for(int i=0;i<4;i++)bays[i]=n.contains("bay"+i)?Berth.read(n.getCompound("bay"+i)):null;
        var data=NonNullList.withSize(1,ItemStack.EMPTY);Platform.load(n,data,mc.level);music.station(n.getString("track"),data.get(0));
        refresh();
        if(n.getBoolean("refreshOnly")&&skipRequested&&(run==null||run.delivered())){
            finishAssembly();return;
        }
        if(keepProduct&&workshopReturn)prepareSelection();
        if(applied){page(6);notice("layoutSaved");}
        else if(page==LAYOUT)updateLayoutVehicle();
        if(page==3&&apron==null)stage();
    }
    private boolean used(int index,int except){
        for(int i=0;i<4;i++)if(i!=except&&slots[i]==index)return true;
        return false;
    }
    private void refresh(){
        stock.clear();
        for(int i=0;i<54;i++)if(state.contains("item"+i)&&(page!=2||!used(i,bay)))stock.add(i);
        stock.add(-1);
        if(page==2)stock.add(-2);
        cursor=slots[bay]>=0?Math.max(0,stock.indexOf(slots[bay])):0;
        scroll=Math.max(0,cursor-2);preview=instance(stock.get(cursor));
        for(int i=0;i<4;i++)formation[i]=instance(slots[i]);
    }
    private Entity instance(int i){
        if(i<0||bays[0]==null)return null;
        // All browsing shares the same turntable, independent of parking and taxi routes.
        if(instances[i]==null)instances[i]=Vehicles.create(Minecraft.getInstance().level,state.getCompound("item"+i),base,bays[0]);
        return instances[i];
    }
    private boolean presenting(){return page==2&&frame<unlockAt;}
    private boolean playerWalk(){return page==2&&frame<walkUntil;}
    private int actor(){return page==8?personnel:page==2&&squad&&pilots[bay].enabled()?bay:0;}
    private Entity shown(){
        if(page==5)return Vehicles.isVehicle(minecraft.player.getVehicle())?minecraft.player.getVehicle():null;
        if(page==WORKSHOP)return sampleVehicle;
        if(page==0)return preview;
        if(page==2&&!playerWalk())return preview!=null?preview:instance(slots[0]);
        if(page==8&&slots[personnel]>=0)return instance(slots[personnel]);
        return instance(slots[0]);
    }
    private void send(int op,int id,int param){
        Network.send(new Action(base,state.getLong("rev"),op,bay,id,param));
    }
    private void submit(boolean launch){
        if(sending)return;
        sending=true;submittedAt=age;
        Network.send(new Action(base,state.getLong("rev"),launch?Action.LAUNCH:Action.SAVE,0,0,0,DispatchPlan.of(slots,pilots,squad)));
    }
    void parked(){sending=false;onClose();}
    private void stage(){
        var models=new Entity[4];
        for(int i=0;i<4;i++)if(slots[i]>=0&&bays[i]!=null)
            models[i]=Vehicles.create(Minecraft.getInstance().level,state.getCompound("item"+slots[i]),base,bays[i]);
        apron=ApronFormation.arrange(base,bays,models);
        if(apron!=null){
            frame=0;
            rig.startStandby(apron);
        }
    }
    private void page(int next){
        workshopReturn=false;
        GroundCrew.stopIntro();cast.reset();
        boolean keepRail=preparing(page)&&preparing(next);
        clickSlot=-2;library=Library.MUSIC;dirty=true;page=next;
        if(!keepRail)frame=0;
        earlyMenu=false;
        focus=page==4?1:0;listCursor=-1;hover=-1;hits.clear();typing=false;
        apron=null;walkUntil=unlockAt=0;
        if(page!=LAYOUT){layout=null;layoutVehicle=null;}
        if(page!=2&&page!=4&&!editingSite()&&page!=WORKSHOP)bay=0;
        refresh();
        if(page==3)stage();
    }
    private void pick(int row){
        int next=Mth.clamp(row,0,stock.size()-1);
        if(next==cursor)return;
        cursor=next;preview=instance(stock.get(cursor));dirty=true;
    }
    private void manual(int position,boolean intro){
        bay=position;page(2);
        walkUntil=intro?86:0;
        unlockAt=walkUntil+(actor()>0?82:0);
    }
    private void standby(int from){standbyFrom=from;page(3);}
    private void single(){
        squad=false;Arrays.fill(slots,1,4,-1);standby(SOLO);
    }
    private void fill(boolean together){
        squad=together;Arrays.fill(slots,1,4,-1);
        var bounds=new ArrayList<net.minecraft.world.phys.AABB>();
        if(instance(slots[0])!=null)bounds.add(Hangar.bounds(instance(slots[0])));
        // Prefer the same medium as the lead. Preserve stock order within
        // each group and fall back to mixed dispatch if spaces remain.
        String medium=kind(slots[0]);
        var candidates=new ArrayList<>(stock);
        candidates.sort(Comparator.comparing(id->!medium.equals(kind(id))));
        var positions=new ArrayList<>(List.of(1,2,3));
        if(together)positions.sort(Comparator.comparing(i->!pilots[i].enabled()));
        for(int i:positions){
            if(bays[i]==null)continue;
            for(int id:candidates)if(id>=0&&!used(id,i)){
                var v=Vehicles.create(minecraft.level,state.getCompound("item"+id),base,bays[i]);
                if(v==null||together&&pilots[i].enabled()&&Vehicles.seats(v)<1||!VehicleGeometry.clear(v,bays[i],base,false))continue;
                var box=Hangar.bounds(v);
                if(bounds.stream().anyMatch(box::intersects))continue;
                slots[i]=id;bounds.add(box);break;
            }
        }
        standby(together?7:MULTI);
    }
    public void depart(){
        page=5;age=45;frame=0;apron=null;hits.clear();sending=false;
    }
    public void drawScene(Scene scene){
        if(page==5)return;
        if(watchingAssembly()){
            if(showingProduct()){
                var model=onWorkshopFloor()&&preview!=null?preview:workpiece;
                scene.parked(model,WORKSHOP,frame,true);
            }
            return;
        }
        if(page==LAYOUT){
            if(layoutVehicle!=null)scene.parked(layoutVehicle,WORKSHOP,frame,true);
            return;
        }
        if(apron!=null){scene.flightLine(apron);return;}
        var v=shown();
        if(page==0||page==2&&!presenting())v=rig.display(v,scene.camera());
        if(v==null)return;
        if(page==3)return;
        // Keep the same people at their returned stations. A second team
        // and two benches must not materialise as the selector fades in.
        scene.parked(v,onWorkshopFloor()?WORKSHOP:page,frame,true);
        if(page==2||page==8)cast.draw(scene,v,playerWalk(),frame,actor(),currentPilot());
    }
    @Override public final boolean isPauseScreen(){return false;}
    @Override public void tick(){
        if(minecraft.level==null||minecraft.player==null||!minecraft.player.isAlive()||
                page!=5&&(!(minecraft.level.getBlockEntity(base) instanceof Hangar)||minecraft.player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(base))>=64)){
            onClose();return;
        }
        age++;frame++;
        if(watchingAssembly()&&minecraft.level.getBlockEntity(base) instanceof Hangar terminal){
            watch(terminal);if(watchingAssembly())return;
        }
        if(folderOpened&&minecraft.isWindowActive()&&age%20==0){
            if(listCursor>=0)closeList(true);
            if(page==8)PilotSkins.refresh();
            if(page==9){card.refresh(null);entryTracks=music.songNames();}
            dirty=true;folderOpened=false;
        }
        if(age==alertUntil||(page==4||page==WORKSHOP)&&age%20==0)dirty=true;
        if(page==5&&(frame>600||frame>45&&!minecraft.player.isPassenger())){onClose();return;}
        if(sending&&age-submittedAt>160)notice("stale");
        if(page==LAYOUT){rig.plan(layout.box(base));return;}
        var v=shown();
        int actor=actor();
        int elapsed=frame-walkUntil;
        if(page==2&&frame==unlockAt||page==8&&(frame==23||frame==82))dirty=true;
        if(playerWalk()&&frame==27)GroundCrew.leader();
        if(actor>0&&elapsed==23){
            GroundCrew.intro(actor,currentPilot(),page==2);
            dirty=true;
        }
        if(page==2||page==8)cast.tick(v,actor,elapsed,playerWalk(),currentPilot());
        if(page!=2&&page!=8)GroundCrew.tick(v,frame,page,age);
        if(page==5)return; // Screen.tick precedes the vehicle tick. Follow at the end of the client tick.
        var anchor=bays[0];
        if(apron!=null){apron.advance(frame);rig.standby(apron,frame);}
        else if((page==2||page==8)&&cast.portrait(rig,frame,playerWalk())){}
        else rig.tick(v,page==2||page==8||page==WORKSHOP?0:page,Math.max(0,page==2?frame-unlockAt:page==8?frame-82:frame),
                anchor==null?null:anchor.at(base),anchor==null?0:anchor.facing.toYRot());
    }
    void updateTaxiCamera(){
        if(page!=5)return;
        Entity vehicle=shown();
        if(vehicle!=null)rig.taxi(vehicle,frame);
    }
    @Override public void removed(){
        if(page==8)persistMember(false);
        if(page==9&&card!=null){
            // A hovering row is only a preview. Keep the last confirmed emblem.
            if(listCursor>=0&&library==Library.BADGES)card.select(originalBadge);
            persistCard();
        }
        rig.restore();GroundCrew.stopIntro();if(!FlightClient.retained(music))GroundCrew.end();hud=null;super.removed();}
    @Override public void onClose(){if(page==5)FlightClient.skip();super.onClose();}
    private FlightOverlay hud;
    private String alert="";
    private int alertUntil,hover=-1;
    private boolean dirty=true;
    private final List<Hit> hits=new ArrayList<>();
    private record Hit(int x,int y,int w,int h,Runnable run){
        boolean inside(double a,double b){return a>=x&&a<x+w&&b>=y&&b<y+h;}
    }
    public boolean ownsCamera(net.minecraft.world.entity.Entity e){return rig.owns(e);}
    public Entity mountedView(Entity current){return rig.mountedView(current,page==5);}
    public double lens(){return page==LAYOUT?71:watchingAssembly()?rig.workLens:apron!=null?rig.standbyLens():page==5?48:page==1?41:presenting()||page==8&&frame<82?39:page==3?43:page==7?40:page==0||page==WORKSHOP?rig.selectionLens():43;}
    public void notice(String key){
        if(page==5)return;
        alert=tr(key);alertUntil=age+65;dirty=true;sending=false;
    }
    private String id(int i){return state.getCompound("item"+i).getString("EntityType");}
    private String title(int i){
        if(i<0)return tr("blank");
        var type=net.minecraft.world.entity.EntityType.byString(id(i)).orElse(null);
        if(state.getCompound("item"+i).getBoolean("Limitless")){
            String key=id(i).replace(':','.');
            String name=Component.translatableWithFallback(key,id(i).substring(id(i).indexOf(':')+1).toUpperCase(Locale.ROOT)).getString();
            return Component.translatableWithFallback("entity."+key,name).getString();
        }
        if(type==null)return id(i);
        String key=type.getDescriptionId();
        String name=Component.translatableWithFallback(key,id(i).split(":")[1].replace('_',' ').toUpperCase(Locale.ROOT)).getString();
        return name;
    }
    private String designation(int i){
        if(i==-2)return menu("previous");
        if(i<0)return label(page==2?"unused":"blank");
        if(music.localized)return title(i);
        return switch(id(i)){
            case "superbwarfare:sodayo_pick_up"->"SODAYO";
            case "superbwarfare:sodayo_pick_up_hmg"->"SODAYO HMG";
            case "superbwarfare:sodayo_pick_up_rocket"->"SODAYO MRL";
            case "superbwarfare:sodayo_pick_up_tow"->"SODAYO TOW";
            case "superbwarfare:j_16"->"J-16";
            case "superbwarfare:a_10a"->"A-10A";
            case "superbwarfare:mi_28"->"MI-28";
            case "superbwarfare:ah_6"->"AH-6";
            case "superbwarfare:ac_130h"->"AC-130H";
            case "superbwarfare:ju_87"->"JU-87";
            case "superbwarfare:m_1a_2"->"M1A2";
            case "superbwarfare:ztz_99a"->"ZTZ-99A";
            case "superbwarfare:bmp_2"->"BMP-2";
            case "superbwarfare:t_90a"->"T-90A";
            case "ywzj_vehicle:j10c"->"J-10C";
            case "ywzj_vehicle:j36"->"J-36";
            case "ywzj_vehicle:ah64d"->"AH-64D";
            case "ywzj_vehicle:rafale"->"RAFALE";
            default->id(i).substring(id(i).indexOf(':')+1).replace('_',' ').toUpperCase(Locale.ROOT);
        };
    }
    private String kind(int i){
        if(i<0)return "";
        return switch(WorkshopCatalog.category(id(i))){
            case FIXED,ROTOR,AIRSHIP -> "AIRPLANE";
            case BOAT -> "BOAT";
            default -> "WHEEL";
        };
    }
    private void row(int y,String value,boolean selected,Runnable click){row(y,value,selected,-2,click);}
    private void row(int y,String value,boolean selected,int slot,Runnable click){
        int x=80;
        if(selected||hits.size()==hover)hud.rect(x,y,276,27,selected?0xe9edf3f4:0x774b778b);
        int ink=selected?INK:WHITE;
        if(slot>=0){
            hud.badge(x+20,y+5,kind(slot));
            String tail="×1";
            for(int j=0;j<4;j++)if(slots[j]==slot)tail=j==0?"P1":"0"+(j+1);
            hud.text(tail,329,y+19,15,ink);
        }
        int size=17,space=slot>=0?201:244;
        while(size>14&&hud.width(value,size)>space)size--;
        hud.text(hud.trim(value,size,space),x+(slot>=0?42:20),y+19,size,ink);
        hits.add(new Hit(x,y,276,27,click));
    }
    private int action(int x,String key,String label,Runnable click){
        int kw=Math.max(19,hud.width(key,14)+7),span=kw+7+hud.width(label,15);
        boolean hot=hover==hits.size();
        if(hot)hud.rect(x-4,663,span+8,27,0x9c305c70);
        hud.rect(x,668,kw,18,0xd8dce5ea);hud.rect(x+1,669,kw-2,16,0xe3253944);
        hud.text(key,x+4,682,14,WHITE);hud.text(label,x+kw+6,682,15,WHITE);
        hits.add(new Hit(x-5,660,span+10,34,click));return x+span+23;
    }
    private void meter(int y,String name,long value,long capacity){
        hud.text(name,966,y,15,WHITE);
        String number=value>=100000?Math.round(value*100./Math.max(1,capacity))+"%":String.valueOf(value);
        hud.text(number,1102-hud.width(number,14),y,14,WHITE);
        hud.rect(1114,y-8,101,6,0x81425866);
        int len=(int)Math.min(101,Math.max(0,101.*value/Math.max(1,capacity)));
        if(len>0){hud.rect(1114,y-8,len,6,0xe2e7eff3);hud.rect(1114+Math.max(0,len-4),y-8,Math.min(4,len),6,0xff86c6e7);}
    }
    private void flightList(){
        int y=109;
        for(int i=0;i<4;i++){
            if(slots[i]<0||formation[i]==null)continue;
            hud.rect(956,y-12,2,30,i==0?BLUE:WHITE);
            hud.text(i==0?"01   "+minecraft.player.getGameProfile().getName():"0"+(i+1)+"   "+crewLabel(i),966,y,14,i==0?BLUE:WHITE);
            hud.badge(966,y+5,Vehicles.kind(formation[i]));
            hud.text(hud.trim(designation(slots[i]),15,207),990,y+18,15,WHITE);
            y+=46;
        }
    }
    private void details(Entity v,int slot){
        String name=designation(slot);
        hud.rect(954,100,1,17,WHITE);
        hud.badge(964,100,Vehicles.kind(v));hud.text(hud.trim(name,16,221),985,114,16,WHITE);
        hud.text(kind(slot).equals("AIRPLANE")?"["+menu("airSpec")+"]":"["+menu("spec")+"]",954,136,12,WHITE);
        meter(155,menu("hull"),Math.round(Vehicles.hp(v)),Math.round(Vehicles.maxHp(v)));
        int y=174;
        long capacity=Vehicles.capacity(v),energy=capacity>0?Vehicles.energy(v):0;
        if(capacity>0){meter(y,menu("energy"),energy,capacity);y+=19;}
        if(Vehicles.superb(v)){
        var engine=Vehicles.engine(v);
        for(String key:new String[]{"SpeedRate","MaxForwardSpeedRate","MaxBackwardSpeedRate","Speed"}){
            if(!engine.has(key)||!engine.get(key).isJsonPrimitive())continue;
            String label=switch(key){case "MaxForwardSpeedRate"->menu("forward");case "MaxBackwardSpeedRate"->menu("reverse");default->menu("speed");};
            hud.text(label,966,y,15,WHITE);hud.text((key.equals("Speed")?"":"× ")+engine.get(key).getAsString(),1114,y,15,WHITE);y+=19;
        }
        }
        hud.text(menu("crew"),966,y,15,WHITE);hud.text(String.format(Locale.ROOT,"%02d",Vehicles.seats(v)),1114,y,15,WHITE);y+=29;
        if(Vehicles.superb(v))hud.text("["+menu("ammo")+"]",954,y,12,WHITE);
        if(Vehicles.superb(v))for(int i=0;i<Vehicles.seats(v)&&y<450;i++){
            var gun=Vehicles.armament(v,i);if(gun==null)continue;
            y+=20;hud.text(hud.trim("0"+(i+1)+"  "+gun.name().toUpperCase(Locale.ROOT),15,210),966,y,15,WHITE);
            hud.text(String.valueOf(gun.ammo()),1182,y,15,WHITE);
        }
        if(page==2){
            hud.text("[ "+menu("flight")+" ]",954,499,13,MUTED);
            for(int i=0;i<4;i++){
                hud.text(i==0?"01   "+minecraft.player.getGameProfile().getName():"0"+(i+1)+"   "+crewLabel(i),963,522+i*23,14,i==bay?BLUE:WHITE);
                hud.text(slots[i]<0?"---":hud.trim(designation(slots[i]),14,133),1080,522+i*23,14,WHITE);
            }
        }else{
            hud.text("[ "+menu("airframe")+" ]",954,531,12,WHITE);
            hud.text(menu("hp")+"    "+Math.round(Vehicles.hp(v))+" / "+Math.round(Vehicles.maxHp(v)),966,551,15,WHITE);
            if(capacity>0)hud.text((Vehicles.superb(v)?menu("power")+"    ":menu("fuel")+"  ")+energy+" / "+capacity,966,571,15,WHITE);
        }
    }
    private void describe(int slot){
        if(slot<0){
            hud.text(tr("empty"),80,586,16,WHITE);
            hud.text(tr("empty2"),80,609,16,MUTED);return;
        }
        String key=id(slot).replace(':','.');
        String name=title(slot).replaceAll("§.","");
        String fallback=Component.translatableWithFallback("info."+key,"").getString();
        String line=Component.translatableWithFallback("sortie.bio."+key,fallback)
                .getString().replaceAll("§.","").replaceAll("\\s+"," ").strip();
        hud.briefing(line.isEmpty()?name:line);
    }
    private record Choice(int y,String text,String hint,java.util.function.IntConsumer perform,boolean adjustable) {}
    private static Choice option(int y,String text,String hint,Runnable click){
        return new Choice(y,text,hint,step->click.run(),false);
    }
    private static Choice setting(int y,String text,String hint,java.util.function.IntConsumer change){
        return new Choice(y,text,hint,change,true);
    }
    private void startLayout(){
        bay=0;
        var h=(Hangar)minecraft.level.getBlockEntity(base);
        if(h==null)return;
        var spot=bays[0];
        Direction face=spot==null?h.getBlockState().getValue(TerminalBlock.FACE).getOpposite():spot.facing;
        BlockPos offset=spot==null?BlockPos.ZERO.relative(face,6):spot.offset;
        var box=h.area();
        boolean z=face.getAxis()==Direction.Axis.Z;
        int w=Mth.clamp((int)(z?box.getXsize():box.getZsize())|1,3,49);
        int length=Mth.clamp((int)(z?box.getZsize():box.getXsize())|1,3,55);
        int height=Mth.clamp((int)box.getYsize(),3,28);
        if(!state.contains("cornerA")&&!h.doors.installed()&&offset.equals(BlockPos.ZERO.relative(face,6)))
            offset=BlockPos.ZERO.relative(face,16);
        layout=new BayLayout(offset,face,w,height,length);
        layoutSlot=priorSlot;
        page(LAYOUT);
        updateLayoutVehicle();
    }
    private void updateLayoutVehicle(){
        layoutVehicle=layoutSlot<0||!state.contains("item"+layoutSlot)?null:
                Vehicles.create(minecraft.level,state.getCompound("item"+layoutSlot),base,layout.berth());
    }
    private void resize(int axis,int step){
        var p=layout.offset();
        var face=layout.facing();
        int w=layout.width(),height=layout.height(),length=layout.length();
        switch(axis){
            case 0 -> w=Mth.clamp(w+step*2,3,49);
            case 1 -> height=Mth.clamp(height+step,3,28);
            case 2 -> length=Mth.clamp(length+step*2,3,55);
            case 3 -> p=p.offset(step,0,0);
            case 4 -> p=p.offset(0,step,0);
            case 5 -> p=p.offset(0,0,step);
            case 6 -> face=step>0?face.getClockWise():face.getCounterClockWise();
        }
        var edit=new BayLayout(p,face,w,height,length);
        if(!edit.fits()){notice("outside");return;}
        layout=edit;
        if(axis>=3)updateLayoutVehicle();
    }
    private void planView(){
        var box=layout.box(base);
        var face=layout.facing();
        int dx=face.getStepX(),dz=face.getStepZ();
        int mx=1068,my=234;
        double scale=Math.min(6,216/Math.max(2*Math.abs(layout.offset().getX())+1,
                Math.max(2*Math.abs(layout.offset().getZ())+1,Math.max(box.getXsize(),box.getZsize())+10)));
        int rx=(int)Math.round(box.getXsize()*scale/2),rz=(int)Math.round(box.getZsize()*scale/2);
        int left=mx-rx,top=my-rz;
        hud.rect(936,94,264,286,0xa00c1b26);
        hud.rect(left,top,2*rx,2*rz,0x362b93b6);
        for(int s=-1;s<=1;s+=2){
            hud.rect(left,my+s*rz,2*rx,1,BLUE);
            hud.rect(mx+s*rx,top,1,2*rz,BLUE);
        }
        if(layoutVehicle!=null){
            var p=VehicleGeometry.profile(layoutVehicle);
            int w=(int)Math.ceil(scale*(dx==0?p.halfWidth():p.halfLength()));
            int d=(int)Math.ceil(scale*(dz==0?p.halfWidth():p.halfLength()));
            hud.rect(mx-w,my-d,w*2,d*2,(w>rx||d>rz)?0xb3f39b76:0x918ce6cd);
        }
        hud.text("N",mx-4,111,13,WHITE);
        int tip=(int)Math.round((layout.length()*.5+3)*scale);
        int line=0xffffd180;
        for(int n=0;n<tip;n+=6)hud.rect(mx+n*dx-1,my+n*dz-1,2+2*Math.abs(dx),2+2*Math.abs(dz),line);
        for(int n=0;n<6;n++)for(int side=-1;side<=1;side+=2)
            hud.rect(mx+(tip-n)*dx+n*side*dz,my+(tip-n)*dz+n*side*dx,2,2,line);
        hud.rect(mx-3,my-3,7,7,WHITE);
        int cx=mx-(int)Math.round(layout.offset().getX()*scale),cz=my-(int)Math.round(layout.offset().getZ()*scale);
        hud.rect(cx-4,cz-4,9,9,BLUE);hud.rect(cx-2,cz-2,5,5,INK);
        String size=layout.width()+" × "+layout.height()+" × "+layout.length();
        hud.text(size,mx-hud.width(size,15)/2,369,15,WHITE);
    }
    private List<Choice> layoutRows(){
        var p=layout.offset();
        String vehicle=layoutVehicle==null?menu("none"):title(layoutSlot);
        return List.of(
            setting(100,label("layoutVehicle",vehicle),"layoutVehicle",step->{
                layoutSlot=stock.get(Math.floorMod(stock.indexOf(layoutSlot)+step,stock.size()));
                updateLayoutVehicle();
            }),
            setting(128,label("layoutFacing",label("cardinal."+layout.facing().getName())),"layoutFacing",step->resize(6,step)),
            setting(168,label("layoutWidth",layout.width()),"size",step->resize(0,step)),
            setting(196,label("layoutHeight",layout.height()),"size",step->resize(1,step)),
            setting(224,label("layoutLength",layout.length()),"size",step->resize(2,step)),
            setting(264,label("layoutOffset","X",p.getX()),"offset",step->resize(3,step)),
            setting(292,label("layoutOffset","Y",p.getY()),"offset",step->resize(4,step)),
            setting(320,label("layoutOffset","Z",p.getZ()),"offset",step->resize(5,step)),
            option(360,menu("applyLayout"),"applyLayout",()->{
                if(!layout.fits()){notice("outside");return;}
                submittedAt=age;sending=true;
                Network.send(layout.action(base,state.getLong("rev"),0));
            }));
    }
    private void editBay(int op){
        send(op,0,0);
        if(op!=Action.CLEAR)onClose();
    }
    private void changeBay(int direction){
        bay=Math.floorMod(bay+direction,bays.length);
        Arrays.fill(instances,null);refresh();
    }
    // Rendering, clicking and keyboard activation all use this same order.
    private SquadronCard card;
    private List<String> entryTracks=List.of();
    private boolean folderOpened;
    private void folder(TeamFiles kind){
        try{kind.open();folderOpened=true;}
        catch(java.io.IOException|RuntimeException e){notice("team.fileError");}
    }
    private void browse(TeamFiles kind){
        int view=page;
        int seat=personnel;
        kind.choose(menu(kind==TeamFiles.MARKS?"pickMark":kind==TeamFiles.SKINS?"pickSkin":"pickSong"),(file,error)->{
            if(minecraft.screen!=this||page!=view||personnel!=seat)return;
            if(error!=null)notice("team.fileError");
            else if(file!=null)importFile(kind,file);
        });
    }
    private void importFile(TeamFiles kind,java.nio.file.Path source){
        int view=page,seat=personnel;
        java.util.concurrent.CompletableFuture.supplyAsync(()->{
            try{return kind.copy(source);}
            catch(java.io.IOException e){throw new java.util.concurrent.CompletionException(e);}
        },net.minecraft.Util.ioPool()).whenCompleteAsync((p,error)->{
            if(minecraft.screen!=this||view!=page||seat!=personnel)return;
            try{
                if(error!=null)throw new java.io.IOException(error);
                if(listCursor>=0)closeList(true);
                if(kind==TeamFiles.SKINS){PilotSkins.refresh();skin=PilotSkins.id(p);persistMember(false);}
                else if(kind==TeamFiles.MARKS)card.refresh(p);
                else {card.theme=p.getFileName().toString();entryTracks=music.songNames();}
                if(page==9)persistCard();
                dirty=true;
            }catch(java.io.IOException|RuntimeException e){notice("team.fileError");}
        },minecraft);
    }
    private String skinName(int skin){
        if(skin<CrewAssignment.SKINS)return label("wing.skin"+skin);
        return Objects.requireNonNullElse(PilotSkins.name(skin),label("wing.missing"));
    }
    private void squadron(){
        card=new SquadronCard(true);
        entryTracks=music.songNames();
        page(9);
        typing=false;
    }
    private boolean persistCard(){
        if(card.save())return true;
        notice("team.invalid");
        return false;
    }
    private void saveCard(){if(persistCard())page(7);}
    private int editing;
    private String value(int field){
        return switch(field){case 0 -> card.name;case 1 -> card.signature;case 2 -> card.caption;default -> callsign;};
    }
    private void setText(String text){
        switch(editing){
            case 0 -> card.name=text;
            case 1 -> card.signature=text;
            case 2 -> card.caption=text;
            default -> callsign=text;
        }
    }
    private boolean selectAll;
    private void edit(int field){
        editing=field;typing=true;selectAll=false;
    }
    private Choice field(int y,String key,String hint,int field){
        String text=value(field);
        if(typing&&editing==field)text=selectAll?"["+text+"]":text+"│";
        return option(y,label("team."+key,text),hint,()->edit(field));
    }
    private List<Choice> cardMenu(){
        return List.of(
                field(100,"name","teamName",0),
                option(128,label("team.mark",card.badgeName()),"teamMark",()->openLibrary(Library.BADGES)),
                option(156,label("team.theme",modeLabel(card.theme)),"teamMusic",this::openTracks),
                field(192,"signature","teamSignature",1),
                field(220,"caption","teamCaption",2),
                option(256,menu("pickMark"),"importMark",()->browse(TeamFiles.MARKS)),
                option(284,menu("dirMark"),"openMark",()->folder(TeamFiles.MARKS)),
                option(312,menu("pickSong"),"importSong",()->browse(TeamFiles.MUSIC)),
                option(340,menu("dirSong"),"openSong",()->folder(TeamFiles.MUSIC)),
                option(380,menu("savePilot"),"teamSave",this::saveCard));
    }
    @Override public void onFilesDrop(List<java.nio.file.Path> files){
        if(files.isEmpty())return;
        if(page==8)importFile(TeamFiles.SKINS,files.get(0));
        else if(page==9)importFile(TeamFiles.MUSIC.accepts(files.get(0))?TeamFiles.MUSIC:TeamFiles.MARKS,files.get(0));
        else super.onFilesDrop(files);
    }
    private int listSize(){
        return switch(library){
            case BADGES -> card.size();
            case SKINS -> skinList.size();
            case HELMETS -> helmets.size();
            case MODELS -> 2;
            case RECIPES -> orders.size();
            case MUSIC -> page==9?entryTracks.size():music.rows();
        };
    }
    private String listLabel(int row){
        return switch(library){
            case BADGES -> card.markName(row);
            case SKINS -> skinName(skinList.get(row));
            case HELMETS -> helmetName(helmets.get(row));
            case MODELS -> row==1?"Alex":"Steve";
            case RECIPES -> orderName(orders.get(row));
            case MUSIC -> page==9?entryTracks.get(row):music.rowLabel(row);
        };
    }
    private int chosenRow(){
        if(library==Library.RECIPES)return recipeRow;
        if(library==Library.BADGES)return originalBadge;
        if(library==Library.SKINS)return skinList.indexOf(skin);
        if(library==Library.HELMETS)return helmets.indexOf(helmet);
        if(library==Library.MODELS)return slim?1:0;
        if(page!=9)return music.selectedRow();
        return entryTracks.indexOf(card.theme);
    }
    private int personnel,skin;
    private boolean slim,typing;
    private String callsign="",helmet="";
    private String helmetName(String id){return id.isEmpty()?menu("none"):PilotHelmets.model(id).getHoverName().getString();}
    private CrewAssignment currentPilot(){
        if(page!=8)return pilots[actor()];
        boolean show=listCursor>=0;
        return new CrewAssignment(true,show&&library==Library.MODELS?listCursor==1:slim,
                show&&library==Library.SKINS?skinList.get(listCursor):skin,callsign,
                show&&library==Library.HELMETS?helmets.get(listCursor):helmet);
    }
    private String crewLabel(int i){
        var c=pilots[i];
        return squad&&c.enabled()?"AI  "+c.call(i):menu("uncrewed");
    }
    private Choice member(int i){
        var c=pilots[i];
        return option(72+i*28,"0"+(i+1)+"    /    "+(c.enabled()?"AI   "+c.call(i):menu("vacant")),
                c.enabled()?"editMember":"assign",()->{
            personnel=i;
            if(!c.enabled())pilots[i]=new CrewAssignment(true,false,0,"","minecraft:iron_helmet");
            var target=pilots[i];
            slim=target.slim();skin=target.skin();callsign=target.name();helmet=target.helmet();
            PilotSkins.refresh();page(8);persistMember(false);
        });
    }
    private boolean persistMember(boolean clear){
        // List hover changes the live portrait only. Never persist a preview.
        var confirmed=clear?CrewAssignment.NONE:new CrewAssignment(true,slim,skin,callsign,helmet);
        if(!roster.save(personnel,confirmed)){notice("crewWrite");return false;}
        pilots[personnel]=confirmed;
        return true;
    }
    private void finishMember(boolean clear){
        if(!persistMember(clear))return;
        if(clear)slots[personnel]=-1;
        page(MEMBERS);focus=personnel-1;
    }
    private List<Choice> personnelMenu(){
        String name=typing?callsign+"│":callsign.isBlank()?"Echo 0"+(personnel+1):callsign;
        return List.of(option(100,label("wing.name",name),"name",()->edit(3)),
                option(128,label("wing.skin",skinName(skin)),"skin",()->openLibrary(Library.SKINS)),
                option(156,label("wing.model",slim?"Alex":"Steve"),"model",()->openLibrary(Library.MODELS)),
                option(184,label("wing.helmet",helmetName(helmet)),"helmet",()->openLibrary(Library.HELMETS)),
                option(226,menu("pickSkin"),"importSkin",()->browse(TeamFiles.SKINS)),
                option(254,menu("dirSkin"),"openSkin",()->folder(TeamFiles.SKINS)),
                option(296,menu("done"),"pilotSave",()->finishMember(false)),
                option(324,menu("removePilot"),"removePilot",()->finishMember(true)));
    }
    private void insert(String text){
        int limit=switch(editing){case 0 -> 28;case 1 -> 32;case 2 -> 64;default -> 16;};
        setText(SquadronCard.clean((selectAll?"":value(editing))+text,limit));
        selectAll=false;dirty=true;
    }
    @Override public boolean charTyped(char c,int modifiers){
        if(!typing)return super.charTyped(c,modifiers);
        if(!Character.isISOControl(c)&&c!='§')insert(String.valueOf(c));
        return true;
    }
    private boolean editCall(int key){
        dirty=true;
        String text=value(editing);
        if(key==GLFW.GLFW_KEY_ESCAPE||key==GLFW.GLFW_KEY_ENTER||key==GLFW.GLFW_KEY_KP_ENTER){
            if(page==9)persistCard();
            else if(page==8)persistMember(false);
            typing=false;
        }
        else if(Screen.isSelectAll(key))selectAll=true;
        else if(Screen.isPaste(key))insert(minecraft.keyboardHandler.getClipboard());
        else if(Screen.isCopy(key))minecraft.keyboardHandler.setClipboard(text);
        else if(key==GLFW.GLFW_KEY_BACKSPACE||key==GLFW.GLFW_KEY_DELETE){
            if(selectAll)setText("");
            else if(!text.isEmpty())setText(text.substring(0,text.offsetByCodePoints(text.length(),-1)));
            selectAll=false;
        }
        return true;
    }
    private List<Choice> choices(){
        return switch(page){
            case 1 -> List.of(
                option(135,menu("prepare"),"prepare",()->page(PREPARE)),
                option(163,menu("vehicle"),"vehicle",()->page(0)));
            case PREPARE -> List.of(
                option(100,menu("alone"),"alone",()->{squad=false;page(SOLO);}),
                option(128,menu("withSquad"),"withSquad",()->{squad=true;page(7);}));
            case SOLO -> List.of(
                option(100,menu("solo"),"solo",this::single),
                option(128,menu("multi"),"multi",()->page(MULTI)));
            case MULTI -> List.of(
                option(100,menu("auto"),"auto",()->fill(false)),
                option(128,menu("manual"),"manual",()->manual(1,true)));
            case 9 -> cardMenu();
            case 8 -> personnelMenu();
            case MEMBERS -> List.of(member(1),member(2),member(3));
            case 7 -> List.of(
                option(100,menu("manageFlight"),"manageFlight",()->manual(1,true)),
                option(128,menu("assignFleet"),"assignFleet",()->fill(true)),
                option(156,menu("members"),"members",()->page(MEMBERS)),
                option(184,menu("team"),"team",this::squadron));
            case 3 -> List.of(
                option(100,menu("launch"),"launch",()->submit(true)),
                option(128,menu("vehicle"),"vehicle",()->page(0)),
                option(156,menu("equipment"),"equipment",()->page(1)),
                option(184,menu("prepare"),"prepare",()->page(PREPARE)),
                option(212,menu("park"),"park",()->submit(false)),
                option(240,menu("leave"),"leave",this::onClose));
            case WORKSHOP -> workshopMenu();
            case 4 -> List.of(
                option(100,label("swapdisc"),"disc",()->{FlightClient.retainDraft(this);send(Action.DISC,0,0);}),
                option(128,label("playlist",modeLabel(music.label())),"playlist",this::openTracks),
                setting(156,label("volume",music.volume()),"volume",music::adjustVolume),
                setting(200,label("crewVoice",label("vo."+GroundCrew.preference())),"voice",music::cycleVoice),
                setting(232,menu(music.localized?"localized":"mixed"),"language",d->music.toggleLabels()));
            case 6 -> List.of(
                option(100,menu("layout"),"layout",this::startLayout),
                option(128,label("area"),"area",()->editBay(Action.AREA)),
                option(156,label("pick"),"pick",()->editBay(Action.PICK)),
                setting(184,label(state.getBoolean("outline")?"boundsOn":"boundsOff"),"bounds",d->send(Action.OUTLINE,0,0)),
                option(212,menu("advanced"),"advanced",()->page(ADVANCED)));
            case LAYOUT -> layoutRows();
            case ADVANCED -> List.of(
                setting(100,label("bay",bay+1),"bay",this::changeBay),
                option(128,label("edit."+Action.MARK),"mark",()->editBay(Action.MARK)),
                option(156,label("edit."+Action.ROUTE),"route",()->editBay(Action.ROUTE)),
                option(184,label("edit."+Action.CLEAR),"clear",()->editBay(Action.CLEAR)),
                setting(212,label("access."+state.getInt("access")),"access",d->send(Action.ACCESS,0,d)),
                setting(240,label(state.getBoolean("manual")?"intakeManual":"intakeAuto"),"intake",d->send(Action.INTAKE,0,0)),
                option(268,label("resetArea"),"resetArea",()->send(Action.RESET_AREA,0,0)));
            default -> List.of();
        };
    }
    private WorkshopCatalog catalog;
    private List<Workshop.Order> orders=List.of();
    private void filterOrders(boolean source,int step){
        String previous=orders.get(listCursor).recipe();
        catalog.cycle(source,step);
        orders=catalog.orders();
        recipeRow=0;previewRow=-1;listScroll=0;
        for(int i=0;i<orders.size();i++)if(orders.get(i).recipe().equals(previous)){recipeRow=i;break;}
        hits.clear();
        pointAtRow(recipeRow);
    }
    private void filterBar(int x,int width,String title,boolean source){
        int half=width/2;
        hud.rect(x,66,width,26,0x8020303b);
        hud.text("<",x+6,85,14,BLUE);
        hud.text(">",x+width-15,85,14,BLUE);
        String line=hud.trim(title,14,width-38);
        hud.text(line,x+(width-hud.width(line,14))/2,85,14,WHITE);
        hits.add(new Hit(x,66,half,26,()->filterOrders(source,-1)));
        hits.add(new Hit(x+half,66,width-half,26,()->filterOrders(source,1)));
    }
    private int recipeRow,previewRow=-1;
    private Entity sampleVehicle;
    private void workshop(){
        catalog=new WorkshopCatalog(Workshop.list(minecraft.level));
        orders=catalog.orders();
        if(orders.isEmpty()){notice("recipeGone");return;}
        recipeRow=0;previewRow=-1;settings(WORKSHOP);openLibrary(Library.RECIPES);
    }
    private String orderName(Workshop.Order order){
        String id=order.vehicle(),key=id.replace(':','.');
        String fallback=Component.translatableWithFallback(key,id.substring(id.indexOf(':')+1).replace('_',' ').toUpperCase(Locale.ROOT)).getString();
        return Component.translatableWithFallback("entity."+key,fallback).getString();
    }
    private void previewOrder(int row){
        if(previewRow==row)return;
        previewRow=row;
        sampleVehicle=Vehicles.create(minecraft.level,Vehicles.box(orders.get(row).output()),base,bays[0]);
    }
    private List<Choice> workshopMenu(){
        var selected=orders.get(recipeRow);
        return List.of(option(100,orderName(selected),"chooseRecipe",()->openLibrary(Library.RECIPES)),
                option(128,menu("assemble"),"assemble",()->{
                    if(sending)return;
                    sending=true;submittedAt=age;
                    Network.send(Action.request(base,state.getLong("rev"),Action.ASSEMBLE,selected.recipe()));
                }),option(156,menu("vehicle"),"vehicle",this::back));
    }
    private void paintOrder(){
        var order=orders.get(library==Library.RECIPES?listCursor:recipeRow);
        hud.text(hud.trim(orderName(order),18,315),891,124,18,WHITE);
        hud.text(tr(order.printing()?"limitless":"superb")+(order.printing()?"    /    "+tr("printTime",(order.ticks()+19)/20):""),891,151,15,BLUE);
        int y=185;
        for(var material:order.materials()){
            var options=material.ingredient().getItems();
            String name=options.length==0?"—":options[(age/40)%options.length].getHoverName().getString();
            int total=minecraft.player.getInventory().items.stream().filter(material.ingredient()::test).mapToInt(ItemStack::getCount).sum();
            int color=total>=material.count()||order.free(minecraft.player)?WHITE:0xffffc47a;
            hud.text(hud.trim(name,15,208),891,y,15,color);
            String bill=total+" / "+material.count();
            hud.text(bill,1216-hud.width(bill,15),y,15,color);y+=23;
            if(y>580)break;
        }
        long left=state.getLong("printingUntil")-minecraft.level.getGameTime();
        if(left>0)hud.text(tr("printRemaining",(left+19)/20),891,616,15,BLUE);
    }
    private void openTracks(){openLibrary(Library.MUSIC);}
    private void openLibrary(Library selected){
        library=selected;
        if(selected==Library.BADGES){
            card.refresh(null);originalBadge=card.badge();
        }else if(selected==Library.SKINS){
            PilotSkins.refresh();skinList=PilotSkins.choices();
        }else if(selected==Library.HELMETS)helmets=PilotHelmets.choices();
        else if(page==9)entryTracks=music.songNames();
        else if(selected==Library.MUSIC)music.reload();
        listScroll=0;
        pointAtRow(chosenRow());
        hits.clear();
    }
    private void pointAtRow(int index){
        listCursor=Mth.clamp(index,0,listSize()-1);
        if(library==Library.BADGES)card.select(listCursor);
        if(library==Library.RECIPES)previewOrder(listCursor);
        listScroll=Mth.clamp(listScroll,Math.max(0,listCursor-ROWS+1),listCursor);
        dirty=true;hover=-1;
    }
    private void selectRow(int index){
        pointAtRow(index);
        if(library==Library.BADGES){
            if(card.failed()){notice("team.invalid");return;}
        }else if(library==Library.RECIPES){recipeRow=index;focus=1;}
        else if(library==Library.SKINS)skin=skinList.get(index);
        else if(library==Library.MODELS)slim=index==1;
        else if(library==Library.HELMETS)helmet=helmets.get(index);
        else if(page==9)card.theme=listLabel(index);
        else {
            music.select(index);
            Network.send(Action.request(base,state.getLong("rev"),Action.TRACK,music.selectedKey()));
            TerminalAudio.waitForSync(base,music.selectedKey());return;
        }
        if(page==9&&!persistCard()||page==8&&!persistMember(false))return;
        closeList(false);
    }
    private void closeList(boolean cancel){
        if(cancel&&library==Library.RECIPES)previewOrder(recipeRow);
        if(cancel&&library==Library.BADGES)card.select(originalBadge);
        library=Library.MUSIC;
        listCursor=-1;hover=-1;dirty=true;hits.clear();
    }
    private boolean navigate(int step){
        clickSlot=-2;
        if(page==5||step==0)return false;
        if(typing)return true;
        age=Math.max(age,45);
        if(listCursor>=0){
            pointAtRow(Math.floorMod(listCursor+step,listSize()));
            return true;
        }
        if(presenting()||sending)return true;
        if(page==0||page==2){
            pick(cursor+step);
            scroll=Mth.clamp(scroll,Math.max(0,cursor-ROWS+1),cursor);
        }else{
            var rows=choices();
            if(rows.isEmpty())return false;
            focus=Math.floorMod(focus+step,rows.size());
        }
        hover=-1;dirty=true;
        return true;
    }
    private boolean activate(int step,boolean adjustment){
        if(presenting()||sending)return true;
        if(listCursor>=0){
            if(adjustment)return false;
            selectRow(listCursor);return true;
        }
        var rows=choices();
        if(focus>=rows.size())return false;
        var choice=rows.get(focus);
        if(adjustment&&!choice.adjustable)return false;
        dirty=true;
        choice.perform.accept(step);
        return true;
    }
    private void next(){
        if(presenting()||sending)return;
        if(page!=0&&page!=2){activate(1,false);return;}
        int index=stock.get(cursor);
        if(page==0){
            if(index<0){onClose();return;}
            for(int i=1;i<4;i++)if(slots[i]==index)slots[i]=-1;
            slots[0]=index;page(1);return;
        }
        if(index==-2){previousBay();return;}
        slots[bay]=index;
        if(bay==3)standby(2);else manual(bay+1,false);
    }
    private void previousBay(){
        if(bay==1){page(0);return;}
        manual(bay-1,false);
    }
    private void settings(int next){
        prior=page;priorFocus=focus;priorSlot=stock.get(cursor);priorScroll=scroll;priorBay=bay;
        page(next);
    }
    private void back(){
        if(listCursor>=0){closeList(true);return;}
        if(page==8){finishMember(false);return;}
        if(page==9){saveCard();return;}
        if(page==0){onClose();return;}
        if(page==ADVANCED||page==LAYOUT){bay=0;page(6);return;}
        if(page==4||page==6||page==WORKSHOP){
            bay=priorBay;
            page(prior);focus=priorFocus;
            if(page==0||page==2){
                int previous=stock.indexOf(priorSlot);
                if(previous>=0){pick(previous);scroll=Mth.clamp(priorScroll,Math.max(0,cursor-ROWS+1),cursor);}
            }
            return;
        }
        if(page==2&&bay>1){previousBay();return;}
        if(page==3&&standbyFrom==2){manual(3,false);return;}
        page(switch(page){
            case 1 -> 0;
            case PREPARE -> 1;
            case 7,SOLO -> PREPARE;
            case MEMBERS -> 7;
            case MULTI -> SOLO;
            case 2 -> squad?7:MULTI;
            case 3 -> standbyFrom;
            default -> 0;
        });
    }
    private boolean damaged(){return preview!=null&&preview.getTags().contains("sortie.damaged");}
    private void repair(){if(damaged())send(Action.REPAIR,stock.get(cursor),0);}
    private void workshopName(FlightOverlay layer){
        int x=81,y=53;
        String title=workpiece.getType().getDescription().getString();
        String id=Vehicles.key(workpiece),key=id.replace(':','.');
        if(!Vehicles.superb(workpiece))title=Component.translatableWithFallback(key,id.substring(id.indexOf(':')+1).toUpperCase(Locale.ROOT)).getString();
        layer.rect(x,y-16,1,20,WHITE);layer.badge(x+10,y-15,Vehicles.kind(workpiece));
        layer.text(title,x+34,y,17,WHITE);
        layer.rect(x+43+layer.width(title,17),y-16,1,20,WHITE);
    }
    private void paint(){
        hits.clear();hud.begin();
        hud.vignette();
        if(watchingAssembly()&&!workshopReturn){
            workshopName(hud);
            if(reveal<0){
                float u=run.progress(minecraft.level.getGameTime(),0);
                hud.rect(80,637,245,2,0x778f9ca4);hud.rect(80,637,(int)(245*u),2,BLUE);
                int index=u<.28?0:u<.54?1:u<.79?2:3;
                String phase=workpiece!=null&&Vehicles.key(workpiece).equals("ywzj_vehicle:hiace")
                        ?"assembly.van."+(u<.103f?0:u>=.953f?9:1+Math.min(7,(int)((u-.103f)*8/.85f)))
                        :"assembly."+index;
                hud.text(tr(phase)+"   "+(int)(u*100)+"%",80,628,15,WHITE);
                action(80,"Esc",tr("leaveWork"),this::onClose);
            }
            hud.commit();dirty=false;return;
        }
        String headline=switch(page){
            case 0 -> shown()!=null&&kind(stock.get(cursor)).equals("AIRPLANE")?menu("aircraft"):menu("vehicle");
            case 1 -> menu("equipment");
            case 2 -> menu("additional");
            case 3 -> menu("standby");
            case 4 -> menu(listCursor>=0?"tracks":"audio");
            case 6 -> menu("base");
            case ADVANCED -> menu("advanced");
            case LAYOUT -> menu("layout");
            case 9 -> menu(listCursor<0?"team":library==Library.BADGES?"badges":"entranceMusic");
            case 8 -> "0"+(personnel+1)+"   /   "+menu(listCursor<0?"ai":library==Library.MODELS?"models":library==Library.HELMETS?"helmets":"skins");
            case PREPARE -> menu("prepare");
            case SOLO -> menu("alone");
            case MULTI -> menu("multi");
            case MEMBERS -> menu("members");
            case WORKSHOP -> menu("workshop");
            default -> menu("formation");
        };
        hud.rect(80,36,1,20,WHITE);hud.text(headline,89,52,18,WHITE);hud.rect(97+hud.width(headline,18),36,1,20,WHITE);
        String pilot=minecraft.player.getGameProfile().getName();
        if(page!=8&&page!=2)hud.text(pilot,1216-hud.width(pilot,16),87,16,WHITE);
        int y=100,slot=stock.get(cursor);
        if(page==0||page==2){
            hud.text(page==0?"≡   "+menu("owned"):"≡  "+menu("bay")+" 0"+(bay+1),102,94,14,WHITE);
            int rows=ROWS;
            scroll=Math.max(0,Math.min(scroll,stock.size()-rows));
            hud.rect(71,100,3,rows*28,0x44394450);
            hud.rect(71,100+scroll*rows*28/stock.size(),3,Math.min(rows*28,rows*rows*28/stock.size()),0x99c0ccda);
            for(int i=scroll;i<Math.min(scroll+rows,stock.size());i++,y+=28){
                int j=i;row(y,designation(stock.get(i)),cursor==i,stock.get(i),()->clickVehicle(j));
            }
            if(page==0||slot>=0)describe(slot);
            else hud.briefing(tr(slot==-2?"hint.previous":"hint.unused"));
        }else if(listCursor>=0){
            paintList();
        }else{
            if(page==LAYOUT)planView();
            var entries=choices();
            for(int i=0;i<entries.size();i++){
                var entry=entries.get(i);
                int index=i;
                row(entry.y,entry.text,focus==i,()->{focus=index;activate(1,false);});
            }
            String hint=entries.get(focus).hint();
            if(page==8&&frame>=23&&frame<82)hud.briefing(currentPilot().call(personnel)+"    /    "+tr("meet."+(personnel-1)));
            else if(page==4&&music.failed&&focus==1)hud.briefing(tr("badfile"));
            else if(hint.equals("launch")&&Arrays.stream(slots).filter(i->i>=0).count()==1)
                hud.briefing(tr("hint.single"));
            else hud.briefing(tr("hint."+hint));
            if(page==1&&preview!=null){
                hud.rect(80,100,3,20,BLUE);
                hud.text(menu("prop"),94,116,17,WHITE);
                hud.text(tr("modSupport",Vehicles.superb(preview)?tr("superb"):tr("limitless")),80,226,15,MUTED);
            }else if(page==4&&!music.playing.isEmpty()){
                hud.text(hud.trim(trackName(music.playing),15,390),80,296,15,MUTED);
            }else if(page==ADVANCED&&bays[bay]!=null)
                hud.text(bays[bay].offset.toShortString()+"   /   "+bays[bay].route.size(),96,394,16,WHITE);
        }
        if(page==WORKSHOP)paintOrder();
        else if(page==9){
            card.title(hud,cardX(),CARD_Y,Math.max(1,(int)Arrays.stream(slots).filter(i->i>=0).count()),pilot);
        }else if(page==8){
            String name=currentPilot().call(personnel);
            hud.text(hud.trim("0"+(personnel+1)+"    AI    "+name,16,225),880,130,16,BLUE);
        }else if(page==3||page==7||page==MEMBERS)flightList();
        else if(shown()!=null&&page!=4&&!editingSite()&&page!=7&&page!=WORKSHOP)details(shown(),preview==null?slots[0]:slot);
        int x=80;
        x=action(x,"Enter",tr(page==3&&focus==0?"launch":page==0&&slot<0?"allow":"ok"),this::next);
        x=action(x,"Esc",tr("return"),this::back);
        if(page==0){
            if(damaged())x=action(x,"X",tr("repair"),this::repair);
            x=action(x,"C",tr("workshop"),this::workshop);
            if(state.getBoolean("manage"))x=action(x,"B",tr("edit"),()->settings(6));
        }
        if(page!=4&&!editingSite()&&page!=8&&page!=9&&page!=WORKSHOP)x=action(x,"M",tr("music"),()->settings(4));
        hud.text(tr("nav")+(library==Library.RECIPES?"    "+tr("filter.keys"):"")+(listCursor<0&&(page==4||editingSite()||page==8||page==9)&&choices().get(focus).adjustable?"     "+tr("adjust"):""),x,682,15,MUTED);
        if(age<alertUntil){
            int span=hud.width(alert,17);
            hud.rect(628-span/2,632,span+24,28,0xda15232b);
            hud.text(alert,640-span/2,652,17,0xffffd490);
        }
        hud.commit();dirty=false;
    }
    // The item is drawn in GuiGraphics, the PNG and lettering in the HUD.
    // Both passes share the same anchor beyond the last column of the picker.
    private int cardX(){return listCursor>=0?412:88;}
    private static final int CARD_Y=424;

    private void paintList(){
        int count=listSize(),chosen=chosenRow();
        if(count>ROWS){
            int span=ROWS*28,thumb=Math.max(6,span*ROWS/count);
            hud.rect(71,100,3,span,0x44394450);
            hud.rect(71,100+(span-thumb)*listScroll/(count-ROWS),3,thumb,0x99c0ccda);
        }
        for(int i=listScroll;i<Math.min(count,listScroll+ROWS);i++){
            int index=i,y=100+28*(i-listScroll);
            boolean selected=i==listCursor;
            row(y,library==Library.MUSIC?modeLabel(listLabel(i)):listLabel(i),selected,()->selectRow(index));
            int ink=selected?INK:BLUE;
            if(i==chosen)hud.rect(80,y+2,3,23,ink);
            if(page==4&&music.audible(i)){
                hud.rect(86,y+12,2,7,ink);
                hud.rect(89,y+7,2,12,ink);
                hud.rect(92,y+10,2,9,ink);
            }
        }
        if(library==Library.RECIPES){
            // Append selectors after list hits so hover indices continue to address visible rows.
            filterBar(80,165,label("filter."+catalog.type()),false);
            filterBar(251,194,label(catalog.source()),true);
            hud.text(Integer.toString(count),455,85,15,BLUE);
        }
        if(page!=4){hud.briefing(library==Library.MUSIC?modeLabel(listLabel(listCursor)):listLabel(listCursor));return;}
        if(music.failed)hud.text(tr("badfile"),80,608,16,WHITE);
        else hud.briefing(tr("hint.playlist"));
        if(!music.playing.isEmpty())hud.text(hud.trim(trackName(music.playing),15,502),80,622,15,MUTED);
    }
    private static String trackName(String name){return name.replaceFirst("(?i)\\.ogg$","");}
    private String modeLabel(String s){
        return switch(s){
            case "off","random" -> label(s);
            case "disc" -> label("discMode");
            default -> trackName(s);
        };
    }
    private int hit(double x,double y){
        for(int i=0;i<hits.size();i++)if(hits.get(i).inside(x*1280./width,y*720./height))return i;
        return -1;
    }
    private void wipe(GuiGraphics g,float t){
        int edge=(int)(width*(1.28-Mth.clamp(t/5.6f,0,1)*1.5));
        int cell=Math.max(8,width/25);
        for(int i=0;i<width&&i<edge+cell*3;i+=cell){
            float a=Mth.clamp((edge+cell*3-i)/(float)(cell*3),0,1);
            for(int j=0;j<height;j+=cell){
                int seed=Math.abs((i*781+j*131)^((j+i)*31))%31;
                int rgb=0x060d15+(seed/2)*0x10101;
                g.fill(i,j,i+cell,j+cell,((int)(a*255)<<24)|rgb);
                g.fill(i,j,i+cell,j+1,((int)(a*43)<<24)|0xa0cdd9);
                g.fill(i,j,i+1,j+cell,((int)(a*37)<<24)|0xbce1f8);
                if(seed%3==0)for(int k=2;k<cell;k+=3)g.fill(i,j+k,i+cell,j+k+1,((int)(a*22)<<24)|0x789ab5);
            }
            if(i>edge&&i<edge+cell*2)g.fill(i,0,i+cell,height,0x2977c7b5);
        }
    }
    @Override public void render(GuiGraphics g,int mx,int my,float dt){
        renderMenu(g,mx,my,dt);
        com.kltyton.sortie.voice.RadioHud.overlay(g);
    }
    private void portraitLine(GuiGraphics g,float dt){
        int who=actor();
        boolean lead=playerWalk();
        if(!lead&&who==0)return;
        double t=frame+dt-(lead?27:walkUntil+23);
        if(t<0||t>48)return;
        String line=lead?tr("meet.lead"):currentPilot().call(who)+"    /    "+tr("meet."+(who+2));
        if(dialogue==null)dialogue=new FlightOverlay(true,"dynamic/pilot_caption");
        if(!line.equals(portraitLine)){
            portraitLine=line;
            dialogue.begin();
            dialogue.text(dialogue.trim(line,15,740),80,42,15,WHITE);
            dialogue.commit();
        }
        g.pose().pushPose();
        g.pose().translate(0,height*558/720f,0);
        dialogue.dissolve(g,width,height,(float)Math.min(1,Math.min(t/4,(48-t)/7)));
        g.pose().popPose();
    }
    private void renderMenu(GuiGraphics g,int mx,int my,float dt){
        if(presenting()){
            lastX=mx;lastY=my;
            portraitLine(g,dt);
            return;
        }
        if(page==5){
            // No inventory rebuild, full-screen raster or texture upload while boarding.
            var skip=FlightClient.KEYS[0];
            String binding=skip.isUnbound()||skip.matches(GLFW.GLFW_KEY_SPACE,0)||skip.matches(GLFW.GLFW_KEY_ESCAPE,0)
                    ? "" : " / "+skip.getTranslatedKeyMessage().getString();
            g.drawString(minecraft.font,tr("takeover",binding),width/16,height*19/20,WHITE,false);
            return;
        }
        if(hud==null){hud=new FlightOverlay();dirty=true;}
        if(watchingAssembly()){
            // Only upload a new HUD when there will be pixels on screen.
            float t=reveal>=0?reveal+dt:(float)(minecraft.level.getGameTime()-run.finish())+dt;
            if(t>=-34&&t<224){
                double dim=Mth.smoothstep(Mth.clamp((t+34)/38.,0,1))
                        *(1-Mth.smoothstep(Mth.clamp((t-13)/188.,0,1)));
                g.fill(0,0,width,height,((int)(109*dim)<<24)|0x070e17);
            }
            if(reveal>=0){
                // Render only a small strip during the uncaptioned middle
                // shot. The title fade itself needs no raster or upload.
                if(reveal>=154&&workshopTitle==null){
                    workshopTitle=new FlightOverlay(true);
                    workshopTitle.begin();workshopName(workshopTitle);workshopTitle.commit();
                }
                if(reveal>=211&&(!workshopReturn||dirty)){
                    prepareSelection();
                    paint();
                    dirty=false;
                }
                // Ignore movement over the hidden controls. Only fresh
                // input may change the selection once it is visible.
                lastX=mx;lastY=my;
                if(workshopTitle!=null&&reveal>=240){
                    double enter=Mth.smoothstep(Mth.clamp((t-240)/18.,0,1));
                    double leave=Mth.smoothstep(Mth.clamp((Workshop.REVEAL_TICKS-t)/15.,0,1));
                    workshopTitle.dissolve(g,width,height,(float)(enter*leave));
                }
                return;
            }
            if(dirty)paint();
            hud.show(g,width,height,1);
            return;
        }
        if(!typing&&(mx!=lastX||my!=lastY)){
            lastX=mx;lastY=my;
            int over=hit(mx,my);
            if(hover!=over){
                hover=over;dirty=true;
                if(listCursor>=0){
                    if(over>=0&&over<Math.min(ROWS,listSize())){
                        listCursor=listScroll+over;
                        if(library==Library.BADGES)card.select(listCursor);
                        if(library==Library.RECIPES)previewOrder(listCursor);
                    }
                }else if(over>=0&&over<choices().size())focus=over;
            }
        }
        if(dirty){paint();dirty=false;}
        float time=age+dt;
        if(time<10){wipe(g,time-3.6f);return;}
        // Let the hoods start closing before the standby roster comes in.
        // An intentional input can bring up the controls immediately.
        if(apron!=null&&!earlyMenu&&frame<3){
            int alpha=(int)(105*(1-Mth.clamp((frame+dt)/3f,0,1)));
            g.fill(0,0,width,height,(alpha<<24)|0xc7d5df);
            return;
        }
        int delay=page==2?unlockAt:apron!=null&&!earlyMenu?51:3;
        float intro=Math.min((time-38)/6,(frame+dt-delay)/6);
        if(workshopReturn&&frame<21){
            hud.dissolve(g,width,height,(float)Mth.smoothstep(Mth.clamp((frame+dt)/21.,0,1)));
        }else hud.show(g,width,height,Mth.clamp(intro,0,1));
        if(page==9&&intro>.4)card.item(g,width,height,cardX(),CARD_Y);
    }
    @Override public boolean mouseClicked(double x,double y,int key){
        if(apron!=null&&!earlyMenu&&frame<51&&key==0){earlyMenu=true;return true;}
        if(page==5&&FlightClient.KEYS[0].matchesMouse(key)){onClose();return true;}
        if(watchingAssembly()&&reveal>=0){if(key==0||FlightClient.KEYS[0].matchesMouse(key))skipAssembly();return true;}
        if(typing){typing=false;dirty=true;if(page==9)persistCard();else if(page==8)persistMember(false);if(key!=0)return true;}
        if(key==1&&page!=5){back();return true;}
        if(key!=0)return false;
        if(age<38){age=45;return true;}
        if(presenting()||sending)return true;
        int index=hit(x,y);
        if(index<0){clickSlot=-2;return false;}
        dirty=true;hits.get(index).run.run();return true;
    }
    protected boolean wheel(double amount){
        if(apron!=null)earlyMenu=true;
        return watchingAssembly()||navigate(-(int)Math.signum(amount));
    }
    @Override public boolean keyPressed(int key,int scan,int mod){
        if(apron!=null)earlyMenu=true;
        if(watchingAssembly()){
            if(reveal>=0&&(key==GLFW.GLFW_KEY_SPACE||key==GLFW.GLFW_KEY_ENTER||FlightClient.KEYS[0].matches(key,scan)||key==GLFW.GLFW_KEY_ESCAPE))skipAssembly();
            else if(key==GLFW.GLFW_KEY_ESCAPE)onClose();
            return true;
        }
        if(typing)return editCall(key);
        if(sending)return true;
        boolean enter=key==GLFW.GLFW_KEY_ENTER||key==GLFW.GLFW_KEY_KP_ENTER||key==GLFW.GLFW_KEY_SPACE;
        if(page==5){
            if(key==GLFW.GLFW_KEY_SPACE||FlightClient.KEYS[0].matches(key,scan)||key==GLFW.GLFW_KEY_ESCAPE){onClose();return true;}
            return false;
        }
        if(listCursor>=0){
            if(library==Library.RECIPES){
                switch(key){
                    case GLFW.GLFW_KEY_LEFT,GLFW.GLFW_KEY_RIGHT -> {filterOrders(false,key==GLFW.GLFW_KEY_LEFT?-1:1);return true;}
                    case GLFW.GLFW_KEY_Q,GLFW.GLFW_KEY_E -> {filterOrders(true,key==GLFW.GLFW_KEY_Q?-1:1);return true;}
                }
            }
            switch(key){
                case GLFW.GLFW_KEY_HOME -> {pointAtRow(0);return true;}
                case GLFW.GLFW_KEY_END -> {pointAtRow(listSize()-1);return true;}
                case GLFW.GLFW_KEY_PAGE_UP -> {pointAtRow(listCursor-ROWS);return true;}
                case GLFW.GLFW_KEY_PAGE_DOWN -> {pointAtRow(listCursor+ROWS);return true;}
            }
        }
        if(key==GLFW.GLFW_KEY_DOWN||key==GLFW.GLFW_KEY_UP)return navigate(key==GLFW.GLFW_KEY_UP?-1:1);
        if(key==GLFW.GLFW_KEY_LEFT||key==GLFW.GLFW_KEY_RIGHT)
            return activate(key==GLFW.GLFW_KEY_LEFT?-1:1,true);
        hover=-1;dirty=true;
        if(key==GLFW.GLFW_KEY_ESCAPE){back();return true;}
        if(presenting())return true;
        if(enter){age=Math.max(age,45);next();return true;}
        if(key==GLFW.GLFW_KEY_C&&page==0){workshop();return true;}
        if(key==GLFW.GLFW_KEY_X&&page==0){repair();return true;}
        if(key==GLFW.GLFW_KEY_B&&page==0&&state.getBoolean("manage")){settings(6);return true;}
        if(key==GLFW.GLFW_KEY_M&&page!=WORKSHOP&&!editingSite()&&page!=8&&page!=9){if(page==4)back();else settings(4);return true;}
        return super.keyPressed(key,scan,mod);
    }
}

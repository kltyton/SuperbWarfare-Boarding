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
    final DeckMusic music=FlightClient.music();
    public final BlockPos base;
    private CompoundTag state;
    private ApronFormation apron;
    private int[] slots;
    private int page,age,frame,bay,cursor,scroll,prior;
    private static final int ROWS=14;
    private int focus,priorFocus,priorSlot,priorScroll,priorBay,lastX=-1,lastY=-1;
    private int after=-1,auto=-1;
    private int musicCursor=-1,musicScroll;
    private Entity preview;
    protected HangarScreen(CompoundTag n){
        super(Component.translatable("block.sortie.control_center"));
        base=BlockPos.of(n.getLong("pos"));
        if(n.getBoolean("taxiView")){depart();return;}
        update(n);
    }
    private static String tr(String key,Object... args){return Component.translatable("sortie."+key,args).getString();}
    private String label(String key,Object... args){return DeckLabels.label(music.localized,key,args);}
    private String menu(String key){return label("menu."+key);}
    public void update(CompoundTag n){
        var mc=Minecraft.getInstance();
        dirty=true;
        if(chosenBay>0){bay=chosenBay;chosenBay=0;}
        if(closeConfirmed){closeConfirmed=false;onClose();return;}
        apron=null;
        state=n; slots=n.getIntArray("slots");
        stock.clear();Arrays.fill(instances,null);
        for(int i=0;i<4;i++){
            bays[i]=n.contains("bay"+i)?Berth.read(n.getCompound("bay"+i)):null;
            formation[i]=Vehicles.create(mc.level,n.getCompound("shown"+i),base,bays[i]);
        }
        for(int i=0;i<54;i++)if(n.contains("item"+i))stock.add(i);
        stock.add(-1);
        var data=NonNullList.withSize(1,ItemStack.EMPTY);Platform.load(n,data,mc.level);music.init(data.get(0));
        if(after>=0){int target=after;after=-1;page(target);}
        refresh();
        if(auto>=0)fill();
        if(page==3&&apron==null)stage();
    }
    private void refresh(){
        cursor=Math.max(0,stock.indexOf(slots[bay]));
        scroll=Math.max(0,cursor-2);preview=instance(stock.get(cursor));
    }
    private Entity instance(int i){
        if(i<0)return null;
        if(instances[i]==null){
            var berth=bays[bay]==null?bays[0]:bays[bay];
            var vehicle=Vehicles.create(Minecraft.getInstance().level,state.getCompound("item"+i),base,berth);
            if(vehicle!=null)ApronFormation.fitPreview(vehicle,base,berth);
            instances[i]=vehicle;
        }
        return instances[i];
    }
    private Entity shown(){
        if(page==5&&Vehicles.isVehicle(minecraft.player.getVehicle()))return minecraft.player.getVehicle();
        if(page==3||page==7||page==2&&frame<91)return formation[0];
        return preview;
    }
    private void send(int op,int id,int param){
        Network.send(new Action(base,state.getLong("rev"),op,bay,id,param));
    }
    private void stage(){
        var models=new Entity[4];
        for(int i=0;i<models.length;i++)if(formation[i]!=null)
            models[i]=Vehicles.create(minecraft.level,state.getCompound("shown"+i),base,bays[i]);
        apron=ApronFormation.arrange(base,bays,models);
    }
    private void page(int next){
        dirty=true;previousPage=page;page=next;frame=0;
        focus=page==4?1:0;musicCursor=-1;hover=-1;hits.clear();
        apron=null;
        if(page==3)stage();
        if(page==4)return;
        if(page==0||page==3||page==7)bay=0;
        if(page==2&&bay==0)bay=1;
        if(page==2&&previousPage!=7)frame=99;
        Arrays.fill(instances,null);refresh();
    }
    private void pick(int row){
        int next=Mth.clamp(row,0,stock.size()-1);
        if(next==cursor)return;
        // Browsing replaces the subject, never the dolly clock or HUD fade.
        cursor=next;preview=instance(stock.get(cursor));dirty=true;
    }
    private void confirm(int target){
        int index=stock.get(cursor);
        if(index==slots[bay]){if(target>=0)page(target);return;}
        after=target;send(Action.SELECT,index,0);
    }
    private void fill(){
        while(auto<4){
            int i=auto++;
            if(bays[i]==null||slots[i]>=0)continue;
            for(int id:stock)if(id>=0&&Arrays.stream(slots).noneMatch(s->s==id)){
                var v=Vehicles.create(minecraft.level,state.getCompound("item"+id),base,bays[i]);
                if(v==null||!VehicleGeometry.clear(v,bays[i],base,true)||!Vehicles.safe(v))continue;
                bay=i;send(Action.SELECT,id,0);return;
            }
        }
        auto=-1;page(3);
    }
    public void depart(){
        page=5;age=45;frame=0;apron=null;hits.clear();
    }
    public void drawScene(Scene scene){
        if(page==5)return;
        if(apron!=null){
            scene.flightLine(apron);
            return;
        }
        for(int i=0;i<4;i++){
            var v=(page!=3&&i==bay&&bays[i]!=null&&!(page==2&&frame<91))?preview:formation[i];
            if(i==bay&&(page==0||page==2&&frame>=91))v=rig.display(v,scene.camera());
            if(v!=null)scene.parked(v,page,frame,i==0);
        }
    }
    @Override public final boolean isPauseScreen(){return false;}
    @Override public void tick(){
        if(minecraft.level==null||minecraft.player==null||!minecraft.player.isAlive()||
                page!=5&&(!(minecraft.level.getBlockEntity(base) instanceof Hangar)||minecraft.player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(base))>=64)){
            onClose();return;
        }
        age++;frame++;
        if(age==alertUntil||page==4&&age%20==0)dirty=true;
        if(page==5&&(frame>600||frame>45&&!minecraft.player.isPassenger())){onClose();return;}
        if(after>=0&&frame%50==0)after=-1;
        if(!FlightClient.retained(music))music.tick();
        GroundCrew.tick(shown(),frame,page,age);
        var focus=bays[bay]==null?bays[0]:bays[bay];
        if(apron!=null)rig.standby(apron,frame);
        else rig.tick(shown(),page,frame,focus==null?null:focus.at(base),focus==null?0:focus.facing.toYRot());
    }
    @Override public void removed(){rig.restore();if(!FlightClient.retained(music)){music.stop();GroundCrew.end();}hud=null;super.removed();}
    @Override public void onClose(){if(page==5)FlightClient.skip();super.onClose();}
    private FlightOverlay hud;
    private String alert="";
    private int alertUntil,hover=-1,chosenBay,previousPage;
    private boolean dirty=true;
    private final List<Hit> hits=new ArrayList<>();
    private record Hit(int x,int y,int w,int h,Runnable run){
        boolean inside(double a,double b){return a>=x&&a<x+w&&b>=y&&b<y+h;}
    }
    public boolean ownsCamera(net.minecraft.world.entity.Entity e){return rig.owns(e);}
    public double lens(){return apron!=null?rig.standbyLens():page==5?48:page==1?41:page==2&&frame<87?39:page==3?43:page==7?40:43;}
    public void notice(String key){
        if(page==5)return;
        alert=tr(key);alertUntil=age+65;dirty=true;closeConfirmed=false;chosenBay=0;auto=after=-1;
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
        String path=id(i);
        if(path.contains("boat")||path.contains("ship"))return "BOAT";
        return switch(path.substring(path.indexOf(':')+1)){
            case "j10c","j36","rafale","z10","ah64d","a_10a","j_16","ac_130h","kv_16","tom_6","ju_87","ah_6","mi_28","kirov","air_sheep","happiest_ghast" -> "AIRPLANE";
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
            hud.text(i==0?"01   "+minecraft.player.getGameProfile().getName():"0"+(i+1)+"   "+menu("uncrewed"),966,y,14,i==0?BLUE:WHITE);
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
                hud.text(i==0?"01   "+minecraft.player.getGameProfile().getName():"0"+(i+1)+"   "+menu("uncrewed"),963,522+i*23,14,i==bay?BLUE:WHITE);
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
    private void editBay(int op){
        send(op,0,0);
        if(op!=Action.CLEAR)onClose();
    }
    private void changeBay(int direction){
        bay=Math.floorMod(bay+direction,bays.length);
        Arrays.fill(instances,null);refresh();
    }
    // Rendering, clicking and keyboard activation all use this same order.
    private List<Choice> choices(){
        return switch(page){
            case 1 -> List.of(
                option(135,menu("formation"),"formation",()->page(7)),
                option(163,menu("vehicle"),"vehicle",()->page(0)));
            case 7 -> List.of(
                option(100,menu("additional"),"additional",()->page(2)),
                option(128,menu("auto"),"auto",()->{auto=1;fill();}),
                option(156,menu("ready"),"ready",()->page(3)),
                option(184,menu("solo"),"solo",this::solo));
            case 3 -> List.of(
                option(100,menu("launch"),"launch",()->send(Action.LAUNCH,0,0)),
                option(128,menu("vehicle"),"vehicle",()->page(0)),
                option(156,menu("equipment"),"equipment",()->page(1)),
                option(184,menu("formation"),"formation",()->page(7)),
                option(212,menu("leave"),"leave",this::onClose));
            case 4 -> List.of(
                option(100,label("swapdisc"),"disc",()->send(Action.DISC,0,0)),
                option(128,label("playlist",modeLabel(music.label())),"playlist",this::openTracks),
                setting(156,label("volume",music.volume()),"volume",music::adjustVolume),
                setting(200,label("crewVoice",label("vo."+GroundCrew.preference())),"voice",music::cycleVoice),
                setting(232,menu(music.localized?"localized":"mixed"),"language",d->music.toggleLabels()));
            case 6 -> List.of(
                setting(100,label("bay",bay+1),"bay",this::changeBay),
                option(128,label("edit."+Action.MARK),"mark",()->editBay(Action.MARK)),
                option(156,label("edit."+Action.ROUTE),"route",()->editBay(Action.ROUTE)),
                option(184,label("edit."+Action.CLEAR),"clear",()->editBay(Action.CLEAR)),
                setting(212,label("access."+state.getInt("access")),"access",d->send(Action.ACCESS,0,d)),
                setting(240,label(state.getBoolean("outline")?"boundsOn":"boundsOff"),"bounds",d->send(Action.OUTLINE,0,0)),
                option(268,label("area"),"area",()->editBay(Action.AREA)),
                option(296,label("pick"),"pick",()->editBay(Action.PICK)),
                setting(324,label(state.getBoolean("manual")?"intakeManual":"intakeAuto"),"intake",d->send(Action.INTAKE,0,0)),
                option(352,label("resetArea"),"resetArea",()->send(Action.RESET_AREA,0,0)));
            default -> List.of();
        };
    }
    private void openTracks(){
        musicScroll=0;
        pointAtTrack(music.selectedRow());
        hits.clear();
    }
    private void pointAtTrack(int index){
        musicCursor=Mth.clamp(index,0,music.rows()-1);
        musicScroll=Mth.clamp(musicScroll,Math.max(0,musicCursor-ROWS+1),musicCursor);
        dirty=true;hover=-1;
    }
    private void chooseTrack(int index){
        pointAtTrack(index);
        music.select(index);
    }
    private boolean navigate(int step){
        if(page==5||step==0)return false;
        age=Math.max(age,45);
        if(musicCursor>=0){
            pointAtTrack(Math.floorMod(musicCursor+step,music.rows()));
            return true;
        }
        if(page==2&&frame<91)frame=98;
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
        if(musicCursor>=0){
            if(adjustment)return false;
            chooseTrack(musicCursor);return true;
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
        if(page==0)confirm(stock.get(cursor)<0?-1:1);
        else if(page==2)confirm(3);
        else activate(1,false);
    }
    private void settings(int next){
        prior=page;priorFocus=focus;priorSlot=stock.get(cursor);priorScroll=scroll;priorBay=bay;
        page(next);
    }
    private void back(){
        if(musicCursor>=0){
            musicCursor=-1;focus=1;hover=-1;dirty=true;hits.clear();return;
        }
        if(page==0){onClose();return;}
        if(page==4||page==6){
            bay=priorBay;
            page(prior);
            focus=priorFocus;
            if(page==0||page==2){
                int previous=stock.indexOf(priorSlot);
                if(previous>=0){pick(previous);scroll=Mth.clamp(priorScroll,Math.max(0,cursor-ROWS+1),cursor);}
            }
            return;
        }
        page(switch(page){case 7 -> 1;case 2 -> 7;case 1 -> 0;default -> 7;});
    }
    private void solo(){
        if(slots[1]<0&&slots[2]<0&&slots[3]<0){page(3);return;}
        after=3;send(Action.SOLO,0,0);
    }
    private void chooseBay(){
        confirm(-1);chosenBay=bay%3+1;
        if(stock.get(cursor)==slots[bay]){bay=chosenBay;chosenBay=0;page(2);}
    }
    private void display(){
        if(preview!=null&&preview.getTags().contains("sortie.damaged"))send(Action.REPAIR,stock.get(cursor),0);
        else if(stock.get(cursor)==slots[bay])onClose();
        else {closeConfirmed=true;confirm(-1);}
    }
    private boolean closeConfirmed;
    private void paint(){
        hits.clear();hud.begin();
        hud.vignette();
        String headline=switch(page){
            case 0 -> shown()!=null&&kind(stock.get(cursor)).equals("AIRPLANE")?menu("aircraft"):menu("vehicle");
            case 1 -> menu("equipment");
            case 2 -> menu("additional");
            case 3 -> menu("standby");
            case 4 -> menu(musicCursor>=0?"tracks":"audio");
            case 6 -> menu("base");
            default -> menu("formation");
        };
        hud.rect(80,36,1,20,WHITE);hud.text(headline,89,52,18,WHITE);hud.rect(97+hud.width(headline,18),36,1,20,WHITE);
        String pilot=minecraft.player.getGameProfile().getName();
        hud.text(pilot,1216-hud.width(pilot,16),87,16,WHITE);
        int y=100,slot=stock.get(cursor);
        if(page==0||page==2){
            hud.text(page==0?"≡   "+menu("owned"):"≡  "+menu("bay")+" 0"+(bay+1),102,94,14,WHITE);
            int rows=ROWS;
            scroll=Math.max(0,Math.min(scroll,stock.size()-rows));
            hud.rect(71,100,3,rows*28,0x44394450);
            hud.rect(71,100+scroll*rows*28/stock.size(),3,Math.min(rows*28,rows*rows*28/stock.size()),0x99c0ccda);
            for(int i=scroll;i<Math.min(scroll+rows,stock.size());i++,y+=28){
                int j=i;row(y,designation(stock.get(i)),cursor==i,stock.get(i),()->pick(j));
            }
            if(page==0||slot>=0)describe(slot);
            else hud.briefing(tr("hint.unused"));
        }else if(musicCursor>=0){
            paintTracks();
        }else{
            var entries=choices();
            for(int i=0;i<entries.size();i++){
                var entry=entries.get(i);
                int index=i;
                row(entry.y,entry.text,focus==i,()->{focus=index;activate(1,false);});
            }
            String hint=entries.get(focus).hint();
            if(page==4&&music.failed&&focus==1)hud.briefing(tr("badfile"));
            else if(hint.equals("launch")&&Arrays.stream(slots).filter(i->i>=0).count()==1)
                hud.briefing(tr("hint.single"));
            else hud.briefing(tr("hint."+hint));
            if(page==1&&preview!=null){
                hud.rect(80,100,3,20,BLUE);
                hud.text(menu("prop"),94,116,17,WHITE);
                hud.text(tr("modSupport",Vehicles.superb(preview)?tr("superb"):tr("limitless")),80,226,15,MUTED);
            }else if(page==4&&!music.playing.isEmpty()){
                hud.text(hud.trim(trackName(music.playing),15,390),80,296,15,MUTED);
            }else if(page==6&&bays[bay]!=null)
                hud.text(bays[bay].offset.toShortString()+"   /   "+bays[bay].route.size(),96,394,16,WHITE);
        }
        if(page==3||page==7)flightList();
        else if(shown()!=null&&page!=4&&page!=6&&page!=7)details(shown(),preview==null?slots[0]:slot);
        int x=80;
        x=action(x,"Enter",tr(page==3&&focus==0?"launch":page==0&&slot<0?"allow":page==2?"ready":page==1&&focus==0?"formation":"ok"),this::next);
        x=action(x,"Esc",tr("return"),this::back);
        if(page==0){
            x=action(x,"X",tr(preview!=null&&preview.getTags().contains("sortie.damaged")?"repair":"display"),this::display);
            if(state.getBoolean("manage"))x=action(x,"B",tr("edit"),()->settings(6));
        }
        if(page==7)x=action(x,"S",tr("solo"),this::solo);
        if(page==2)x=action(x,"Tab",tr("nextBay",bay%3+2),this::chooseBay);
        if(page!=4&&page!=6)x=action(x,"M",tr("music"),()->settings(4));
        hud.text(tr("nav")+(musicCursor<0&&(page==4||page==6)&&choices().get(focus).adjustable?"     "+tr("adjust"):""),x,682,15,MUTED);
        if(age<alertUntil){
            int span=hud.width(alert,17);
            hud.rect(628-span/2,632,span+24,28,0xda15232b);
            hud.text(alert,640-span/2,652,17,0xffffd490);
        }
        hud.commit();dirty=false;
    }
    private void paintTracks(){
        int count=music.rows();
        if(count>ROWS){
            int span=ROWS*28,thumb=Math.max(6,span*ROWS/count);
            hud.rect(71,100,3,span,0x44394450);
            hud.rect(71,100+(span-thumb)*musicScroll/(count-ROWS),3,thumb,0x99c0ccda);
        }
        for(int i=musicScroll;i<Math.min(count,musicScroll+ROWS);i++){
            int index=i,y=100+28*(i-musicScroll);
            boolean selected=i==musicCursor;
            row(y,modeLabel(music.rowLabel(i)),selected,()->chooseTrack(index));
            int ink=selected?INK:BLUE;
            if(i==music.selectedRow())hud.rect(80,y+2,3,23,ink);
            if(music.audible(i)){
                hud.rect(86,y+12,2,7,ink);
                hud.rect(89,y+7,2,12,ink);
                hud.rect(92,y+10,2,9,ink);
            }
        }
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
        if(page==5){
            // No inventory rebuild, full-screen raster or texture upload while boarding.
            g.drawString(minecraft.font,tr("takeover"),width/16,height*19/20,WHITE,false);
            return;
        }
        if(hud==null){hud=new FlightOverlay();dirty=true;}
        if(mx!=lastX||my!=lastY){
            lastX=mx;lastY=my;
            int over=hit(mx,my);
            if(hover!=over){
                hover=over;dirty=true;
                if(musicCursor>=0){
                    if(over>=0&&over<Math.min(ROWS,music.rows()))musicCursor=musicScroll+over;
                }else if(over>=0&&over<choices().size())focus=over;
            }
        }
        if(dirty){paint();dirty=false;}
        float time=age+dt;
        if(time<10){wipe(g,time-3.6f);return;}
        if(page==2&&frame<91)return;
        if(apron!=null&&frame<6){wipe(g,frame+dt);return;}

        float intro=Math.min((time-38)/6,(frame+dt-(page==2?91:3))/6);
        hud.show(g,width,height,Mth.clamp(intro,0,1));
    }
    @Override public boolean mouseClicked(double x,double y,int key){
        if(key==1&&page!=5){back();return true;}
        if(key!=0)return false;
        if(age<38){age=45;return true;}
        if(page==2&&frame<91){frame=98;return true;}
        int index=hit(x,y);
        if(index<0)return false;
        dirty=true;hits.get(index).run.run();return true;
    }
    protected boolean wheel(double amount){
        return navigate(-(int)Math.signum(amount));
    }
    @Override public boolean keyPressed(int key,int scan,int mod){
        boolean enter=key==GLFW.GLFW_KEY_ENTER||key==GLFW.GLFW_KEY_KP_ENTER||key==GLFW.GLFW_KEY_SPACE;
        if(page==5){
            if(key==GLFW.GLFW_KEY_SPACE||key==GLFW.GLFW_KEY_K||key==GLFW.GLFW_KEY_ESCAPE){onClose();return true;}
            return false;
        }
        if(musicCursor>=0){
            switch(key){
                case GLFW.GLFW_KEY_HOME -> {pointAtTrack(0);return true;}
                case GLFW.GLFW_KEY_END -> {pointAtTrack(music.rows()-1);return true;}
                case GLFW.GLFW_KEY_PAGE_UP -> {pointAtTrack(musicCursor-ROWS);return true;}
                case GLFW.GLFW_KEY_PAGE_DOWN -> {pointAtTrack(musicCursor+ROWS);return true;}
            }
        }
        if(key==GLFW.GLFW_KEY_DOWN||key==GLFW.GLFW_KEY_UP)return navigate(key==GLFW.GLFW_KEY_UP?-1:1);
        if(key==GLFW.GLFW_KEY_LEFT||key==GLFW.GLFW_KEY_RIGHT)
            return activate(key==GLFW.GLFW_KEY_LEFT?-1:1,true);
        hover=-1;dirty=true;
        if(key==GLFW.GLFW_KEY_ESCAPE){back();return true;}
        if(page==2&&frame<91&&enter){frame=98;return true;}
        if(enter){age=Math.max(age,45);next();return true;}
        if(key==GLFW.GLFW_KEY_S&&page==7){solo();return true;}
        if(key==GLFW.GLFW_KEY_TAB&&page==2){chooseBay();return true;}
        if(key==GLFW.GLFW_KEY_X&&page==0){display();return true;}
        if(key==GLFW.GLFW_KEY_B&&page==0&&state.getBoolean("manage")){settings(6);return true;}
        if(key==GLFW.GLFW_KEY_M&&page!=6){if(page==4)back();else settings(4);return true;}
        return super.keyPressed(key,scan,mod);
    }
}

package com.kltyton.sortie.client;

import com.kltyton.sortie.Platform;
import com.kltyton.sortie.hangar.Discs;
import com.kltyton.sortie.voice.RadioFeed;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;
import static com.kltyton.sortie.client.FlightOverlay.*;

/** Eight equally spaced sectors. Inputs and painting share the same logical circle. */
final class RadioDial {
    private static final int CX=640,CY=324,INNER=108,OUTER=254,SECTORS=8;
    private static final int BACK=-2,NEXT=-3,SHARE=-4,DOWN=-5,UP=-6,OFF=-7;
    private record Choice(int row,ItemStack disc,String text,String source){
        boolean record(){return !disc.isEmpty();}
    }
    private final List<Choice> entries=new ArrayList<>();
    private final DeckMusic music;
    private List<ItemStack> discs=List.of();
    private int cursor,hover=-1;
    private boolean ready,shared;
    private String playing;
    private double aspect;
    private static String tr(String key,Object... args){
        return Component.translatable("sortie."+key,args).getString();
    }
    private static String title(String name){return name.replaceFirst("(?i)\\.ogg$","");}
    RadioDial(DeckMusic music){
        this.music=music;
        refresh();
        for(int i=0;i<entries.size();i++){
            var e=entries.get(i);
            if(active(e)||!music.active()&&e.row==music.selectedRow())cursor=i;
        }
    }
    private boolean active(Choice e){return e.record()?music.discActive(e.disc):music.audible(e.row);}
    private void refresh(){
        Choice prev=entries.isEmpty()?null:entries.get(cursor);
        discs=VehicleRadio.records();
        entries.clear();
        for(ItemStack stack:discs)entries.add(new Choice(-1,stack,Discs.title(stack),tr(Discs.cloud(stack)?"radio.net":"radio.disc")));
        if(music.rows()>3)entries.add(new Choice(0,ItemStack.EMPTY,tr("radio.random"),tr("radio.library")));
        for(int i=1;i<music.rows()-2;i++)
            entries.add(new Choice(i,ItemStack.EMPTY,title(music.rowLabel(i)),tr("radio.library")));
        if(entries.isEmpty())entries.add(new Choice(music.rows()-1,ItemStack.EMPTY,tr("radio.off"),tr("radio.library")));
        cursor=0;
        if(prev!=null)for(int i=0;i<entries.size();i++){
            var next=entries.get(i);
            if(prev.row==next.row&&(!prev.record()||Platform.same(prev.disc,next.disc)))cursor=i;
        }
    }
    boolean tick(int tick){
        var current=FlightDirector.station();
        String label=current==null?"":current.playing;
        boolean dirty=ready!=RadioFeed.ready()||shared!=RadioFeed.sharing()||!label.equals(playing);
        ready=RadioFeed.ready();shared=RadioFeed.sharing();playing=label;
        if(tick%6==0){
            var found=VehicleRadio.records();
            boolean changed=found.size()!=discs.size();
            for(int i=0;!changed&&i<found.size();i++)changed=!Platform.same(found.get(i),discs.get(i));
            if(changed){refresh();hover=-1;dirty=true;}
        }
        return dirty;
    }
    private int pages(){return (entries.size()+SECTORS-1)/SECTORS;}
    private int page(){return cursor/SECTORS;}
    private void pageBy(int step){
        cursor=Math.min(entries.size()-1,Math.floorMod(page()+step,pages())*SECTORS+cursor%SECTORS);
        hover=-1;
    }
    void scroll(int step){cursor=Math.floorMod(cursor+step,entries.size());hover=-1;}
    private int hit(double mx,double my,int width,int height){
        double unit=Math.min(width/800.,height/720.);
        double x=(mx-width*.5)/unit+640,y=(my-height*.5)/unit+360;
        double dx=x-CX,dy=y-CY,radius=Math.hypot(dx,dy);
        if(radius>=INNER&&radius<=OUTER){
            int index=page()*SECTORS+Math.floorMod((int)Math.round(Math.atan2(dx,-dy)*SECTORS/(2*Math.PI)),SECTORS);
            if(index<entries.size())return index;
        }
        if(radius<=100)return OFF;
        if(pages()>1&&Math.abs(dy)<=44&&Math.abs(dx)>=263&&Math.abs(dx)<334)return dx<0?BACK:NEXT;
        if(y>=613&&y<=655){
            if(x>=380&&x<=563)return SHARE;
            if(x>=577&&x<=703)return OFF;
            if(x>=717&&x<=900)return x<808?DOWN:UP;
        }
        return -1;
    }
    boolean hover(double mx,double my,int width,int height){
        int before=hover;
        hover=hit(mx,my,width,height);
        if(hover>=0)cursor=hover;
        return before!=hover;
    }
    private boolean broadcast(){
        var station=FlightDirector.station();
        return VehicleRadio.installed()&&RadioFeed.ready()&&station!=null&&station.shareable();
    }
    boolean click(double x,double y,int width,int height,int button){
        int action=hit(x,y,width,height);
        if(action==-1||button!=0)return false;
        if(action>=0)cursor=action;
        activate(action);
        return true;
    }
    private void activate(int action){
        switch(action){
            case BACK,NEXT -> pageBy(action==BACK?-1:1);
            case SHARE -> {if(broadcast())RadioFeed.share(!RadioFeed.sharing());}
            case UP,DOWN -> music.adjustVolume(action==UP?1:-1);
            case OFF -> music.select(music.rows()-1);
            default -> {
                Choice choice=entries.get(cursor);
                if(choice.record())music.fromBackpack(choice.disc);
                else music.select(choice.row);
            }
        }
    }
    boolean key(int key){
        switch(key){
            case GLFW.GLFW_KEY_UP,GLFW.GLFW_KEY_LEFT -> scroll(-1);
            case GLFW.GLFW_KEY_DOWN,GLFW.GLFW_KEY_RIGHT -> scroll(1);
            case GLFW.GLFW_KEY_PAGE_UP -> pageBy(-1);
            case GLFW.GLFW_KEY_PAGE_DOWN -> pageBy(1);
            case GLFW.GLFW_KEY_ENTER,GLFW.GLFW_KEY_KP_ENTER -> activate(cursor);
            case GLFW.GLFW_KEY_MINUS,GLFW.GLFW_KEY_KP_SUBTRACT -> activate(DOWN);
            case GLFW.GLFW_KEY_EQUAL,GLFW.GLFW_KEY_KP_ADD -> activate(UP);
            case GLFW.GLFW_KEY_SPACE -> activate(OFF);
            case GLFW.GLFW_KEY_V -> activate(SHARE);
            default -> {return false;}
        }
        return true;
    }
    private void button(FlightOverlay o,int x,int w,String label,boolean on,int color){
        o.rect(x,615,w,38,on?0xe2dfeff2:0xe413222c);
        o.centered(label,x+w/2,640,16,w-12,on?INK:color);
    }
    void paint(FlightOverlay o,int width,int height){
        aspect=(double)width/height;
        o.begin();o.vignette();
        o.rect(0,0,1280,720,0x5006141f);
        o.dialScale(aspect);
        o.centered(Component.translatable("key.sortie.radio").getString()+"    /    "+(page()+1)+"  ·  "+pages(),CX,40,17,550,WHITE);
        int offset=page()*SECTORS;
        for(int i=0;i<SECTORS;i++){
            int value=offset+i;
            boolean selected=value==cursor;
            double center=i*45;
            o.arc(CX,CY,INNER,OUTER,center-21.9,43.8,value>=entries.size()?0x6410202a:selected?0xf2e2f2f5:0xdf101e29);
            if(value>=entries.size())continue;
            Choice entry=entries.get(value);
            boolean live=active(entry);
            double a=Math.toRadians(center);
            int x=CX+(int)Math.round(178*Math.sin(a)),y=CY-(int)Math.round(178*Math.cos(a));
            if(selected||live)o.arc(CX,CY,OUTER+2,OUTER+6,center-21.9,43.8,live?0xff88f1bf:BLUE);
            o.centered(entry.source,x,y-13,12,104,selected?0xff3a6273:BLUE);
            o.centered(entry.text,x,y+10,16,117,selected?INK:WHITE);
            if(live){
                for(int k=0;k<5;k++){
                    int h=4+(k*7)%9;
                    o.rect(x-9+k*4,y+28-h,2,h,selected?INK:0xff88f1bf);
                }
            }
        }
        o.arc(CX,CY,0,101,0,360,0xf20d1c27);
        o.arc(CX,CY,99,101,0,360,hover==OFF?WHITE:0x778bc5d8);
        var current=FlightDirector.station();
        boolean song=!FlightDirector.teamPlaying().isEmpty();
        boolean live=current!=null&&current.active();
        o.centered(tr(song?"radio.entry":live?"radio.live":"radio.off"),CX,CY-37,14,150,BLUE);
        o.centered(live?title(current.playing):"—",CX,CY-4,18,174,WHITE);
        o.rect(CX-6,CY+23,12,12,hover==OFF?WHITE:0xbb88c5d1);
        if(pages()>1){
            for(int sign:new int[]{-1,1}){
                int x=CX+sign*292;
                boolean on=hover==(sign<0?BACK:NEXT);
                o.rect(x-21,CY-23,42,46,on?WHITE:0xbd10212c);
                o.centered(sign<0?"<":">",x,CY+8,24,38,on?INK:WHITE);
            }
        }
        var selected=entries.get(cursor);
        o.centered(selected.text,CX,602,17,675,WHITE);
        String share=tr(RadioFeed.sharing()?"radio.on":broadcast()?"radio.private":!VehicleRadio.installed()?"radio.private":
                !RadioFeed.ready()?"radio.offline":"radio.private");
        button(o,380,183,share,hover==SHARE&&broadcast(),broadcast()?BLUE:MUTED);
        button(o,577,126,tr("radio.off"),hover==OFF,WHITE);
        button(o,717,183,"−    "+music.volume()+"%    +",hover==DOWN||hover==UP,WHITE);
        String tip=music.failed?tr("badfile"):hover==SHARE?tr(!VehicleRadio.installed()?"radio.need":
                !RadioFeed.ready()?"radio.offline":broadcast()?"radio.svc":"radio.localOnly"):
                entries.size()==1&&music.rows()==3&&discs.isEmpty()?tr("radio.folder"):tr("radio.keys");
        o.centered(tip,CX,689,14,734,MUTED);
        o.commit();
    }
}

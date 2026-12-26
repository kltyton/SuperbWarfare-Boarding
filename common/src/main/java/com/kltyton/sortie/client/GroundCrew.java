package com.kltyton.sortie.client;

import net.minecraft.world.entity.Entity;
import com.kltyton.sortie.hangar.Vehicles;


import com.kltyton.sortie.Settings;
import com.kltyton.sortie.hangar.CrewAssignment;
import com.kltyton.sortie.voice.RadioHud;
import com.kltyton.sortie.hangar.VehicleGeometry;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.*;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import com.kltyton.sortie.Platform;
import net.minecraft.world.phys.Vec3;

public final class GroundCrew {
    public static Vec3 at(Entity v,double x,double y,double z) {
        return v.position().add(new Vec3(x,y,z).yRot((float)Math.toRadians(-v.getYRot())));
    }
    public static Vec3 mechanic(Entity v) {
        var profile=VehicleGeometry.profile(v);
        return at(v,-Math.min(profile.halfWidth()+.47,2.05),0,profile.halfLength()*.29);
    }
    private static final Minecraft MC=Minecraft.getInstance();
    private static Clip voice,bed,engine;
    private static int line=-1;
    private static boolean clearance;
    private static class Clip extends AbstractSoundInstance {
        Clip(String name,float gain,boolean repeat,boolean speech){
            super(SoundEvent.createVariableRangeEvent(Platform.id("sortie",name)),speech?SoundSource.VOICE:SoundSource.BLOCKS,SoundInstance.createUnseededRandom());
            attenuation=Attenuation.NONE;relative=true;volume=Settings.groundVolume*gain;looping=repeat;
        }
    }
    private static void stop(Clip clip){if(clip!=null)MC.getSoundManager().stop(clip);}
    private static Clip play(String id,float volume,boolean loop,boolean speech){
        if(Settings.groundVolume==0)return null;
        var clip=new Clip(id,volume,loop,speech);
        MC.getSoundManager().play(clip);
        return clip;
    }
    static void fx(String name,float gain){play(name,gain,false,false);}
    private static final java.util.List<String> LANGUAGES=java.util.List.of("auto","zh","en","ja","off");
    private static String preference=readLanguage();
    private static String readLanguage(){
        var file=Settings.FOLDER.resolve("player.properties");
        if(java.nio.file.Files.isRegularFile(file))try(var in=java.nio.file.Files.newBufferedReader(file)){
            var options=new java.util.Properties();
            options.load(in);
            String voice=options.getProperty("crewVoice","auto");
            if(LANGUAGES.contains(voice))return voice;
        }catch(java.io.IOException|IllegalArgumentException e){
            org.slf4j.LoggerFactory.getLogger("sortie").warn("Reading voice preference",e);
        }
        return "auto";
    }
    static void language(String code){preference=LANGUAGES.contains(code)?code:"auto";}
    static String preference(){return preference;}
    static void nextLanguage(int step){
        calls.clear();stop(voice);voice=null;line=-1;
        preference=LANGUAGES.get(Math.floorMod(LANGUAGES.indexOf(preference)+step,LANGUAGES.size()));
        if(!preference.equals("off"))say(0);
    }
    private static final java.util.Deque<Integer> calls=new java.util.ArrayDeque<>();
    static void queue(int id){
        if(calls.size()<5&&!calls.contains(id))calls.addLast(id);
    }
    static void pump(){
        if(!calls.isEmpty()&&(voice==null||!MC.getSoundManager().isActive(voice)))say(calls.removeFirst());
    }
    private static Clip squadVoice,intro;
    static void stopIntro(){RadioHud.stop(intro);stop(intro);intro=null;}
    static void intro(int position,CrewAssignment crew,boolean choosing){
        stopIntro();
        if(!Settings.chatter||preference.equals("off")||Settings.groundVolume==0)return;
        calls.clear();stop(voice);voice=null;line=-1;
        String code=MC.getLanguageManager().getSelected();
        String lang=preference.equals("auto")?(code.startsWith("zh_")?"zh":code.startsWith("ja_")?"ja":"en"):preference;
        intro=play("meet_"+(crew.slim()?"slim_":"wide_")+lang+"_"+(position-1+(choosing?3:0)),.94f,false,true);
        RadioHud.speak(crew,position,intro);
    }
    static void wing(net.minecraft.nbt.CompoundTag packet){
        if(!Settings.chatter||preference.equals("off")||MC.player==null)return;
        int id=packet.getInt("wingLine");
        if(id<0||id>=16)return;
        String code=MC.getLanguageManager().getSelected();
        String lang=preference.equals("auto")?(code.startsWith("zh_")?"zh":code.startsWith("ja_")?"ja":"en"):preference;
        stop(squadVoice);
        squadVoice=play("wing_"+(packet.getBoolean("slim")?"slim_":"wide_")+lang+"_"+id,.94f,false,true);
        RadioHud.speak(CrewAssignment.read(packet.getCompound("speaker")),packet.getInt("bay"),squadVoice);
        MC.player.displayClientMessage(net.minecraft.network.chat.Component.literal(packet.getString("call")+"   /   ")
                .append(net.minecraft.network.chat.Component.translatable("sortie.wing.line"+id)),true);
    }
    static void say(int id){
        if(preference.equals("off")||!Settings.chatter||Settings.groundVolume==0||id==line&&voice!=null&&MC.getSoundManager().isActive(voice))return;
        String code=MC.getLanguageManager().getSelected();
        String lang=preference.equals("auto")?(code.startsWith("zh_")?"zh":code.startsWith("ja_")?"ja":"en"):preference;
        stop(voice);line=id;voice=play(lang+"_"+id,1,false,true);
    }
    static void end(){
        calls.clear();
        stop(bed);stop(engine);stop(voice);
        bed=engine=voice=null;line=-1;clearance=false;
    }
    static void launch(){clearance=true;fx("hatch",.42f);}
    static void tick(Entity v,int phase,int page,int age){
        if(v==null)return;
        if(page==5){
            // Mounting can take a fraction of a second or several seconds depending
            // on the vehicle. Wait for the actual boarding call to finish.
            if(clearance&&phase>=12&&calls.isEmpty()&&(voice==null||!MC.getSoundManager().isActive(voice))){
                clearance=false;
                say(6);
            }
            if(phase==17){
                stop(bed);bed=null;stop(engine);
                var type=Vehicles.kind(v);
                engine=play(type.equals("BOAT")?"boat":type.matches("AIRPLANE|AIRSHIP|HELICOPTER")?"jet":"track",.55f,false,false);
            }
            return;
        }
        if(bed==null)bed=play("ambience",.19f,true,false);
        if(page==0){
            if(age==31)say(0);
            if(age==112)say(1);
            if(phase%194==18)fx("wrench",.33f);
            if(phase%277==145)fx("impact",.19f);
        }
        if(page==1&&phase==2)fx("cart",.29f);

        if(page==2&&phase==74)fx("boots",.37f);
        if(page==3&&phase==18)say(4);
    }
}

package com.kltyton.sortie.client;

import net.minecraft.world.entity.Entity;
import com.kltyton.sortie.hangar.Vehicles;


import com.kltyton.sortie.Settings;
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
    private static String preference="auto";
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
        if(page==2&&phase==19)say(3);
        if(page==2&&phase==74)fx("boots",.37f);
        if(page==3&&phase==18)say(4);
    }
}

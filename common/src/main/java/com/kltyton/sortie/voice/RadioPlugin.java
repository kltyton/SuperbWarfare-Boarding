package com.kltyton.sortie.voice;

import de.maxhenkel.voicechat.api.*;
import de.maxhenkel.voicechat.api.events.*;
import com.kltyton.sortie.Settings;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@ForgeVoicechatPlugin
public final class RadioPlugin implements VoicechatPlugin {
    @Override public String getPluginId(){return "sortie";}
    @Override public void registerEvents(EventRegistration events){
        events.registerEvent(MergeClientSoundEvent.class,RadioPlugin::merge);
        events.registerEvent(ClientReceiveSoundEvent.EntitySound.class, RadioPlugin::receive);
        events.registerEvent(ClientReceiveSoundEvent.StaticSound.class, RadioPlugin::receive);
    }
    private static void merge(MergeClientSoundEvent event){
        var api=event.getVoicechat();
        boolean publicChannel=!api.isDisabled()&&!api.isDisconnected()&&!api.isMuted()&&api.getGroup()==null;
        RadioFeed.online(publicChannel);
        if(!publicChannel)return;
        var sound=RadioFeed.next();
        if(sound!=null)event.mergeAudio(sound);
    }
    private static void receive(ClientReceiveSoundEvent e){
        if(e.getVoicechat().isDisabled()||e.getVoicechat().isDisconnected())return;
        UUID id=e.getId(); if(id==null)return;
        Float distance=Signals.players.get(id);
        if(distance==null)return;
        if(e instanceof ClientReceiveSoundEvent.EntitySound sound&&distance>=sound.getDistance())return;
        short[] pcm=e.getRawAudio();
        if(pcm==null||pcm.length==0)return;
        var channel=Signals.channels.computeIfAbsent(id,k->new Signals.Channel());
        float range=Signals.range(distance);
        int peak=0;
        for(short s:pcm)peak=Math.max(peak,Math.abs((int)s));
        if(peak>72)channel.last=System.nanoTime();
        if(Settings.radio)e.setRawAudio(channel.filter.process(pcm,range));
    }
}

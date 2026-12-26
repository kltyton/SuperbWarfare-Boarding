package com.kltyton.sortie;

import java.io.*;
import java.nio.file.*;
import java.util.Properties;

public final class Settings {
    public static final Path FOLDER=Path.of("config","sortie");
    private static final Properties config=new Properties();
    public static final boolean vehiclePbr;
    public static final boolean portrait,distortion,radio,chatter;
    public static final float groundVolume;
    static {
        Path file=FOLDER.resolve("settings.properties");
        try{
            Files.createDirectories(FOLDER.resolve("music"));
            for(String key:new String[]{"skins","emblems","radio"})Files.createDirectories(FOLDER.resolve(key));
            if(Files.isRegularFile(file))try(Reader r=Files.newBufferedReader(file)){config.load(r);}
            vehiclePbr=Boolean.parseBoolean(value("hangar.vehiclePbr","true"));
            chatter=Boolean.parseBoolean(value("hangar.chatter","true"));
            portrait=Boolean.parseBoolean(value("voice.portrait","true"));
            distortion=Boolean.parseBoolean(value("voice.distortion","true"));
            radio=Boolean.parseBoolean(value("voice.radio","true"));
            groundVolume=Math.max(0,Math.min(1,Float.parseFloat(value("hangar.groundVolume","0.7"))));
            if(!Files.exists(file)||!Files.readString(file).contains("hangar.vehiclePbr"))try(Writer w=Files.newBufferedWriter(file)){config.store(w,"Sortie - reload on restart");}
        }catch(IOException e){throw new UncheckedIOException(e);}
    }
    private static String value(String k,String fallback){
        config.putIfAbsent(k,fallback);
        return config.getProperty(k);
    }
}

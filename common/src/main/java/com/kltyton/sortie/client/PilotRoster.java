package com.kltyton.sortie.client;

import com.kltyton.sortie.Settings;
import com.kltyton.sortie.hangar.CrewAssignment;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Properties;
import java.util.UUID;
import org.slf4j.LoggerFactory;

/** Personal crew preferences. Inventory slots belong exclusively to DispatchPlan. */
final class PilotRoster {
    private final Path file;
    private final Properties saved=new Properties();

    PilotRoster(UUID player){
        file=Settings.FOLDER.resolve("squadrons").resolve(player+".crew.properties");
        try{SquadronProfile.load(file,saved);}
        catch(IOException|IllegalArgumentException e){
            saved.clear();
            LoggerFactory.getLogger("sortie").warn("Could not load crew",e);
        }
    }

    CrewAssignment get(int bay,CrewAssignment fallback){
        String key="0"+(bay+1)+".";
        if(!saved.containsKey(key+"enabled"))return fallback;
        if(!Boolean.parseBoolean(saved.getProperty(key+"enabled")))return CrewAssignment.NONE;
        int skin;
        try{skin=Integer.parseInt(saved.getProperty(key+"skin","0"));}
        catch(NumberFormatException e){skin=0;}
        return new CrewAssignment(true,Boolean.parseBoolean(saved.getProperty(key+"slim")),
                skin,saved.getProperty(key+"name",""),saved.getProperty(key+"helmet",""));
    }

    boolean save(int bay,CrewAssignment pilot){
        String key="0"+(bay+1)+".";
        var next=new Properties();
        next.putAll(saved);
        next.setProperty(key+"enabled",Boolean.toString(pilot.enabled()));
        next.setProperty(key+"slim",Boolean.toString(pilot.slim()));
        next.setProperty(key+"skin",Integer.toString(pilot.skin()));
        next.setProperty(key+"name",pilot.name());
        next.setProperty(key+"helmet",pilot.helmet());
        try{
            SquadronProfile.write(file,saved,next);
            return true;
        }catch(IOException e){
            LoggerFactory.getLogger("sortie").warn("Could not save crew slot {}",bay+1,e);
            return false;
        }
    }
}

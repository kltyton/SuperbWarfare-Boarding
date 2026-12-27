package com.kltyton.sortie.client;

import java.io.IOException;
import java.nio.file.*;
import java.util.Properties;

/** Per-player identity is independent of the hangar's transient dispatch plan. */
final class SquadronProfile {
    private SquadronProfile(){}
    static void load(Path file,Properties saved)throws IOException{
        if(Files.isRegularFile(file))try(var in=Files.newBufferedReader(file)){saved.load(in);}
    }
    static void save(Path file,Properties saved,String name,String signature,String caption,String theme,String badge)throws IOException{
        var next=new Properties();
        next.setProperty("name",name);
        next.setProperty("signature",signature);
        next.setProperty("caption",caption);
        next.setProperty("theme",theme);
        next.setProperty("badge",badge);
        write(file,saved,next);
    }
    static void write(Path file,Properties saved,Properties next)throws IOException{
        if(next.equals(saved))return;
        Files.createDirectories(file.getParent());
        Path temp=Files.createTempFile(file.getParent(),".squad-",".tmp");
        try{
            try(var out=Files.newBufferedWriter(temp)){next.store(out,"Sortie");}
            try{Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}
            catch(AtomicMoveNotSupportedException e){Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING);}
            saved.clear();saved.putAll(next);
        }finally{Files.deleteIfExists(temp);}
    }
}

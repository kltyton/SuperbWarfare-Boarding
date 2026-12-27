package com.kltyton.sortie.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Properties;

public final class SquadronProfileChecks {
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
    }
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("sortie-profile-");
        Path file=root.resolve("squadrons/one.properties");
        try{
            var saved=new Properties();
            SquadronProfile.save(file,saved,"航空 01","{pilot}","テスト！","Hangar II.ogg","item:minecraft:chest");
            var loaded=new Properties();
            SquadronProfile.load(file,loaded);
            check(loaded.equals(saved)&&loaded.size()==5,"item identity");
            SquadronProfile.save(file,saved,"航空 02","A=B","走吧！","Shadow22.ogg","png:我的 徽章.png");
            loaded.clear();
            SquadronProfile.load(file,loaded);
            check(loaded.equals(Map.of("name","航空 02","signature","A=B","caption","走吧！",
                    "theme","Shadow22.ogg","badge","png:我的 徽章.png")),"Unicode / PNG / music");
            try{
                SquadronProfile.save(file.resolve("bad"),saved,"broken","","","","");
                throw new AssertionError("write accepted a non-directory");
            }catch(IOException expected){
                check(saved.equals(loaded),"failed write invalidated saved identity");
            }
            try(var files=Files.list(file.getParent())){
                check(files.count()==1,"stale temporary files");
            }
            if(args.length!=0){
                loaded.clear();SquadronProfile.load(Path.of(args[0]),loaded);
                check(loaded.size()==5&&loaded.getProperty("badge").equals("png:"+args[1])
                        &&loaded.getProperty("name").equals(args[2]),"manual profile lookup");
            }
            System.out.println("OK profile: item, PNG, text, music, I/O failure, cleanup");
        }finally{
            Files.deleteIfExists(file);
            Files.deleteIfExists(file.getParent());
            Files.deleteIfExists(root);
        }
    }
}

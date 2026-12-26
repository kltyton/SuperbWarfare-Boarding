package com.kltyton.sortie.client;

import com.kltyton.sortie.Settings;
import java.io.IOException;
import java.nio.file.*;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;
import org.slf4j.LoggerFactory;

/** Only explicit local actions can select or import a file. No absolute path goes on the wire. */
enum TeamFiles {
    SKINS("skins",".png"), MARKS("emblems",".png"), MUSIC("music",".ogg");

    final Path folder;
    private final String suffix;
    private static boolean browsing;
    TeamFiles(String dir,String suffix){
        folder=Settings.FOLDER.resolve(dir);
        this.suffix=suffix;
    }
    boolean accepts(Path p){
        return Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)&&p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(suffix);
    }
    void open()throws IOException{
        Files.createDirectories(folder);
        Util.getPlatform().openFile(folder.toAbsolutePath().toFile());
    }
    void choose(String title,BiConsumer<Path,Throwable> done){
        if(browsing)return;
        browsing=true;
        var mc=Minecraft.getInstance();
        CompletableFuture.supplyAsync(()->{
            try(var mem=MemoryStack.stackPush()){
                var filters=mem.mallocPointer(1).put(0,mem.UTF8("*"+suffix));
                String file=TinyFileDialogs.tinyfd_openFileDialog(title,"",filters,suffix.substring(1).toUpperCase(Locale.ROOT),false);
                return file==null?null:Path.of(file);
            }
        },Util.getPlatform()==Util.OS.WINDOWS?Util.ioPool():mc).whenCompleteAsync((path,error)->{
            browsing=false;
            if(error!=null)LoggerFactory.getLogger("sortie").warn("File picker",error);
            done.accept(path,error);
        },mc);
    }
    Path copy(Path source)throws IOException{
        if(!accepts(source))throw new IOException("Wrong file type");
        if(this==MUSIC){
            if(Files.size(source)>128L*1024*1024)throw new IOException("OGG exceeds 128 MiB");
            try(var stream=Files.newInputStream(source)){
                var bytes=stream.readNBytes(64);
                if(bytes.length<35||bytes[0]!='O'||bytes[1]!='g'||bytes[2]!='g'||bytes[3]!='S'
                        ||!new String(bytes,java.nio.charset.StandardCharsets.ISO_8859_1).contains("\001vorbis"))
                    throw new IOException("Expected Ogg Vorbis");
            }
        }else if(this==SKINS)PilotSkins.read(source);
        else SquadronCard.read(source);
        Files.createDirectories(folder);
        String file=source.getFileName().toString();
        Path target=folder.resolve(file);
        String base=file.substring(0,file.length()-suffix.length());
        for(int i=2;Files.exists(target,LinkOption.NOFOLLOW_LINKS);i++){
            if(accepts(target)&&(Files.isSameFile(source,target)||Files.mismatch(source,target)==-1))return target;
            target=folder.resolve(base+" ("+i+")"+suffix);
        }
        return Files.copy(source,target);
    }
}

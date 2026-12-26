package com.kltyton.sortie.client;

import com.kltyton.sortie.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.*;
import net.minecraft.client.sounds.*;
import net.minecraft.sounds.*;
import net.minecraft.world.item.ItemStack;
import org.slf4j.LoggerFactory;

public final class DeckMusic {
    private final Path file=Settings.FOLDER.resolve("player.properties");
    private final Minecraft mc=Minecraft.getInstance();
    private final List<Path> tracks=new ArrayList<>();
    private final Properties choices=new Properties();
    private SoundInstance current;
    private int count;
    private int mode, audibleMode=-1;
    boolean localized;
    void toggleLabels(){
        localized=!localized;
        choices.setProperty("fullLocalization",Boolean.toString(localized));
        save();
    }
    private float volume;
    private ItemStack disc=ItemStack.EMPTY;
    public String playing="";
    public boolean failed;
    public DeckMusic(){
        try(var list=Files.list(Settings.FOLDER.resolve("music"))){
            list.filter(p->Files.isRegularFile(p)&&p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".ogg")).sorted().forEach(tracks::add);
            if(Files.exists(file))try(var in=Files.newBufferedReader(file)){choices.load(in);}
        }catch(IOException e){log(e);}
        GroundCrew.language(choices.getProperty("crewVoice","auto"));
        localized=Boolean.parseBoolean(choices.getProperty("fullLocalization","false"));
        String saved=choices.getProperty("track","Hangar II.ogg");
        if(!choices.containsKey("track"))for(int i=0;i<tracks.size();i++){
            String key=name(i).toLowerCase(Locale.ROOT);
            if(key.matches("(?:hangar[ _-]*ii|机库[ _-]*2)(?:[（( _.-].*)?")){saved=name(i);break;}
        }
        mode=saved.equals("off")?-1:saved.equals("disc")?1:0;
        for(int i=0;i<tracks.size();i++)if(name(i).equals(saved))mode=i+2;
        try{volume=Math.max(0,Math.min(1,Float.parseFloat(choices.getProperty("volume","0.65"))));}
        catch(NumberFormatException e){volume=.65f;}
    }
    private void log(Exception e){failed=true;LoggerFactory.getLogger("sortie").warn("Hangar playback",e);}
    private String name(int i){return tracks.get(i).getFileName().toString();}
    private String labelOf(int value){return value<0?"off":value==0?"random":value==1?"disc":name(value-2);}
    public String label(){return labelOf(mode);}
    public int volume(){return Math.round(100*volume);}
    // The menu order is independent of the values stored in player.properties.
    int rows(){return tracks.size()+3;}
    private int modeAt(int row){
        Objects.checkIndex(row,rows());
        if(row==0)return 0;
        if(row<=tracks.size())return row+1;
        return row==rows()-2?1:-1;
    }
    int selectedRow(){return mode==0?0:mode>=2?mode-1:mode==1?rows()-2:rows()-1;}
    String rowLabel(int row){return labelOf(modeAt(row));}
    boolean audible(int row){return current!=null&&!failed&&modeAt(row)==audibleMode;}
    void select(int row){
        int next=modeAt(row);
        boolean keep=next!=0&&audible(row);
        mode=next;
        choices.setProperty("track",label());
        save();
        if(!keep)play();
    }
    void adjustVolume(int step){
        int level=volume()+step*10;
        volume=(level>100?0:level<0?100:level)/100f;
        choices.setProperty("volume",Float.toString(volume));
        save();
        play();
    }
    public void cycleVoice(int step){
        GroundCrew.nextLanguage(step);
        choices.setProperty("crewVoice",GroundCrew.preference());
        save();
    }
    private void save(){
        try(var out=Files.newBufferedWriter(file)){choices.store(out,"Sortie");}catch(IOException e){log(e);}
    }
    public void init(ItemStack item){
        if(count==0||!ItemStack.matches(item,disc)){
            disc=item.copy();
            if(count==0||mode==1||mode==0&&(tracks.isEmpty()||audibleMode==1))play();
        }
    }
    public void stop(){
        if(current!=null)mc.getSoundManager().stop(current);
        current=null;audibleMode=-1;
    }
    private void play(){
        stop();count=1;playing="";failed=false;
        if(mode<0||volume<=0)return;
        int choice=mode;
        if(choice==0){
            int size=tracks.size()+(disc.isEmpty()?0:1);
            if(size==0)return;
            int index=ThreadLocalRandom.current().nextInt(size);
            choice=index<tracks.size()?2+index:1;
        }
        if(choice==1){
            if(disc.isEmpty())return;
            SoundEvent sound=ClientHooks.song(disc);
            if(sound!=null)current=new Record(sound,volume);
            else if(Platform.present("netmusic"))current=CloudDisc.open(disc,volume);
            playing=disc.getHoverName().getString();
        }else{
            Path path=tracks.get(choice-2);
            current=new Local(path,volume);playing=name(choice-2);
        }
        if(current==null){failed=true;return;}
        audibleMode=choice;
        mc.getMusicManager().stopPlaying();
        mc.getSoundManager().play(current);
    }
    public void tick(){
        if(current==null)return;
        if(++count%20==0){
            mc.getMusicManager().stopPlaying();
            if(count>100&&!mc.getSoundManager().isActive(current)){
                if(failed||count<140){failed=true;stop();}else play();
            }
        }
    }
    private static class Record extends AbstractSoundInstance {
        Record(SoundEvent event,float gain){
            super(event,SoundSource.RECORDS,SoundInstance.createUnseededRandom());
            attenuation=Attenuation.NONE;relative=true;volume=gain;
        }
    }
    private final class Local extends Record {
        final Path path;
        Local(Path path,float gain){super(SoundEvents.MUSIC_MENU.value(),gain);this.path=path;}
        @Override public CompletableFuture<AudioStream> getStream(SoundBufferLibrary lib,Sound sound,boolean loop){
            return CompletableFuture.supplyAsync(()->{
                try{
                    var input=new BufferedInputStream(Files.newInputStream(path));
                    try{return ClientHooks.stream(input);}catch(Exception ex){input.close();throw ex;}
                }catch(Exception ex){mc.execute(()->log(ex));throw new CompletionException(ex);}
            },net.minecraft.Util.backgroundExecutor());
        }
    }
}

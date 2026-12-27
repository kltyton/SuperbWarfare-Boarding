package com.kltyton.sortie.client;

import com.kltyton.sortie.*;
import com.kltyton.sortie.hangar.Discs;
import com.kltyton.sortie.voice.RadioFeed;
import java.nio.ByteBuffer;
import javax.sound.sampled.AudioFormat;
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
    private final Path file;
    private final boolean radio;
    private final Minecraft mc=Minecraft.getInstance();
    private final List<Path> tracks=new ArrayList<>();
    private final Properties choices=new Properties();
    private SoundInstance current;
    private boolean team;
    private int count;
    private int mode, audibleMode=-1;
    boolean localized;
    void toggleLabels(){
        localized=!localized;
        choices.setProperty("fullLocalization",Boolean.toString(localized));
        save();
    }
    private float volume;
    private int defaultMode;
    private String stationKey="";
    private static String trackId(String value){
        if(value.equals("off")||value.equals("disc")||value.equals("random"))return value;
        // A block stores an identifier, never a filesystem path or a stream address.
        return java.util.HexFormat.of().formatHex(com.google.common.hash.Hashing.sha256()
                .hashString(value,java.nio.charset.StandardCharsets.UTF_8).asBytes());
    }
    String selectedKey(){return stationKey;}
    void station(String key,ItemStack item){
        if(radio)throw new IllegalStateException("Vehicle radio");
        boolean changed=!stationKey.equals(key);
        if(changed){
            stationKey=key;
            mode=switch(key){case "default"->defaultMode;case "random"->0;case "disc"->1;default->-1;};
            if(key.length()==64)for(int i=0;i<tracks.size();i++)if(trackId(name(i)).equals(key)){mode=i+2;break;}
        }
        if(!Discs.accepts(item))item=ItemStack.EMPTY;
        boolean swapped=!ItemStack.matches(disc,item);
        disc=item.copy();
        if(changed||swapped&&(mode==1||mode==0&&audibleMode==1))play();
    }
    void distance(double distance){
        float audible=volume*(float)Math.max(0,Math.min(1,(64-distance)/52));
        if(current instanceof Record record)record.gain(audible);
        else if(!disc.isEmpty()&&Discs.cloud(disc)&&current!=null)CloudDisc.level(current,audible);
    }
    private ItemStack disc=ItemStack.EMPTY;
    public String playing="";
    public boolean failed;
    public DeckMusic(){this(false);}
    DeckMusic(boolean radio){
        this.radio=radio;
        file=radio?Settings.FOLDER.resolve("radio").resolve(mc.player.getUUID()+".properties")
                :Settings.FOLDER.resolve("player.properties");
        try{
            Files.createDirectories(file.getParent());
            if(Files.isRegularFile(file))try(var in=Files.newBufferedReader(file)){choices.load(in);}
        }catch(IOException|IllegalArgumentException e){log(e);}
        scan();
        if(!radio)GroundCrew.language(choices.getProperty("crewVoice","auto"));
        localized=Boolean.parseBoolean(choices.getProperty("fullLocalization","false"));
        String saved=radio?choices.getProperty("track","off"):"Hangar II.ogg";
        if(!radio)for(int i=0;i<tracks.size();i++){
            String key=name(i).toLowerCase(Locale.ROOT);
            if(key.matches("(?:hangar[ _-]*ii|机库[ _-]*2)(?:[（( _.-].*)?")){saved=name(i);break;}
        }
        mode=resolve(saved,radio?-1:0);
        if(radio&&mode==1)mode=-1;
        defaultMode=mode;
        try{volume=Math.max(0,Math.min(1,Float.parseFloat(choices.getProperty("volume","0.65"))));}
        catch(NumberFormatException e){volume=.65f;}
    }
    private void log(Exception e){failed=true;LoggerFactory.getLogger("sortie").warn("Hangar playback",e);}
    private void scan(){
        tracks.clear();
        try(var list=Files.list(TeamFiles.MUSIC.folder)){
            list.filter(TeamFiles.MUSIC::accepts).sorted().forEach(tracks::add);
        }catch(IOException e){log(e);}
        if(DeckMusic.class.getResource("/assets/sortie/sounds/theme/shadow22.ogg")!=null
                &&tracks.stream().noneMatch(p->p.getFileName().toString().equalsIgnoreCase("Shadow22.ogg")))
            tracks.add(Path.of("Shadow22.ogg"));
    }
    private int resolve(String key,int fallback){
        if("off".equals(key))return -1;
        if("random".equals(key))return 0;
        if("disc".equals(key))return 1;
        for(int i=0;i<tracks.size();i++)if(name(i).equals(key))return i+2;
        return fallback;
    }
    void reload(){
        String selected=label(),live=labelOf(audibleMode),initial=labelOf(defaultMode);
        scan();
        mode=resolve(selected,-1);defaultMode=resolve(initial,0);
        audibleMode=resolve(live,-1);
    }
    List<String> songNames(){
        reload();
        List<String> keys=new ArrayList<>();
        keys.add("random");
        for(int i=0;i<tracks.size();i++)keys.add(name(i));
        keys.add("off");
        return keys;
    }
    void theme(String file){
        team=true;
        mode=resolve(file,-1);
        if(mode==1)mode=-1;
        // Let the squadron intro anthem cut clearly above loud jet engines while honoring mute.
        if(volume>0f)volume=Math.max(volume,.95f);
        play();
    }
    boolean playOnce(){
        if(!active())return false;
        if(++count%20==0)mc.getMusicManager().stopPlaying();
        return count<40||mc.getSoundManager().isActive(current);
    }
    boolean active(){return current!=null&&!failed;}
    void resume(){if(mode!=1||validateDisc())play();}
    boolean discActive(ItemStack item){return audibleMode==1&&active()&&Platform.same(disc,item);}
    boolean shareable(){return active()&&current instanceof Local;}
    boolean validateDisc(){
        if(!radio||disc.isEmpty())return mode!=1;
        if(VehicleRadio.owns(disc))return true;
        disc=ItemStack.EMPTY;
        if(audibleMode==1){stop();playing="";}
        if(mode==1)mode=-1;
        return false;
    }
    void fromBackpack(ItemStack item){
        if(!radio||!Discs.accepts(item)||!VehicleRadio.owns(item))return;
        FlightDirector.stopSong(false);
        RadioFeed.share(false);
        disc=item.copyWithCount(1);
        mode=1;
        // The disc itself is never serialized on the client.
        choices.setProperty("track","off");
        save();
        play();
    }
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
        if(radio){
            if(next==1)return;
            FlightDirector.stopSong(false);
            disc=ItemStack.EMPTY;
            if(next<0)RadioFeed.share(false);
        }
        boolean keep=next!=0&&audible(row);
        mode=next;
        if(radio){choices.setProperty("track",label());save();}
        else stationKey=trackId(label());
        if(!keep)play();
    }
    void adjustVolume(int step){
        int level=volume()+step*10;
        volume=(level>100?0:level<0?100:level)/100f;
        choices.setProperty("volume",Float.toString(volume));
        save();
        if(radio&&FlightDirector.adjustSong(volume))return;
        if(active()&&current instanceof Record record){record.gain(volume);return;}
        if(!radio||active())play();
    }
    void gain(float gain){
        volume=gain;
        if(current instanceof Record record)record.gain(gain);
    }
    public void cycleVoice(int step){
        GroundCrew.nextLanguage(step);
        choices.setProperty("crewVoice",GroundCrew.preference());
        save();
    }
    private void save(){
        try(var out=Files.newBufferedWriter(file)){choices.store(out,"Sortie");}catch(IOException e){log(e);}
    }
    public void stop(){
        if(radio)RadioFeed.clear();
        if(current!=null)mc.getSoundManager().stop(current);
        current=null;audibleMode=-1;playing="";
    }
    private void play(){
        stop();count=1;playing="";failed=false;
        if(mode<0)return;
        int choice=mode;
        if(choice==0){
            int size=tracks.size()+(disc.isEmpty()?0:1);
            if(size==0)return;
            int index=ThreadLocalRandom.current().nextInt(size);
            choice=index<tracks.size()?2+index:1;
        }
        if(choice==1){
            if(disc.isEmpty())return;
            if(Discs.cloud(disc))current=CloudDisc.open(disc,volume);
            else {
                SoundEvent sound=ClientHooks.song(disc);
                if(sound!=null)current=new Record(sound,volume);
            }
            playing=Discs.title(disc);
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
    private static class Record extends AbstractTickableSoundInstance {
        @Override public void tick(){}
        void gain(float gain){volume=gain;}
        Record(SoundEvent event,float gain){
            super(event,SoundSource.RECORDS,SoundInstance.createUnseededRandom());
            attenuation=Attenuation.NONE;relative=true;volume=gain;
        }
    }
    private final class Local extends Record {
        final Path path;
        final RadioFeed feed=radio?RadioFeed.create(volume):null;
        @Override void gain(float gain){
            super.gain(gain);
            if(feed!=null)feed.setGain(gain);
        }
        Local(Path path,float gain){super(SoundEvents.MUSIC_MENU.value(),gain);this.path=path;}
        @Override public CompletableFuture<AudioStream> getStream(SoundBufferLibrary lib,Sound sound,boolean loop){
            return CompletableFuture.supplyAsync(()->{
                try{
                    var input=new BufferedInputStream(path.getParent()==null
                            ?Objects.requireNonNull(DeckMusic.class.getResourceAsStream("/assets/sortie/sounds/theme/shadow22.ogg"))
                            :Files.newInputStream(path));
                    try{
                        AudioStream source=ClientHooks.stream(input);
                        if(feed==null)return source;
                        return new AudioStream(){
                            public AudioFormat getFormat(){return source.getFormat();}
                            public ByteBuffer read(int size)throws IOException{
                                var pcm=source.read(size);
                                var format=getFormat();
                                if(format.getSampleSizeInBits()==16&&format.getEncoding().equals(AudioFormat.Encoding.PCM_SIGNED))
                                    feed.append(pcm,format.getChannels(),format.getSampleRate(),format.isBigEndian());
                                return pcm;
                            }
                            public void close()throws IOException{source.close();}
                        };
                    }catch(Exception ex){input.close();throw ex;}
                }catch(Exception ex){mc.execute(()->{if(current==this)log(ex);});throw new CompletionException(ex);}
            },net.minecraft.Util.backgroundExecutor());
        }
    }
}

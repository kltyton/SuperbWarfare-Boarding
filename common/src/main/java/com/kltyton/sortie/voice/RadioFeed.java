package com.kltyton.sortie.voice;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Tap only the local vehicle music stream. No mic is opened and no game,
 * desktop, voice or menu audio enters this buffer. One producer, one SVC reader. */
public final class RadioFeed {
    private static final int RATE=48000,FRAME=960;
    private static volatile RadioFeed current;
    private static volatile boolean sharing;
    private static volatile long available;
    private final short[] pcm=new short[RATE*12];
    private volatile long written,epoch;
    private volatile float gain;
    public void setGain(float volume){gain=volume*.5f;}
    private double phase;
    private long cursor=-1;

    private RadioFeed(float gain){this.gain=gain*.5f;}
    public static RadioFeed create(float gain){return current=new RadioFeed(gain);}
    public static void clear(){current=null;}
    public static boolean sharing(){return sharing;}
    public static boolean ready(){return available>0&&System.nanoTime()-available<1_000_000_000L;}
    public static void share(boolean value){sharing=value&&ready();}
    public static void online(boolean open){
        if(open)available=System.nanoTime();
        else {available=0;sharing=false;}
    }
    public void append(ByteBuffer data,int channels,float rate,boolean bigEndian){
        if(this!=current||data==null||channels<1||channels>2||rate<8000||rate>192000)return;
        var input=data.asReadOnlyBuffer().order(bigEndian?ByteOrder.BIG_ENDIAN:ByteOrder.LITTLE_ENDIAN).asShortBuffer();
        int frames=input.remaining()/channels;
        long out=written;
        double stride=rate/RATE;
        while(phase<frames){
            int i=(int)phase,next=Math.min(frames-1,i+1);
            double f=phase-i,mix=0;
            for(int c=0;c<channels;c++)mix+=input.get(i*channels+c)*(1-f)+input.get(next*channels+c)*f;
            pcm[(int)(out++%pcm.length)]=(short)(mix*gain/channels);
            phase+=stride;
        }
        phase-=frames;
        if(epoch==0&&out>0)epoch=System.nanoTime();
        written=out;
    }
    public static short[] next(){
        RadioFeed feed=current;
        return sharing&&feed!=null?feed.frame():null;
    }
    private short[] frame(){
        long end=written;
        if(epoch==0||end<FRAME)return null;
        long expected=Math.max(0,(System.nanoTime()-epoch)/1_000_000*48-2400);
        if(cursor<0||Math.abs(cursor-expected)>RATE/8)cursor=expected;
        if(cursor<end-pcm.length)cursor=end-pcm.length;
        if(cursor+FRAME>end)return null;
        short[] data=new short[FRAME];
        int offset=(int)(cursor%pcm.length),first=Math.min(FRAME,pcm.length-offset);
        System.arraycopy(pcm,offset,data,0,first);
        if(first<FRAME)System.arraycopy(pcm,0,data,first,FRAME-first);
        cursor+=FRAME;
        return data;
    }
}

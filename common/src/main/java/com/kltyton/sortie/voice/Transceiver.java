package com.kltyton.sortie.voice;

/** Per-speaker 48 kHz speech filter. No samples are retained between packets. */
public final class Transceiver {
    private double low, high, upper;
    private int noise=61;
    public synchronized short[] process(short[] input,float range) {
        short[] out=new short[input.length];
        for(int i=0;i<input.length;i++){
            double v=input[i]/32768.0;
            low+=.041*(v-low);
            high+=.34*(v-low-high);
            upper+=.36*(high-upper);
            noise=noise*1664525+1013904223;
            double grit=(noise/2147483648.0)*(.001+.006*range)*Math.min(1,Math.abs(upper)*35);
            double compressed=upper*2.18/(1+Math.abs(upper)*2.7);
            out[i]=(short)Math.round(32767*(compressed+grit));
        }
        return out;
    }
}

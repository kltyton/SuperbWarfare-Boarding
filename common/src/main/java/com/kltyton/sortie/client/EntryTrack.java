package com.kltyton.sortie.client;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** A pair of server ticks per sample. Render one interval behind so the
 * formation, its riders, the glass and the lens share the same endpoints.
 * There is no feedback to vehicle physics or to the player's input. */
final class EntryTrack {
    private Vec3 prior,a,b;
    private int age,received,origin;

    void accept(int stamp,Vec3 next,int now){
        if(stamp<=age||!Double.isFinite(next.lengthSqr()))return;
        if(b==null||stamp-age!=2||b.distanceToSqr(next)>144){
            prior=a=null;
            origin=now-stamp;
        }else{
            prior=a;
            a=b;
        }
        b=next;
        age=stamp;
        received=now;
    }
    boolean ready(int tick){return a!=null&&tick-received<6;}
    Vec3 offset(Vec3 live,int tick,float partial,int end,boolean flight){
        if(!ready(tick))return Vec3.ZERO;
        double time=tick+partial;
        double phase=Mth.clamp((time-origin-age-1)*.5,-1,1.5);
        Vec3 point=phase<0&&prior!=null?prior.lerp(a,1+phase):a.lerp(b,Math.max(0,phase));
        Vec3 delta=point.subtract(live);
        if(delta.lengthSqr()>(flight?576:16))return Vec3.ZERO;
        double weight=Math.min(Math.min((time-3)/8,(end-time)/10),(6+received-time)/2);
        return delta.scale(Mth.smoothstep(Mth.clamp(weight,0,1)));
    }
}

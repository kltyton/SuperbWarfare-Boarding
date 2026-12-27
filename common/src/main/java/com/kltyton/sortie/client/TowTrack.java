package com.kltyton.sortie.client;

import net.minecraft.world.phys.Vec3;

/** Display samples only. The physics body and its packet interpolation stay upstream. */
final class TowTrack {
    // Three successive two-point averages. Positive weights cannot overshoot a stop.
    // At cruise the delay is 1.5 ticks (0.31 blocks), independent of render FPS.
    private Vec3 last, pair, triple, from, to;
    private int release;
    private boolean discontinuity;

    Vec3 sample(Vec3 point,boolean towing){
        discontinuity=last==null||last.distanceToSqr(point)>.81||(towing&&release>0);
        if(discontinuity){
            last=pair=triple=from=to=point;
            release=0;
            return point;
        }
        from=to;
        if(towing){
            Vec3 nextPair=last.lerp(point,.5);
            Vec3 nextTriple=pair.lerp(nextPair,.5);
            to=triple.lerp(nextTriple,.5);
            pair=nextPair;
            triple=nextTriple;
        }else{
            // Respond to steering immediately. Remove only the remaining display offset.
            // A further tick with both endpoints at the real position can drop this track.
            release++;
            to=release>=3?point:point.add(from.subtract(last).scale((3.-release)/(4.-release)));
        }
        last=point;
        return to;
    }
    boolean finished(){return release>=4;}
    Vec3 center(){return to;}
    Vec3 frame(float partial){return from.lerp(to,partial);}
    Vec3 correction(Vec3 nativeFrame,float partial){
        if(discontinuity)return Vec3.ZERO;
        Vec3 shift=frame(partial).subtract(nativeFrame);
        return shift.lengthSqr()>.81?Vec3.ZERO:shift;
    }
}

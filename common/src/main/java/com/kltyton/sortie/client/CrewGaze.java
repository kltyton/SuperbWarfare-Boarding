package com.kltyton.sortie.client;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import com.kltyton.sortie.hangar.Hangar;

/** Neck movement follows the person, even between two jobs at the same bay.
 * Neither the shared skin model nor a changing tool is the identity of a worker. */
final class CrewGaze {
    private static final Map<Hangar, Map<Integer,CrewGaze>> posts = new WeakHashMap<>();

    static CrewGaze at(Hangar terminal, int post) {
        return posts.computeIfAbsent(terminal, h -> new HashMap<>())
                .computeIfAbsent(post, i -> new CrewGaze());
    }
    static void clear() { posts.clear(); }

    private double last=Double.NaN;
    private final Axis yaw=new Axis(), pitch=new Axis();

    void update(double now, double turn, double look) {
        double elapsed=now-last;
        if (Double.isNaN(last) || elapsed>48 || elapsed< -2) {
            yaw.reset(turn);
            pitch.reset(look);
        } else {
            // A shadow / reflection pass can present the same pose several times.
            if (elapsed<=0) return;
            double dt=Math.min(1.5,elapsed);
            yaw.follow(turn,dt,2.3);
            pitch.follow(look,dt,1.65);
        }
        last=now;
    }
    float yaw() { return (float)yaw.angle; }
    float pitch() { return (float)pitch.angle; }

    private static final class Axis {
        double angle, velocity;
        void reset(double value) { angle=value; velocity=0; }
        void follow(double target, double dt, double limit) {
            // Integrate a critically damped spring analytically. A one-frame
            // target jump must not produce a one-frame reversal of the neck.
            double error=angle-target;
            double omega=.50;
            double impulse=velocity+omega*error;
            double decay=Math.exp(-omega*dt);
            double next=target+(error+impulse*dt)*decay;
            double v=(velocity-omega*impulse*dt)*decay;
            double dv=Math.min(.54*dt,limit);
            velocity=Math.max(-limit,Math.min(limit,Math.max(velocity-dv,Math.min(velocity+dv,v))));
            double speed=Math.max(-limit,Math.min(limit,(next-angle)/dt));
            angle+=dt*Math.max(velocity-dv*.5,Math.min(velocity+dv*.5,speed));
        }
    }
}

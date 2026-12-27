package com.kltyton.sortie.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.world.phys.Vec3;

/** Offline check against mapped common classes and the matching Minecraft jar.
 * Optional first argument is a server log with TOW_TRACE id tick x y z yaw active.
 * Packet delivery below is simulated. No renderer or physical entity is needed. */
public final class TowTrackChecks {
    private static final int[] ARRIVALS = {1, 0, 1, 2, 1, 1, 1, 1, 0, 2, 1};
    private static final int[] FPS = {30, 60, 120, 144, 240};
    private static final Vec3 EYE = new Vec3(-2.7, 2.5, -5);
    private static final double CRUISE = .205;

    public static void main(String[] args) throws IOException {
        List<String> trace = args.length == 0 ? List.of() : Files.readAllLines(Path.of(args[0]));
        checkRoute("ywzj_vehicle:hiace", 3, trace);
        checkRoute("superbwarfare:sodayo_pick_up", 10, trace);
        checkHandover();
        System.out.println("PASS frame continuity, cruise, stop, manual takeover, restart, teleport");
    }

    private static void checkRoute(String id, int steps, List<String> trace) {
        List<Vec3> route = new ArrayList<>();
        if (trace.isEmpty()) {
            for (int i = 0; i < 260; i++) route.add(new Vec3(0, 0, Math.min(33, Math.max(0, i - 28) * CRUISE)));
        } else {
            for (String line : trace) {
                if (!line.startsWith("TOW_TRACE " + id + " ")) continue;
                String[] fields = line.split(" ");
                route.add(new Vec3(Double.parseDouble(fields[3]), Double.parseDouble(fields[4]), Double.parseDouble(fields[5])));
            }
        }
        require(route.size() >= 234, "missing trace " + id);
        TowTrack track = new TowTrack();
        int sent = 0, remaining = 0;
        Vec3 raw = route.get(0), target = raw, center = track.sample(raw, true);
        double before = 0, after = 0;
        for (int i = 0; i < 232; i++) {
            int count = ARRIVALS[i % ARRIVALS.length];
            sent += count;
            if (count > 0) {
                remaining = steps;
                target = route.get(sent - 1);
            }
            Vec3 old = raw, prior = center;
            if (remaining > 0) raw = raw.lerp(target, 1.0 / remaining--);
            center = track.sample(raw, true);
            same(track.frame(0), prior, "tick boundary");
            same(track.frame(1), center, "end of interval");
            require(center.z <= route.get(route.size() - 1).z + .001, "overshoot");
            if (i >= 103 && i < 177) {
                double a = raw.z - old.z - CRUISE, b = center.z - prior.z - CRUISE;
                before += a * a;
                after += b * b;
                require(center.z > prior.z, "cruise stall");
            }
            for (int fps : FPS) {
                for (int f = 0; f < fps; f += 20) {
                    float t = (float) f / fps;
                    Vec3 nativePose = old.lerp(raw, t);
                    Vec3 body = nativePose.add(track.correction(nativePose, t));
                    Vec3 camera = prior.add(EYE).lerp(center.add(EYE), t);
                    same(camera.subtract(body), EYE, "relative camera shift");
                    same(track.center(), center, "render changed simulation");
                }
            }
        }
        require(after < .55 * .55 * before, "packet jitter not reduced");
        for (int i = 0; i < 3; i++) track.sample(raw, true);
        same(track.center(), raw, "stopped");
        System.out.printf(Locale.ROOT, "%s cruise RMS error %.6f -> %.6f blocks/tick%n",
                id, Math.sqrt(before / 74), Math.sqrt(after / 74));
    }

    private static void checkHandover() {
        TowTrack track = new TowTrack();
        Vec3 raw = Vec3.ZERO;
        for (int i = 0; i < 18; i++) track.sample(raw = raw.add(0, 0, CRUISE), true);
        Vec3 lag = track.center().subtract(raw);
        require(Math.abs(lag.z + CRUISE * 1.5) < 1e-9, "cruise delay");
        for (int i = 1; i <= 4; i++) {
            Vec3 prior = track.center();
            raw = raw.add(-.18, 0, .06);
            Vec3 center = track.sample(raw, false);
            same(track.frame(0), prior, "handover boundary");
            same(center, raw.add(lag.scale(Math.max(0, 3 - i) / 3.)), "steering delayed");
            require(track.finished() == (i == 4), "release lifetime");
        }
        same(track.sample(raw, true), raw, "restart");
        Vec3 jump = raw.add(6, 1, 3);
        same(track.sample(jump, true), jump, "teleport");
        same(track.correction(raw.lerp(jump, .95), .95f), Vec3.ZERO, "stale correction");
    }

    private static void same(Vec3 a, Vec3 b, String label) {
        require(a.distanceToSqr(b) < 1e-16, label + " " + a + " vs " + b);
    }
    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}

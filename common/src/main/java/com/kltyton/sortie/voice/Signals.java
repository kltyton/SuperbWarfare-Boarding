package com.kltyton.sortie.voice;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class Signals {
    static volatile Map<UUID,Float> players=Map.of();
    static final Map<UUID,Channel> channels=new ConcurrentHashMap<>();
    static final class Channel {
        final Transceiver filter=new Transceiver();
        volatile long last;
    }
    static float range(float distance){return Math.min(1f,Math.max(0,(distance-3)/38f));}
}

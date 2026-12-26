package com.kltyton.superbwarfareboarding.boarding;

import com.kltyton.interactiveanimation.api.InteractiveScenes;

/** No upstream vehicle class may be resolved when registering the shared clips. */
public final class BoardingClips {
    private BoardingClips() {}
    public static void register() {
        for (String file : new String[]{"boarding", "boarding_approach", "boarding_cab_door", "dismount"}) {
            InteractiveScenes.register(BoardingClips.class, "superbwarfare_boarding:animations/" + file + ".animation.json");
        }
    }
}

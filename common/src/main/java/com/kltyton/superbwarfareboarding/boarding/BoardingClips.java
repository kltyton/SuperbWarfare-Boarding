package com.kltyton.superbwarfareboarding.boarding;

import com.kltyton.interactiveanimation.api.InteractiveScenes;
import com.kltyton.interactiveanimation.api.SceneId;
import com.kltyton.sortie.hangar.Vehicles;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.world.entity.Entity;

/** No upstream vehicle class may be resolved when registering the shared clips. */
public final class BoardingClips {
    private static final String FLEET = "superbwarfare_boarding:animations/fleet.animation.json";
    private static final Set<String> NAMES = names();

    private BoardingClips() {}

    private static Set<String> names() {
        var stream = BoardingClips.class.getResourceAsStream("/assets/superbwarfare_boarding/animations/fleet.txt");
        try (var reader = new BufferedReader(new InputStreamReader(Objects.requireNonNull(stream), StandardCharsets.UTF_8))) {
            return reader.lines().collect(Collectors.toUnmodifiableSet());
        } catch (IOException ex) {
            throw new IllegalStateException("Cannot read the rider animation index", ex);
        }
    }

    public static SceneId select(Entity vehicle, String fallback, String action) {
        String name = action + "." + Vehicles.key(vehicle).replace(':', '_');
        return NAMES.contains(name) ? new SceneId(FLEET, name) : new SceneId(fallback, action);
    }

    public static void register() {
        for (String file : new String[]{"boarding", "boarding_approach", "boarding_cab_door", "dismount", "fleet"}) {
            InteractiveScenes.register(BoardingClips.class, "superbwarfare_boarding:animations/" + file + ".animation.json");
        }
    }
}

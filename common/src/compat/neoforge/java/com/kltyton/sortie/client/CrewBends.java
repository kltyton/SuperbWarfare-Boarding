package com.kltyton.sortie.client;

import com.kltyton.playeranimationlibrarymorerotation.api.pose.PlayerBonePose;
import com.kltyton.playeranimationlibrarymorerotation.client.compat.PalMoreBendableCuboids;
import com.zigythebird.bendable_cuboids.api.SodiumHelper;
import net.minecraft.client.model.geom.ModelPart;

final class CrewBends {
    private CrewBends() {}

    static void apply(ModelPart part, PlayerBonePose pose) {
        // Dedicated actor models never go through the local player's animation
        // manager. A pure twist must still submit PALM's deformed vertices.
        ((SodiumHelper) (Object) part).bc$useSodiumRendering(false);
        PalMoreBendableCuboids.applyVectorBend(part, pose);
    }
}

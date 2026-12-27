package com.kltyton.sortie.client;

import com.kltyton.playeranimationlibrarymorerotation.api.pose.PlayerBonePose;
import com.kltyton.playeranimationlibrarymorerotation.client.compat.PalMoreBendyCuboids;
import net.minecraft.client.model.geom.ModelPart;

final class CrewBends {
    private CrewBends() {}

    static void apply(ModelPart part, PlayerBonePose pose) {
        PalMoreBendyCuboids.applyVectorBend(part, pose);
    }
}

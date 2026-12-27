package com.kltyton.sortie.client;

import com.kltyton.playeranimationlibrarymorerotation.api.pose.PlayerBonePose;
import com.kltyton.sortie.hangar.WingPilot;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.LivingEntity;

/** PALMore's stitched cuboids require a player layer baked by EntityModelSet.
 * Actor meshes are private. No local player state, armor or other mod's skin
 * renderer is changed while several crew members are visible in the same shot. */
final class CrewBody {
    private static CrewBody slimBody, wideBody;
    private final PlayerModel<LivingEntity> model;
    private final boolean slim;

    private CrewBody(boolean slim) {
        this.slim = slim;
        var layer = slim ? ModelLayers.PLAYER_SLIM : ModelLayers.PLAYER;
        model = new PlayerModel<>(Minecraft.getInstance().getEntityModels().bakeLayer(layer), slim);
        model.setAllVisible(true);
    }

    static CrewBody of(boolean slim) {
        if (slim) return slimBody == null ? (slimBody = new CrewBody(true)) : slimBody;
        return wideBody == null ? (wideBody = new CrewBody(false)) : wideBody;
    }

    static void clear() { slimBody = wideBody = null; }

    // PALMore uses a positive-up offset from the native hinge. The upper
    // body bends from the belt toward the neck, opposite to an arm or leg.
    static void bend(ModelPart skin, ModelPart clothing, String name, double x, double y, double z, double pivot) {
        var pose = new PlayerBonePose(name, 0,0,0, 0,0,0, 1,1,1, (float)x,
                (float)x,(float)y,(float)z, 0,0,0, 1,1,1, 0,(float)pivot,0, true,false,true);
        CrewBends.apply(skin, pose);
        CrewBends.apply(clothing, pose);
    }

    private static void draw(PoseStack pose, VertexConsumer out, int light, ModelPart skin, ModelPart clothing) {
        pose.pushPose();
        pose.scale(16,16,16);
        // The actor's FK has already placed the anchor in skin pixels.
        skin.setPos(0,0,0);
        clothing.setPos(0,0,0);
        skin.render(pose, out, light, OverlayTexture.NO_OVERLAY);
        clothing.render(pose, out, light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    void arm(PoseStack pose, VertexConsumer out, int light, int side, double angle) {
        var skin = side > 0 ? model.leftArm : model.rightArm;
        var layer = side > 0 ? model.leftSleeve : model.rightSleeve;
        bend(skin, layer, side > 0 ? "left_arm" : "right_arm", angle, 0, 0, -.12);
        pose.translate(-side * (slim ? .5 : 1), 0, 0);
        draw(pose, out, light, skin, layer);
    }

    void leg(PoseStack pose, VertexConsumer out, int light, int side, double angle) {
        var skin = side > 0 ? model.leftLeg : model.rightLeg;
        var layer = side > 0 ? model.leftPants : model.rightPants;
        bend(skin, layer, side > 0 ? "left_leg" : "right_leg", angle, 0, 0, .08);
        draw(pose, out, light, skin, layer);
    }

    void torso(PoseStack pose, VertexConsumer out, int light, double pitch, double yaw, double roll) {
        bend(model.body, model.jacket, "torso", -pitch, yaw, roll, -.35);
        draw(pose, out, light, model.body, model.jacket);
    }

    void head(PoseStack pose, VertexConsumer out, int light) {
        draw(pose, out, light, model.head, model.hat);
    }

    /** Actual pilots in motion share the same skin and sleeve deformation
     * as the hangar cast. Apply after vanilla setup (which resets all bends). */
    static final class Seated extends PlayerModel<WingPilot> {
        Seated(ModelPart root, boolean slim) { super(root, slim); }

        @Override public void setupAnim(WingPilot pilot, float swing, float amount, float age, float yaw, float pitch) {
            super.setupAnim(pilot, swing, amount, age, yaw, pitch);
            var mount = pilot.getVehicle();
            if (mount == null) return;
            double speed = Math.min(1, mount.getDeltaMovement().length());
            double steer = Math.tanh(net.minecraft.util.Mth.wrapDegrees(mount.getYRot()-mount.yRotO)*.16);
            double breath = Math.sin(age*.094+pilot.getId())*.016;
            double down = .08+speed*.065+breath;
            body.xRot = (float)down;
            body.y = (float)(12-12*Math.cos(down));
            body.z = (float)(-12*Math.sin(down));
            jacket.copyFrom(body);
            bend(body, jacket, "torso", -.044-breath, steer*.09, steer*.029, -.35);
            for (int side = -1; side <= 1; side+=2) {
                var arm = side>0 ? leftArm : rightArm;
                var sleeve = side>0 ? leftSleeve : rightSleeve;
                arm.xRot = (float)(-.59-side*steer*.19-breath);
                arm.yRot = side*.12f;
                arm.zRot = side*.095f;
                arm.z = (float)(-10*Math.sin(down)-side*steer*.5);
                sleeve.copyFrom(arm);
                bend(arm, sleeve, side>0 ? "left_arm" : "right_arm", -.82+side*steer*.15,0,0,-.12);
                var leg = side>0 ? leftLeg : rightLeg;
                var pants = side>0 ? leftPants : rightPants;
                leg.xRot = (float)(-1.36+side*.04*steer);
                leg.yRot = -side*.1f;
                leg.zRot = 0;
                pants.copyFrom(leg);
                bend(leg, pants, side>0 ? "left_leg" : "right_leg", 1.22+side*steer*.058,0,0,.08);
            }
            head.z = body.z-.29f;
            head.y = body.y;
            head.yRot += (float)(steer*.18+Math.sin(age*.044+pilot.getId())*.076);
            hat.copyFrom(head);
        }
    }
}

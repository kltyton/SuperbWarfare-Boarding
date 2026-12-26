package com.kltyton.superbwarfareboarding.client.model;

import com.atsuishio.superbwarfare.client.model.entity.VehicleModelInstance;
import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import java.util.WeakHashMap;
import net.minecraft.util.Mth;

/** J-16 has no native gear track. Drive its existing hinges with the synced gear command.
 * Integrate once per entity tick, even if the shader draws the same model several times. */
public final class FlankerGear {
    private FlankerGear(){}
    private static final WeakHashMap<VehicleEntity,Stroke> STROKES=new WeakHashMap<>();
    private static final String[] UNDERCARRIAGE={"wheel1","qqlj","boarding_nose","qljyyg","qjljcg","group10",
            "group2","group4","group5","group11","boarding_port",
            "group3","group8","group9","group12","boarding_starboard"};
    private static final class Stroke {
        int tick;
        float before,now;
        Stroke(VehicleEntity v){
            tick=v.tickCount;
            before=now=Mth.clamp(v.getSynchedGearRot(),0,1);
        }
        float position(VehicleEntity v,float partial){
            if(tick!=v.tickCount){
                int n=Math.max(1,v.tickCount-tick);
                tick=v.tickCount;
                float target=v.getGearUp()&&!v.onGround()?1:0;
                before=Mth.approach(now,target,(n-1)*.05f);
                now=Mth.approach(before,target,.05f);
            }
            float t=Mth.lerp(partial,before,now);
            return t*t*(3-2*t);
        }
    }
    public static void apply(VehicleEntity v,VehicleModelInstance model,float partial){
        if(model.getBone("qqlj")==null||model.getBone("group11")==null||model.getBone("group12")==null)return;
        float t=STROKES.computeIfAbsent(v,Stroke::new).position(v,partial);
        if(t<=0)return;
        if(t>=.998f){
            for(String name:UNDERCARRIAGE){
                var part=model.getBone(name);
                if(part!=null)part.visible=false;
            }
            return;
        }
        // Gear folds forward. Aft braces retract before the belly doors close.
        hinge(model,"qqlj",t*1.56f,0,t);
        hinge(model,"qljyyg",t*1.07f,0,t);
        float door=Mth.clamp((t-.54f)/.46f,0,1);
        hinge(model,"qjljcg",0,-1.54f*door,t);
        hinge(model,"group11",t*1.53f,-t*.32f,t);
        hinge(model,"group12",t*1.53f,t*.32f,t);
        hinge(model,"group4",t*1.14f,0,t);
        hinge(model,"group8",t*1.14f,0,t);
        hinge(model,"group5",0,-1.42f*door,t);
        hinge(model,"group9",0,1.42f*door,t);
    }
    private static void hinge(VehicleModelInstance model,String name,float angle,float twist,float t){
        var part=model.getBone(name);
        if(part==null)return;
        part.rotation.rotateX(angle).rotateZ(twist);
        // Retract the pivot into the bay, behind the original fuselage.
        part.y-=Mth.clamp((t-.65f)/.35f,0,1)*8;
    }
}

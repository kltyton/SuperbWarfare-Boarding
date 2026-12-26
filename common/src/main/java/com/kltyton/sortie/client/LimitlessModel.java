package com.kltyton.sortie.client;

import com.github.mcmodderanchor.simplebedrockmodel.v1.common.resource.pojo.BedrockModelPOJO;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BakedModelInstance;
import com.google.gson.*;
import com.kltyton.sortie.Platform;
import com.kltyton.sortie.hangar.Vehicles;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.StringReader;
import java.util.HashMap;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.entity.Entity;

/** Only reparent existing cubes. Never move the windscreen, HUD, struts or
 * gear doors with the moving glass and tires. A replacement model wins. */
public final class LimitlessModel {
    private LimitlessModel(){}
    public static BedrockModelPOJO read(ResourceManager resources,Gson gson){
        var source=resources.getResource(Platform.id("ywzj_vehicle","models/bedrock/entity/j10c.json"));
        if(source.isEmpty())return null;
        try(var reader=source.get().openAsReader()){
            var data=JsonParser.parseReader(reader).getAsJsonObject();
            var bones=data.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones");
            var map=new HashMap<String,JsonObject>();
            for(var b:bones)map.put(b.getAsJsonObject().get("name").getAsString(),b.getAsJsonObject());
            if(!map.keySet().containsAll(java.util.List.of("bone19","all9","all10","all11","all12","Tyre","LeftTyre","RightTyre"))
                    ||map.containsKey("boarding_hood"))return null;
            var arch=map.get("all12");
            if(arch.getAsJsonArray("cubes").size()!=19||map.get("all10").getAsJsonArray("cubes").size()!=4
                    ||map.get("all11").getAsJsonArray("cubes").size()!=4)return null;
            var fixed=arch.deepCopy();
            fixed.addProperty("name","boarding_windscreen");
            var spine=new JsonArray();
            spine.add(arch.getAsJsonArray("cubes").remove(15));
            fixed.add("cubes",spine);
            bones.add(fixed);
            var hinge=joint("boarding_hood","root",0,47.2,-4.5);
            bones.add(hinge);
            for(String id:new String[]{"all10","all11","all12"})map.get(id).addProperty("parent","boarding_hood");
            tire(bones,map.get("Tyre"),"boarding_nose",0,4,0,3.51,-.109);
            tire(bones,map.get("LeftTyre"),"boarding_port",1,2,19.096,5.305,69.269);
            tire(bones,map.get("RightTyre"),"boarding_starboard",1,2,-19.096,5.305,69.269);
            LogUtils.getLogger().info("Boarding: articulated stock J-10C canopy and wheels");
            return GsonHelper.fromJson(gson,new StringReader(data.toString()),BedrockModelPOJO.class);
        }catch(IOException|RuntimeException failure){
            LogUtils.getLogger().warn("Could not articulate J-10C, leaving the supplied model intact",failure);
            return null;
        }
    }
    private static JsonObject joint(String name,String parent,double x,double y,double z){
        var b=new JsonObject();
        b.addProperty("name",name);b.addProperty("parent",parent);
        var pivot=new JsonArray();pivot.add(x);pivot.add(y);pivot.add(z);b.add("pivot",pivot);
        return b;
    }
    private static void tire(JsonArray bones,JsonObject leg,String name,int first,int count,double x,double y,double z){
        var cubes=leg.getAsJsonArray("cubes");
        if(cubes.size()!=(count==4?6:3))return;
        var tire=joint(name,leg.get("name").getAsString(),x,y,z);
        var rolling=new JsonArray();
        for(int i=0;i<count;i++)rolling.add(cubes.remove(first));
        tire.add("cubes",rolling);bones.add(tire);
    }
    public static void pose(Entity v,float partial,BakedModelInstance model){
        if(!Vehicles.key(v).equals("ywzj_vehicle:j10c"))return;
        var hood=model.getBone("boarding_hood");
        if(hood==null)return;
        // The stock root is turned 180 degrees about Y.
        float angle=Math.max(ServiceCrew.opening(v,partial),Canopy.apronAmount(v)*(float)Math.toRadians(56));
        hood.rotation.rotationX(angle);
        Canopy.opening(v,Math.toDegrees(angle));
        float travel=TowMotion.travel(v,partial);
        for(String name:new String[]{"boarding_port","boarding_starboard","boarding_nose"}){
            var wheel=model.getBone(name);
            if(wheel!=null)wheel.rotation.rotationX(-travel/(name.equals("boarding_nose")?.215f:.326f));
        }
    }
}

package com.kltyton.sortie.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

/** Split only the work copy. Reuse every face, winding, normal and UV exactly once. */
final class AssemblyMesh {
    interface Classifier { int group(int tag,float[] center,float[] size); }
    private static final float[] POINT={0,0,0};

    static Map<Integer,JsonObject> split(JsonObject bone,int tag,Classifier classifier){
        if(!bone.has("poly_mesh"))return Map.of();
        var mesh=bone.remove("poly_mesh").getAsJsonObject();
        var faces=mesh.get("polys");
        // Named topology (tri_list / quad_list) has implicit indexing.
        if(faces==null||!faces.isJsonArray()||!mesh.has("positions"))
            return Map.of(classifier.group(tag,POINT,POINT),mesh);
        var vertices=mesh.getAsJsonArray("positions");
        var sorted=new TreeMap<Integer,JsonArray>();
        for(var face:faces.getAsJsonArray()){
            if(!face.isJsonArray()||face.getAsJsonArray().size()==0)return Map.of(classifier.group(tag,POINT,POINT),mesh);
            var center=new float[3];
            for(var corner:face.getAsJsonArray()){
                if(!corner.isJsonArray()||corner.getAsJsonArray().size()<3)return Map.of(classifier.group(tag,POINT,POINT),mesh);
                int index=corner.getAsJsonArray().get(0).getAsInt();
                if(index<0||index>=vertices.size())return Map.of(classifier.group(tag,POINT,POINT),mesh);
                var vertex=vertices.get(index).getAsJsonArray();
                for(int i=0;i<3;i++)center[i]+=vertex.get(i).getAsFloat();
            }
            for(int i=0;i<3;i++)center[i]/=face.getAsJsonArray().size();
            int group=classifier.group(tag,center,POINT);
            sorted.computeIfAbsent(group,k->new JsonArray()).add(face);
        }
        if(sorted.size()==1)return Map.of(sorted.firstKey(),mesh);
        Map<Integer,JsonObject> result=new TreeMap<>();
        for(var bin:sorted.entrySet()){
            var part=new JsonObject();
            for(var e:mesh.entrySet())part.add(e.getKey(),e.getValue());
            var subset=bin.getValue();
            part.add("polys",subset);
            compact(part,subset,"positions",0);
            compact(part,subset,"normals",1);
            compact(part,subset,"uvs",2);
            result.put(bin.getKey(),part);
        }
        return result;
    }
    private static void compact(JsonObject part,JsonArray faces,String key,int field){
        if(!part.has(key))return;
        var old=part.getAsJsonArray(key);
        var kept=new JsonArray();
        var ids=new HashMap<Integer,JsonElement>();
        for(var face:faces)for(var corner:face.getAsJsonArray()){
            var tuple=corner.getAsJsonArray();
            int index=tuple.get(field).getAsInt();
            if(index<0||index>=old.size())continue;
            tuple.set(field,ids.computeIfAbsent(index,i->{
                kept.add(old.get(i));
                return new com.google.gson.JsonPrimitive(kept.size()-1);
            }));
        }
        part.add(key,kept);
    }
}

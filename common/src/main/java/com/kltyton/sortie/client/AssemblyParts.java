package com.kltyton.sortie.client;

import com.github.mcmodderanchor.simplebedrockmodel.v1.common.resource.pojo.BedrockModelPOJO;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.baked.BakedBedrockModel;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.baked.BakerOptions;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BakedModelInstance;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BoneState;
import com.google.gson.Gson;
import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.*;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

/** An independent work-in-progress mesh. Native vehicle poses, UVs and display lists are never edited. */
public final class AssemblyParts {
    private static final Map<BakedBedrockModel,Plan> SOURCES=Collections.synchronizedMap(new WeakHashMap<>());
    private static final Gson GSON=new Gson();
    private static Entity exhibit;
    private static BakedModelInstance original,preview;
    private static float progress;
    private AssemblyParts(){}

    public static BakedBedrockModel source(BakedBedrockModel baked,BedrockModelPOJO source,BakerOptions options){
        if(source!=null&&source.getGeometryModelNew()!=null&&source.getGeometryModelNew().getBones()!=null)
            SOURCES.put(baked,new Plan(source,options==null?BakerOptions.defaults():options));
        return baked;
    }
    private static Scene pass;
    private static Matrix4f inverse;
    private static Plan active;
    private static AssemblyLift lift;
    static void begin(Scene scene,Entity v,float u){
        exhibit=v;progress=u;pass=scene;
        if(u<1)inverse=new Matrix4f(scene.pose().last().pose()).invert();
    }
    static void rig(Scene scene,AssemblyCrane crane){
        if(lift!=null)lift.render(scene,exhibit,progress);
        if(active!=null&&active.next!=null)active.next.render(scene,exhibit,progress);
        if(active!=null&&crane!=null)crane.render(scene,exhibit,lift,active.next,progress);
    }
    static void end(){pass=null;exhibit=null;original=preview=null;inverse=null;active=null;lift=null;}
    public static void pose(Entity v,BakedModelInstance mesh){
        if(v!=exhibit||progress>=1)return;
        var plan=SOURCES.get(mesh.baseModel());
        if(plan==null)return;
        original=mesh;
        active=plan;
        preview=plan.sample(mesh,progress);
    }
    public static BakedModelInstance model(BakedModelInstance mesh,PoseStack stack){
        if(original!=mesh||preview==null)return mesh;
        if(inverse!=null){
            // The two renderers have different pivots, handedness and scale.
            // Measure at the point where the actual work mesh is submitted.
            lift=active.locate(inverse.mul(stack.last().pose()),progress);
            inverse=null;
        }
        return preview;
    }
    public static boolean inProgress(){return preview!=null;}
    public static boolean installed(String name){
        if(!inProgress())return true;
        int phase=role(name==null?"":name.toLowerCase(Locale.ROOT));
        return progress>=(phase<0?.78f:Math.max(.28f,(phase+.85f)/13));
    }

    // A tagged assembly moves as a unit, including anonymous descendants.
    private static int role(String n){
        if(n.contains("glass")||n.contains("hood")||n.contains("canopy")||n.contains("mirror")
                ||n.contains("light")||n.startsWith("deng")||n.contains("hud"))return 12;
        if(n.contains("missile")||n.contains("rocket")||n.contains("gun")||n.contains("barrel")
                ||n.contains("weapon")||n.contains("ammo")||n.startsWith("mg"))return 11;
        if(n.contains("door")||n.contains("cockpit")||n.contains("seat")||n.contains("chair"))return 10;
        if(n.contains("turret")||n.contains("rotor")||n.contains("paota")||n.contains("radar"))return 9;
        if(n.contains("tail")||n.contains("rudder")||n.contains("flap"))return 8;
        if(n.contains("wing")||n.contains("zuoyi")||n.contains("youyi")||n.contains("side"))return 6;
        if(n.contains("wheel")||n.contains("lun")||n.contains("gear")||n.startsWith("w_")
                ||n.contains("track")||n.contains("lvdai")||n.contains("qqlj")||n.startsWith("boarding_"))return 4;
        if(n.contains("engine")||n.contains("inlet")||n.contains("fuel")||n.equals("motor"))return 3;
        return -1;
    }

    /** The baker folds even hundreds of body cubes into a single root chunk. Partition
     * the original export before that fold and preserve the parent transforms. */
    private static final class Plan {
        private BedrockModelPOJO source;
        private final BakerOptions options;
        private BakedModelInstance work;
        private AssemblyLift next;
        private final List<Piece> pieces=new ArrayList<>();
        private final List<AssemblyLift> stages=new ArrayList<>();
        Plan(BedrockModelPOJO source,BakerOptions options){this.source=source;this.options=options;}
        private void build(){
            var tree=GSON.toJsonTree(source).getAsJsonObject();
            var bones=tree.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones");
            var names=new HashSet<>(options.animatedBones());
            var parents=new HashMap<String,String>();
            var groups=new LinkedHashMap<String,Integer>();
            var bounds=new Bounds();
            for(var bone:source.getGeometryModelNew().getBones()){
                parents.put(bone.getName(),bone.getParent());
                var triangles=bone.getPolyMesh();
                if(triangles!=null&&triangles.getPositions()!=null)
                    for(float[] point:triangles.getPositions())bounds.point(point);
                if(bone.getCubes()==null)continue;
                for(var cube:bone.getCubes())bounds.include(cube.getOrigin(),cube.getSize());
            }
            int count=bones.size();
            for(int i=0;i<count;i++){
                var raw=bones.get(i).getAsJsonObject();
                var bone=source.getGeometryModelNew().getBones()[i];
                String parent=bone.getName();
                int tag=-1;
                String n=parent;
                for(int level=0;n!=null&&tag<0&&level<count;level++,n=parents.get(n)){
                    tag=role(n.toLowerCase(Locale.ROOT));
                    if(!parents.containsKey(n))break;
                }
                var bins=new TreeMap<Integer,JsonArray>();
                if(raw.has("cubes")){
                    var cubes=raw.remove("cubes").getAsJsonArray();
                    raw.add("cubes",new JsonArray());
                    for(int k=0;k<cubes.size();k++){
                        var cube=bone.getCubes()[k];
                        int step=bounds.phase(tag,cube.getOrigin(),cube.getSize());
                        bins.computeIfAbsent(step,z->new JsonArray()).add(cubes.get(k));
                    }
                }
                var shells=AssemblyMesh.split(raw,tag,bounds::phase);
                for(int step:shells.keySet())bins.computeIfAbsent(step,z->new JsonArray());
                for(var bin:bins.entrySet()){
                    var child=new JsonObject();
                    String key="board_work_"+i+"_"+bin.getKey();
                    names.add(key);
                    groups.put(key,bin.getKey());
                    child.addProperty("name",key);
                    child.addProperty("parent",parent);
                    child.addProperty("mirror",bone.isMirror());
                    child.add("pivot",GSON.toJsonTree(new float[3]));
                    child.add("cubes",bin.getValue());
                    if(shells.containsKey(bin.getKey()))child.add("poly_mesh",shells.get(bin.getKey()));
                    bones.add(child);
                }
            }
            var keep=new HashSet<>(options.preservedBones());
            keep.addAll(groups.keySet());
            var recipe=new BakerOptions(names,keep,options.preservedBonePatterns(),true,false,false);
            work=BakedBedrockModel.bake(GSON.fromJson(tree,BedrockModelPOJO.class),recipe).createInstance();
            // Sparse exports still assemble all the way to the end, with no long dead intervals.
            var steps=new ArrayList<>(new TreeSet<>(groups.values()));
            // Index the intact work mesh once. Each lift follows the same attachment
            // transform as the triangles it carries, including folded roots.
            var byBone=new HashMap<Integer,Piece>();
            for(int step:steps){
                var stage=new AssemblyLift(step,stages.size(),steps.size(),bounds.travel()/16);
                stages.add(stage);
            }
            for(var e:groups.entrySet()){
                var state=work.getBone(e.getKey());
                var part=new Piece(state,stages.get(steps.indexOf(e.getValue())));
                pieces.add(part);
                byBone.put(state.index(),part);
            }
            for(var chunk:work.baseModel().chunks()){
                var piece=byBone.get(chunk.attachBoneIndex());
                if(piece==null)continue;
                if(chunk.hasQuads())piece.collect(chunk.quads().positions());
                if(chunk.hasVertices())piece.collect(chunk.vertices().positions());
            }
            source=null;
        }
        BakedModelInstance sample(BakedModelInstance nativeMesh,float u){
            if(work==null)build();
            work.resetPose();
            for(var from:nativeMesh.getBoneIndexes()){
                if(from==null)continue;
                var to=work.getBone(from.name());
                if(to==null)continue;
                to.visible=from.visible;
                to.illuminated=from.illuminated;
                to.rotation.set(from.rotation);
                to.rotationInEuler.set(from.rotationInEuler);
                to.x=from.x;to.y=from.y;to.z=from.z;
                to.xScale=from.xScale;to.yScale=from.yScale;to.zScale=from.zScale;
            }
            for(var part:pieces)part.state.visible=part.stage.present(u);
            return work;
        }
        AssemblyLift locate(Matrix4f model,float u){
            AssemblyLift current=null;
            next=null;
            for(int i=0;i<stages.size();i++){
                var stage=stages.get(i);
                if(stage.active(u))current=stage;
                else if(stage.feeding(u))next=stage;
            }
            if(current==null&&next==null)return null;
            if(current!=null)current.reset();
            if(next!=null)next.reset();
            for(var part:pieces)if(part.stage==current||part.stage==next)part.measure(work,model);
            var motion=current!=null&&current.ready()?current.offset(pass,exhibit,u):null;
            var load=next!=null&&next.ready()?next.offset(pass,exhibit,u):null;
            for(var part:pieces){
                if(part.stage==current&&motion!=null)part.shift(motion);
                else if(part.stage==next&&load!=null)part.shift(load);
            }
            return current;
        }
    }
    private static final class Piece {
        final BoneState state;
        final AssemblyLift stage;
        final Matrix4f matrix=new Matrix4f();
        final List<float[]> vertices=new ArrayList<>();
        Piece(BoneState state,AssemblyLift stage){this.state=state;this.stage=stage;}
        void collect(float[] positions){vertices.add(positions);}
        void measure(BakedModelInstance model,Matrix4f base){
            matrix.set(base).mul(model.getGlobalTransform(state.index()));
            if(Math.abs(matrix.determinant3x3())<1e-6)return;
            for(int i=state.parentIndex();i>=0;){
                var ancestor=model.getBone(i);
                if(!ancestor.visible)return;
                i=ancestor.parentIndex();
            }
            Vector3f p=new Vector3f();
            for(float[] points:vertices){
                for(int i=0;i+2<points.length;i+=3){
                    matrix.transformPosition(p.set(points[i],points[i+1],points[i+2]));
                    stage.include(p);
                }
            }
        }
        void shift(Vector3f motion){
            if(Math.abs(matrix.determinant3x3())<1e-6)return;
            Vector3f local=matrix.invert().transformDirection(new Vector3f(motion)).mul(16);
            state.x+=local.x;state.y+=local.y;state.z+=local.z;
        }
    }
    private static final class Bounds {
        final float[] min={Float.MAX_VALUE,Float.MAX_VALUE,Float.MAX_VALUE};
        final float[] max={-Float.MAX_VALUE,-Float.MAX_VALUE,-Float.MAX_VALUE};
        void point(float[] point){
            for(int i=0;i<3;i++){
                min[i]=Math.min(min[i],point[i]);
                max[i]=Math.max(max[i],point[i]);
            }
        }
        void include(float[] origin,float[] size){
            for(int i=0;i<3;i++){
                min[i]=Math.min(min[i],origin[i]);
                max[i]=Math.max(max[i],origin[i]+size[i]);
            }
        }
        float travel(){return Mth.clamp((max[2]-min[2])*.19f,9,38);}
        float centered(int i,float[] o,float[] size){
            return (2*o[i]+size[i]-min[i]-max[i])/Math.max(1,max[i]-min[i]);
        }
        int phase(int tag,float[] origin,float[] size){
            float x=centered(0,origin,size),y=centered(1,origin,size),z=centered(2,origin,size);
            if(tag==4||tag==6)return tag+(x>.025f||Math.abs(x)<=.025f&&z>0?1:0);
            if(tag>=0)return tag;
            if(y>.74)return 12;
            if(y>.39)return 9;
            if(Math.abs(x)>.41)return x<0?6:7;
            if(z>.38)return 1;
            if(z<-.38)return 2;
            if(y>.05)return 8;
            return 0;
        }
    }
}

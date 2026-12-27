package com.kltyton.sortie.client;

import com.github.mcmodderanchor.simplebedrockmodel.v1.common.resource.pojo.BedrockModelPOJO;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.baked.BakedBedrockModel;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.baked.BakerOptions;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BakedModelInstance;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BoneState;
import com.google.gson.Gson;
import com.kltyton.sortie.hangar.Vehicles;
import com.kltyton.sortie.hangar.VehicleGeometry;
import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.*;
import net.minecraft.world.phys.Vec3;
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
    private static AssemblyTransport transport;
    private static AssemblyCrane bridge;
    static void begin(Scene scene,Entity v,float u,AssemblyTransport floor,AssemblyCrane crane){
        transport=floor;bridge=crane;
        exhibit=v;progress=u;pass=scene;
        if(u<1)inverse=new Matrix4f(scene.pose().last().pose()).invert();
    }
    static void rig(Scene scene,AssemblyCrane crane){
        if(progress>=1)return;
        transport.paint(scene,active==null?List.of():active.stages);
        if(crane!=null)crane.render(scene,exhibit,lift,active==null?null:active.next,progress);
    }
    static void end(){transport=null;bridge=null;pass=null;exhibit=null;original=preview=null;inverse=null;active=null;lift=null;}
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
    // Only substitute the partitioned window subtree in the native translucent
    // pass. Door glass and all other models keep their own native draw calls.
    public static BakedModelInstance glazing(BakedModelInstance mesh,int index){
        if(active==null||!active.splitWindows||inverse!=null||preview==null||mesh!=original&&mesh!=preview)return null;
        return "window".equals(mesh.getBone(index).name())?preview:null;
    }
    public static boolean inProgress(){return preview!=null;}
    // The upstream renderer submits detachable and special pieces outside
    // the hull mesh. Carry them on their parent assembly in that pass too.
    public static void accessory(PoseStack stack,String bone,Runnable render){
        if(active==null||inverse!=null){render.run();return;}
        AssemblyLift step=active.attachment.get(bone);
        if(step==null)step=active.trim;
        if(step==null||step.shift()==Vec3.ZERO){render.run();return;}
        var d=active.worldToRender.transformDirection(step.shift().toVector3f());
        stack.pushPose();
        try{stack.translate(d.x,d.y,d.z);render.run();}
        finally{stack.popPose();}
    }

    // Detached parts are invisible in the hull pass. Advertise their transforms
    // for measurement only. The native unit remains the sole owner of its draw.
    public static boolean collecting(Entity vehicle){return exhibit==vehicle&&active!=null&&!active.routed;}
    public static void carrier(String name,boolean wheel){
        if(name!=null)active.detached.put(name,wheel);
    }

    /** The baker folds even hundreds of body cubes into a single root chunk. Partition
     * the original export before that fold and preserve the parent transforms. */
    private static final class Plan {
        private BedrockModelPOJO source;
        private final BakerOptions options;
        private BakedModelInstance work;
        private AssemblyLift next;
        private final Map<String,AssemblyLift> attachment=new HashMap<>();
        private final Map<String,Boolean> detached=new HashMap<>();
        private final Map<String,String> parents=new HashMap<>();
        private AssemblyLift trim;
        private AssemblyRecipe line;
        private boolean routed,splitWindows;
        private final Matrix4f worldToRender=new Matrix4f();
        private final List<Piece> pieces=new ArrayList<>();
        private final List<AssemblyLift> stages=new ArrayList<>();
        Plan(BedrockModelPOJO source,BakerOptions options){this.source=source;this.options=options;}
        private void build(){
            var tree=GSON.toJsonTree(source).getAsJsonObject();
            var bones=tree.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones");
            var names=new HashSet<>(options.animatedBones());
            line=new AssemblyRecipe(Vehicles.key(exhibit),Vehicles.kind(exhibit));
            var owners=new HashMap<String,String>();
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
                int tag=line.module(parent,parents);
                AssemblyMesh.Classifier classifier=(type,origin,size)->bounds.phase(line,parent,-1,0,type,origin,size);
                var bins=new TreeMap<Integer,JsonArray>();
                if(raw.has("cubes")){
                    var cubes=raw.remove("cubes").getAsJsonArray();
                    raw.add("cubes",new JsonArray());
                    if(parent.equals("window")&&cubes.size()==4&&line.cut(parent,0,4,tag,0,0,0)==13)splitWindows=true;
                    for(int k=0;k<cubes.size();k++){
                        var cube=bone.getCubes()[k];
                        int step=bounds.phase(line,parent,k,cubes.size(),tag,cube.getOrigin(),cube.getSize());
                        bins.computeIfAbsent(step,z->new JsonArray()).add(cubes.get(k));
                    }
                }
                var shells=AssemblyMesh.split(raw,tag,classifier);
                for(int step:shells.keySet())bins.computeIfAbsent(step,z->new JsonArray());
                for(var bin:bins.entrySet()){
                    var child=new JsonObject();
                    String key="board_work_"+i+"_"+bin.getKey();
                    names.add(key);
                    groups.put(key,bin.getKey());
                    owners.put(key,parent);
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
            var byBone=new HashMap<Integer,Piece>();
            for(var e:groups.entrySet()){
                var state=work.getBone(e.getKey());
                var part=new Piece(state,e.getValue(),owners.get(e.getKey()));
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
            // The host may leave the transparent root hidden between passes.
            // Include it in measurement before renderToBuffer hides it again.
            if(splitWindows)work.getBone("window").visible=true;
            // No visibility keyframes. Every staged triangle has one continuous
            // path from its carrier to the original assembly transform.
            for(var part:pieces)part.state.visible=true;
            return work;
        }
        private void bind(){
            for(var part:pieces){
                String name=part.owner;
                for(int i=0;name!=null&&i<=parents.size();i++,name=parents.get(name)){
                    Boolean wheel=detached.get(name);
                    if(wheel==null)continue;
                    part.carrier=name;
                    if(wheel)part.module=line.runningGear()?AssemblyRecipe.WHEEL:AssemblyRecipe.GEAR;
                    break;
                }
            }
        }

        private void route(){
            var size=VehicleGeometry.profile(exhibit);
            var base=exhibit.position().subtract(pass.camera());
            var localYaw=(float)Math.toRadians(exhibit.getYRot());
            // A wheel can be an empty parent over a rim, tyre, hub and brake.
            // Measure the complete subtree once, even for the hidden hull bone.
            var anchors=new HashMap<String,Bounds>();
            for(var part:pieces)if(part.measured&&part.carrier!=null){
                var bounds=anchors.computeIfAbsent(part.carrier,k->new Bounds());
                bounds.point(part.low);bounds.point(part.high);
            }
            var carriers=new HashMap<String,Integer>();
            var lanes=new TreeSet<Integer>();
            for(var part:pieces){
                if(!part.measured)continue;
                var box=anchors.get(part.carrier);
                var center=box==null?new Vec3((part.low.x+part.high.x)*.5,(part.low.y+part.high.y)*.5,
                        (part.low.z+part.high.z)*.5):box.center();
                var pos=center.subtract(base).yRot(localYaw);
                int lane=line.lane(part.module,pos.x/Math.max(.4,size.halfWidth()),
                        pos.y/Math.max(.4,size.height()),pos.z/Math.max(.6,size.halfLength()));
                if(part.carrier!=null){
                    Integer known=carriers.putIfAbsent(part.carrier,lane);
                    if(known!=null)lane=known;
                }
                part.group=lane;
                lanes.add(lane);
            }
            if(lanes.isEmpty())return;
            var byId=new AssemblyLift[8];
            for(int id:line.order())if(lanes.contains(id)){
                var stage=new AssemblyLift(id,stages.size(),lanes.size(),line);
                stages.add(stage);
                byId[id]=stage;
            }
            trim=stages.get(stages.size()-1);
            for(var p:pieces){
                p.stage=p.measured?byId[p.group]:trim;
                if(!p.measured)continue;
                attachment.putIfAbsent(p.owner,p.stage);
                if(p.carrier!=null)attachment.put(p.carrier,p.stage);
            }
        }
        AssemblyLift locate(Matrix4f model,float u){
            AssemblyLift current=null;
            next=null;
            worldToRender.set(model).invert();
            if(!routed){
                bind();
                for(var part:pieces)part.measure(work,model);
                route();
                if(stages.isEmpty())return null;
                routed=true;
            }else for(var part:pieces)if(part.stage.measuring(u))part.measure(work,model);
            for(var stage:stages){
                stage.reset(u);
                if(stage.active(u))current=stage;
                else if(next==null&&u<stage.start)next=stage;
            }
            for(var part:pieces)if(part.measured&&part.stage.measuring(u)){
                part.stage.include(part.low,part.high,part.carrier==null?part.state.name():part.carrier);
            }
            for(var stage:stages)if(stage.ready())stage.contacts();
            for(var part:pieces)if(part.measured&&part.stage.ready())part.probe();
            for(var stage:stages)stage.place(pass,exhibit,transport,bridge);
            for(var part:pieces){
                var d=part.stage.shift();
                if(part.measured&&d!=Vec3.ZERO)part.shift(d.toVector3f());
            }
            return current;
        }
    }
    private static final class Piece {
        final BoneState state;
        AssemblyLift stage;
        int group;
        int module;
        final String owner;
        String carrier;
        final Vector3f low=new Vector3f(),high=new Vector3f(),point=new Vector3f();
        final Matrix4f matrix=new Matrix4f();
        final List<float[]> vertices=new ArrayList<>();
        Piece(BoneState state,int module,String owner){
            this.state=state;this.module=module;this.owner=owner;
        }
        void collect(float[] positions){vertices.add(positions);}
        boolean measured;
        void measure(BakedModelInstance model,Matrix4f base){
            measured=false;
            matrix.set(base).mul(model.getGlobalTransform(state.index()));
            if(Math.abs(matrix.determinant3x3())<1e-6)return;
            for(int i=state.parentIndex();carrier==null&&i>=0;){
                var ancestor=model.getBone(i);
                if(!ancestor.visible)return;
                i=ancestor.parentIndex();
            }
            low.set(Float.POSITIVE_INFINITY);high.set(Float.NEGATIVE_INFINITY);
            Vector3f p=point;
            for(float[] points:vertices){
                for(int i=0;i+2<points.length;i+=3){
                    matrix.transformPosition(p.set(points[i],points[i+1],points[i+2]));
                    low.min(p);high.max(p);
                }
            }
            measured=low.isFinite()&&high.isFinite();
        }
        void probe(){
            var p=point;
            for(float[] points:vertices)for(int i=0;i+2<points.length;i+=3){
                matrix.transformPosition(p.set(points[i],points[i+1],points[i+2]));
                stage.probe(p);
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
        float centered(int i,float[] o,float[] size){
            return (2*o[i]+size[i]-min[i]-max[i])/Math.max(1,max[i]-min[i]);
        }
        void point(Vector3f point){point(new float[]{point.x,point.y,point.z});}
        Vec3 center(){return new Vec3((min[0]+max[0])*.5,(min[1]+max[1])*.5,(min[2]+max[2])*.5);}
        int phase(AssemblyRecipe line,String bone,int index,int count,int tag,float[] origin,float[] size){
            int module=line.cut(bone,index,count,tag,centered(0,origin,size),centered(1,origin,size),centered(2,origin,size));
            // Split anonymous panels before baking. A named door remains a rigid assembly.
            return tag==AssemblyRecipe.BODY&&module==AssemblyRecipe.SIDE?(origin[0]+size[0]*.5f<0?5:6):module;
        }
    }
}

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
    public static boolean inProgress(){return preview!=null;}
    // The upstream renderer submits detachable and special pieces outside
    // the hull mesh. Carry them on their parent assembly in that pass too.
    public static void accessory(PoseStack stack,String bone,Runnable render){
        if(active==null||inverse!=null){render.run();return;}
        int id=active.attachment.getOrDefault(bone,7);
        AssemblyLift step=null;
        for(var stage:active.stages)if(stage.ready()&&(stage.section==id||step==null||id==7))step=stage;
        if(step==null||step.shift()==Vec3.ZERO){render.run();return;}
        var d=active.worldToRender.transformDirection(step.shift().toVector3f());
        stack.pushPose();
        try{stack.translate(d.x,d.y,d.z);render.run();}
        finally{stack.popPose();}
    }

    // A tagged assembly moves as a unit, including anonymous descendants.
    private static int role(String n){
        if(n.contains("glass")||n.contains("hood")||n.contains("canopy")||n.contains("mirror")
                ||n.contains("light")||n.startsWith("deng")||n.contains("hud"))return 12;
        if(n.contains("huojiandan")||n.contains("guajia")||n.contains("hanger")||n.contains("missile")||n.contains("rocket")||n.contains("gun")||n.contains("barrel")
                ||n.contains("weapon")||n.contains("ammo")||n.startsWith("mg"))return 11;
        if(n.contains("door")||n.contains("cockpit")||n.contains("seat")||n.contains("chair"))return 10;
        if(n.contains("turret")||n.contains("rotor")||n.contains("paota")||n.contains("radar"))return 9;
        if(n.contains("tail")||n.contains("rudder")||n.contains("weiyi"))return 8;
        if(n.contains("flap")||n.contains("wing")||n.contains("zuoyi")||n.contains("youyi")||n.contains("side"))return 6;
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
        private final Map<String,Integer> attachment=new HashMap<>();
        private final Map<String,Integer> categories=new HashMap<>();
        private final Map<String,String> owners=new HashMap<>();
        private boolean routed;
        private final Matrix4f worldToRender=new Matrix4f();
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
                    owners.put(key,parent);
                    categories.put(key,tag);
                    attachment.putIfAbsent(parent,bin.getKey());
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
                var stage=new AssemblyLift(step,stages.size(),steps.size());
                stages.add(stage);
            }
            for(var e:groups.entrySet()){
                var state=work.getBone(e.getKey());
                var part=new Piece(state,stages.get(steps.indexOf(e.getValue())),categories.get(e.getKey()),owners.get(e.getKey()));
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
            // No visibility keyframes. Every staged triangle has one continuous
            // path from its carrier to the original assembly transform.
            for(var part:pieces)part.state.visible=true;
            return work;
        }
        // A rotated rack can have its exported cubes on the opposite side
        // of the aeroplane. Route by the assembled pose, in bay axes. Use
        // the same order for polygons, solid parts and the accessory pass.
        private void route(){
            var size=com.kltyton.sortie.hangar.VehicleGeometry.profile(exhibit);
            boolean fixed=com.kltyton.sortie.hangar.Vehicles.kind(exhibit).equals("AIRPLANE");
            var ids=new LinkedHashSet<Integer>();
            var base=exhibit.position().subtract(pass.camera());
            for(var part:pieces){
                if(!part.measured)continue;
                var pos=new Vec3((part.low.x+part.high.x)*.5,(part.low.y+part.high.y)*.5,
                        (part.low.z+part.high.z)*.5).subtract(base).yRot((float)Math.toRadians(exhibit.getYRot()));
                double x=pos.x/Math.max(.4,size.halfWidth()),z=pos.z/Math.max(.6,size.halfLength());
                int id=part.stage.section,tag=part.category;
                if(fixed){
                    if(tag==4)id=Math.abs(x)<.115&&z>.2?1:x<0?3:4;
                    else if(tag==8||z<-.59)id=2;
                    else if(Math.abs(x)>.245||tag==11&&Math.abs(x)>.16)id=x<0?5:6;
                    else if(tag==12||tag==10)id=7;
                    else if(z>.375)id=1;
                    else if(z<-.31||tag==3)id=2;
                    else id=0;
                }else if(tag==4)id=x<0?3:4;
                else if(tag==9||tag==10||tag==12)id=7;
                else if(id==5||id==6)id=x<0?5:6;
                part.group=id;
                ids.add(id);
            }
            if(ids.isEmpty())return;
            stages.clear();
            // Set the landing gear on the floor jig before lowering the
            // wings over it. A sling must never pass through a finished panel.
            for(int id:new int[]{0,1,2,3,4,5,6,7})if(ids.contains(id))
                stages.add(new AssemblyLift(id,stages.size(),ids.size()));
            for(var p:pieces){
                p.stage=stages.get(0);
                for(var lift:stages)if(lift.section==p.group){p.stage=lift;break;}
                if(p.measured)attachment.put(p.owner,p.stage.section);
            }
        }
        AssemblyLift locate(Matrix4f model,float u){
            AssemblyLift current=null;
            next=null;
            worldToRender.set(model).invert();
            if(!routed){
                for(var part:pieces)part.measure(work,model);
                route();
                routed=true;
            }else for(var part:pieces)if(!part.stage.done(u))part.measure(work,model);
            for(var stage:stages){
                stage.reset(u);
                if(stage.active(u))current=stage;
                else if(next==null&&u<stage.start)next=stage;
            }
            for(var part:pieces)if(part.measured&&!part.stage.done(u)){
                part.stage.include(part.low);part.stage.include(part.high);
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
        final int category;
        final String owner;
        final Vector3f low=new Vector3f(),high=new Vector3f(),point=new Vector3f();
        final Matrix4f matrix=new Matrix4f();
        final List<float[]> vertices=new ArrayList<>();
        Piece(BoneState state,AssemblyLift stage,int category,String owner){
            this.state=state;this.stage=stage;this.category=category;this.owner=owner;group=stage.section;
        }
        void collect(float[] positions){vertices.add(positions);}
        boolean measured;
        void measure(BakedModelInstance model,Matrix4f base){
            measured=false;
            matrix.set(base).mul(model.getGlobalTransform(state.index()));
            if(Math.abs(matrix.determinant3x3())<1e-6)return;
            for(int i=state.parentIndex();i>=0;){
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
        int phase(int tag,float[] origin,float[] size){
            float x=centered(0,origin,size),y=centered(1,origin,size),z=centered(2,origin,size);
            // Keep a complete left/right running train, outboard panel, nose,
            // stern, main frame and glazing. A bare export still splits by space.
            if(tag==12||tag==10&&Math.abs(x)<.32||tag<0&&y>.74&&Math.abs(x)<.34)return 7;
            if(tag==4)return x<0?3:4;
            if(tag==6||Math.abs(x)>.41||tag==11&&Math.abs(x)>.22)return x<0?5:6;
            if(tag==8||tag==3||z>.39)return 2;
            if(z<-.37)return 1;
            if(tag==9||y>.40)return 7;
            return 0;
        }
    }
}

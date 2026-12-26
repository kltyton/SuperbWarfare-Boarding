package com.kltyton.sortie.client;

import com.kltyton.sortie.ClientHooks;
import com.kltyton.sortie.Platform;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import net.minecraft.server.packs.resources.ResourceManager;
import com.kltyton.sortie.hangar.Vehicles;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import org.joml.Quaternionf;

/** Optional curved glazing. Only the selected resource pack supplies sections. */
public final class Canopy {
    private static final Map<Entity,Float> openings=new WeakHashMap<>();
    // Only render-only apron clones are registered here. A normal parked
    // preview never inherits a boarding or standby pose from a shared mesh.
    private static final Map<Entity,Float> apronHoods=new WeakHashMap<>();
    static void apron(Entity v,float amount){
        if(amount>0)apronHoods.put(v,amount);
        else apronHoods.remove(v);
    }
    public static float apronAmount(Entity v){return apronHoods.getOrDefault(v,0f);}
    public static void opening(Entity v,double degrees){openings.put(v,(float)Math.toRadians(degrees));}
    private static final Minecraft MC=Minecraft.getInstance();
    private static final List<Draw> queue=new ArrayList<>();
    private static final Map<Entity,Probe> probes=new WeakHashMap<>();
    private record Draw(Entity vehicle,Shell shell,float partial,boolean preview){}
    private record Vertex(Vec3 at,Vec3 normal){}
    private record Section(double z,double sill,double crown,double width,double rake){}
    private record Joint(double y,double z,double arch){}
    // Coordinates in the rendered vehicle basis. The forward windshield
    // stays on the fuselage, sharing the seal with the movable hood at rest.
    private static final Map<String,Joint> JOINTS=Map.of(
        "superbwarfare:j_16",new Joint(57.5/16,48.2/16,6.363),
        "superbwarfare:a_10a",new Joint(44.5/16,37.4/16,54.5/16),
        "ywzj_vehicle:j10c",new Joint(47.2/16,(47.7+4.5)/16,5.18));
    private static Map<String,Shell> glass=Map.of();
    static boolean enabled(){return !glass.isEmpty();}
    static boolean covers(String key){return glass.containsKey(key);}
    static void reload(ResourceManager resources){
        queue.clear();
        probes.clear();
        glass=Map.of();
        var data=resources.getResource(Platform.id("sortie","canopy/shapes.json"));
        if(data.isEmpty())return;
        try(var reader=data.get().openAsReader()){
            Map<String,Section[]> models=new Gson().fromJson(reader,new TypeToken<Map<String,Section[]>>(){}.getType());
            var loaded=new HashMap<String,Shell>();
            for(var entry:models.entrySet()){
                var sections=entry.getValue();
                if(sections.length<2||sections.length>64)throw new IllegalArgumentException(entry.getKey());
                double last=Double.NEGATIVE_INFINITY;
                for(var s:sections){
                    if(!(s.z>last&&Math.abs(s.z)<128&&s.sill<s.crown&&s.sill>-32&&s.crown<32&&s.width>0&&s.width<16))
                        throw new IllegalArgumentException("Invalid canopy section for "+entry.getKey());
                    last=s.z;
                }
                loaded.put(entry.getKey(),new Shell(JOINTS.get(entry.getKey()),sections));
            }
            glass=Map.copyOf(loaded);
            LogUtils.getLogger().info("Sortie rounded canopies loaded for {}",glass.keySet());
        }catch(IOException|RuntimeException ex){
            LogUtils.getLogger().warn("Cannot load rounded canopies from {}. Keeping original surfaces.",data.get().sourcePackId(),ex);
        }
    }
    private static final int ARC=16;
    private static final class Shell {
        final Vertex[] mesh;
        final Vec3 center,hinge;
        final Shell windshield;
        Shell(Joint joint,Section... sections){
            hinge=joint==null?null:new Vec3(0,joint.y,joint.z);
            Shell front=null;
            if(joint!=null){
                for(int i=1;i<sections.length-1;i++){
                    if(Math.abs(sections[i].z-joint.arch)>.10)continue;
                    front=new Shell(null,Arrays.copyOfRange(sections,i,sections.length));
                    sections=Arrays.copyOf(sections,i+1);
                    break;
                }
            }
            windshield=front;
            center=new Vec3(0,sections[sections.length/2].crown,(sections[0].z+sections[sections.length-1].z)*.5);
            mesh=new Vertex[sections.length*(ARC+1)];
            for(int j=0;j<sections.length;j++)for(int i=0;i<=ARC;i++){
                var s=sections[j];
                double theta=Math.PI*(i/(double)ARC-.5);
                Vec3 side=new Vec3(s.width*Math.cos(theta),-(s.crown-s.sill)*Math.sin(theta),0);
                Vec3 along=point(sections[Math.min(j+1,sections.length-1)],theta)
                        .subtract(point(sections[Math.max(j-1,0)],theta));
                mesh[j*(ARC+1)+i]=new Vertex(point(s,theta),along.cross(side).normalize());
            }
        }
        private static Vec3 point(Section s,double theta){
            return new Vec3(s.width*Math.sin(theta),s.sill+(s.crown-s.sill)*Math.cos(theta),s.z-s.rake*(1-Math.cos(theta)));
        }
    }
    // Directional samples of the surrounding blocks and real sky visibility.
    // Stagger updates while moving. Probes are keyed by the render entity and
    // contain no reference to the world, so switching models releases them.
    private static final class Probe {
        static final int WIDTH=32,HEIGHT=14;
        final int[] samples=new int[WIDTH*HEIGHT];
        long tick=Long.MIN_VALUE;
        int index;
        Vec3 origin;
        void update(Entity v,Vec3 eye){
            long now=v.level().getGameTime();
            if(now==tick)return;
            boolean initial=origin==null;
            int count=initial?WIDTH*HEIGHT/4:origin.distanceToSqr(eye)>1?24:8;
            tick=now;origin=eye;
            for(int i=0;i<count;i++){
                int k;
                if(initial)k=i%(WIDTH/2)*2+i/(WIDTH/2)*2*WIDTH;
                else{k=index;index=(index+137)%samples.length;}
                double az=(k%WIDTH+.5)*Math.PI*2/WIDTH;
                double el=((k/WIDTH+.5)/HEIGHT-.5)*Math.PI;
                Vec3 ray=new Vec3(Math.sin(az)*Math.cos(el),Math.sin(el),Math.cos(az)*Math.cos(el));
                Vec3 to=eye.add(ray.scale(24));
                var hit=v.level().clip(new ClipContext(eye,to,ClipContext.Block.VISUAL,ClipContext.Fluid.NONE,v));
                if(hit.getType()==HitResult.Type.MISS)samples[k]=-1;
                else{
                    BlockPos pos=hit.getBlockPos();
                    var block=v.level().getBlockState(pos);
                    samples[k]=block.getLightEmission()>5?0xdaf3ff:block.getMapColor(v.level(),pos).col;
                }
                if(initial)samples[k+1]=samples[k+WIDTH]=samples[k+WIDTH+1]=samples[k];
            }
        }
        private int color(int x,int y,int sky){
            int c=samples[Mth.clamp(y,0,HEIGHT-1)*WIDTH+Math.floorMod(x,WIDTH)];
            if(c==-1)return sky;
            if(c==0xdaf3ff)return c;
            if(c==0)return 0x516277;
            return mix(0x172a3b,c,.37);
        }
        int sample(Vec3 r,int sky){
            double u=Math.atan2(r.x,r.z)*WIDTH/(2*Math.PI)-.5;
            double v=(.5+Math.asin(Mth.clamp(r.y,-1,1))/Math.PI)*HEIGHT-.5;
            int i=Mth.floor(u),j=Mth.floor(v);
            return mix(mix(color(i,j,sky),color(i+1,j,sky),u-i),mix(color(i,j+1,sky),color(i+1,j+1,sky),u-i),v-j);
        }
    }
    private static int mix(int a,int b,double t){
        int r=(int)Mth.lerp(t,a>>16&255,b>>16&255),g=(int)Mth.lerp(t,a>>8&255,b>>8&255);
        return r<<16|g<<8|(int)Mth.lerp(t,a&255,b&255);
    }
    static void begin(){queue.clear();}
    static void submit(Entity v,float partial,boolean preview){
        if(!enabled()||v.isInvisible()||!Vehicles.isVehicle(v))return;
        Shell shell=glass.get(Vehicles.key(v));
        if(shell!=null&&MC.gameRenderer.getMainCamera().getPosition().distanceToSqr(v.position())<120*120)
            queue.add(new Draw(v,shell,partial,preview));
    }
    static void finish(PoseStack pose,MultiBufferSource.BufferSource source,Vec3 camera){
        if(queue.isEmpty())return;
        for(var draw:queue)paint(draw,pose,source,camera);
        source.endBatch(RenderType.debugQuads());
        queue.clear();
    }
    private static Vec3 transform(Quaternionf turn,Vec3 a){
        var result=turn.transform(a.toVector3f());
        return new Vec3(result.x,result.y,result.z);
    }
    private static void paint(Draw draw,PoseStack pose,MultiBufferSource.BufferSource source,Vec3 camera){
        var v=draw.vehicle;
        float t=draw.partial;
        double pivot=Vehicles.pivot(v);
        float pitch=Vehicles.pitch(v,t),yaw=v.getViewYRot(t),roll=Vehicles.roll(v,t);
        var turn=new Quaternionf().rotationYXZ(-yaw*Mth.DEG_TO_RAD,pitch*Mth.DEG_TO_RAD,roll*Mth.DEG_TO_RAD);
        Vec3 origin=(draw.preview?v.position():FlightDirector.position(v,t).add(FlightDirector.correction(v,t))).add(0,pivot,0)
                .subtract(transform(turn,new Vec3(0,pivot,0)));
        if(draw.shell.windshield!=null)
            paint(new Draw(v,draw.shell.windshield,t,draw.preview),pose,source,camera);
        Float angle=draw.shell.hinge==null||draw.preview&&apronAmount(v)==0?null:openings.remove(v);
        if(angle!=null&&angle>.0001f){
            Vec3 hinge=draw.shell.hinge;
            origin=origin.add(transform(turn,hinge));
            turn.rotateX(-angle);
            origin=origin.subtract(transform(turn,hinge));
        }
        Vec3 center=origin.add(transform(turn,draw.shell.center));
        if(camera.distanceToSqr(center)<1.15||!draw.preview&&MC.player.getVehicle()==v&&MC.getCameraEntity()==MC.player&&MC.options.getCameraType().isFirstPerson())return;
        var probe=probes.computeIfAbsent(v,k->new Probe());
        probe.update(v,center);
        double sun=MC.level.getSunAngle(t),day=Mth.clamp(Math.cos(sun)*1.7+.3,0,1);
        Vec3 light=new Vec3(-Math.sin(sun),Math.cos(sun),0);
        int sky=mix(0x23364d,0x81b6e1,day);
        double weather=MC.level.getRainLevel(t);
        var mesh=draw.shell.mesh;
        var coords=new Vec3[mesh.length];
        var colors=new int[mesh.length];
        for(int i=0;i<mesh.length;i++){
            Vertex vertex=mesh[i];
            Vec3 at=origin.add(transform(turn,vertex.at));
            Vec3 normal=transform(turn,vertex.normal);
            Vec3 view=camera.subtract(at).normalize();
            double facing=normal.dot(view);
            if(facing<-.03)continue;
            Vec3 reflected=normal.scale(2*facing).subtract(view);
            double horizon=Math.pow(1-Math.abs(reflected.y),5);
            int outside=mix(sky,0xd1e0e9,day*(horizon*.68+weather*.28));
            int reflection=probe.sample(reflected,outside);
            double fresnel=Math.pow(1-Mth.clamp(facing,0,1),4);
            double glint=Math.pow(Math.max(0,reflected.dot(light)),64)*day*(1-weather);
            int tint=mix(0x152c40,reflection,.52+.45*fresnel);
            tint=mix(tint,0xf4fcff,Math.min(1,glint+.28*horizon*day));
            double opacity=Math.min(.94,.53+.37*fresnel+.32*glint);
            colors[i]=((int)(255*opacity)<<24)|tint;
            coords[i]=at.subtract(camera);
        }
        var batch=source.getBuffer(RenderType.debugQuads());
        var matrix=pose.last().pose();
        for(int i=0;i+ARC+2<mesh.length;i++){
            int b=i+ARC+1;
            if(i%(ARC+1)==ARC||coords[i]==null||coords[b]==null||coords[i+1]==null||coords[b+1]==null)continue;
            for(int corner=0;corner<4;corner++){
                int k=switch(corner){case 0->i;case 1->b;case 2->b+1;default->i+1;};
                var point=coords[k];
                ClientHooks.hologramVertex(batch,matrix,(float)point.x,(float)point.y,(float)point.z,colors[k]);
            }
        }
        RainFilm.draw(v,center,coords,ARC,t,batch,matrix);
    }
}

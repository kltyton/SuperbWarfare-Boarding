import com.google.gson.*;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import javax.imageio.ImageIO;

/** Generate material maps at the original pixel density. Never emit a base texture. */
public final class FleetPaint {
    private static final String ROOT="assets/superbwarfare/";
    // LabPBR smoothness, F0 / conductor ID, porosity, LumenFX material zone (ARGB).
    // Zones 240–247 have no built-in textile or vinyl BRDF. That keeps the
    // authored gloss of rubber, armour and paint instead of forcing vinyl's
    // 65% minimum smoothness. Metal and fabric still use the LumenFX lobes.
    private enum Finish {
        PAINT(169,15,1,0xf00bd511), ARMOR(108,11,5,0xf1209642), MARINE(186,13,1,0xf205e315),
        STEEL(159,230,0,0xde008b39), HOT(126,230,0,0xde006e54), RIM(177,232,0,0xde00ac2c),
        FIBRE(42,8,37,0x58cb1053), TREAD(47,7,7,0xf4244743), TRACK(112,230,0,0xde00624c), WINDOW(249,27,0,0xf300f500), LAMP(209,12,0,0xf700ce03),
        RECESS(68,9,5,0xf5295040), STRUT(210,233,0,0xde00c51b), FIN(150,14,2,0xf611ba1c);
        final int gloss,metal,pores,zone;
        Finish(int gloss,int metal,int pores,int zone){
            this.gloss=gloss;this.metal=metal;this.pores=pores;this.zone=zone;
        }
    }
    private static final Set<String> AIR=Set.of("j_16","a_10a","ah_6","ac_130h","ju_87","mi_28",
            "j10c","j36","rafale","z10","ah64d","quadcopter","kirov","kv_16","tom_6");
    private final Finish skin;
    private final int w,h;
    private final byte[] finish;
    private final BitSet apertures=new BitSet();
    private boolean pane;
    private final BufferedImage glazing;
    private final int[] island;
    private double sx,sy;
    private final BufferedImage normal,specular,zone;
    private final int[] n,s,z;
    private static int[] data(BufferedImage img){return ((DataBufferInt)img.getRaster().getDataBuffer()).getData();}
    private static int clamp(int i){return Math.max(0,Math.min(255,i));}
    private static double num(JsonArray a,int i){return a.get(i).getAsDouble();}
    private static String name(JsonObject b,String key){return b.has(key)?b.get(key).getAsString():"";}
    private BufferedImage image(){return new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);}
    FleetPaint(String id,List<JsonObject> models,BufferedImage base){
        skin=AIR.contains(id)?Finish.PAINT:id.contains("boat")?Finish.MARINE:Finish.ARMOR;
        w=base.getWidth();h=base.getHeight();
        normal=image();specular=image();zone=image();glazing=image();
        n=data(normal);s=data(specular);z=data(zone);
        finish=new byte[w*h];island=new int[w*h];
        Arrays.fill(finish,(byte)skin.ordinal());
        // Scan the least detailed model first. Shared UVs keep the high-detail
        // mesh's material and islands, without losing secondary or cabin-only UVs.
        for(int i=models.size()-1;i>=0;i--)mapModel(id,models.get(i));
        relief(id,base.getRGB(0,0,w,h,null,0,w));
    }
    private void mapModel(String id,JsonObject model){
        var desc=model.getAsJsonObject("description");
        sx=(double)w/desc.get("texture_width").getAsInt();
        sy=(double)h/desc.get("texture_height").getAsInt();
        Map<String,JsonObject> tree=new HashMap<>();
        var bones=model.getAsJsonArray("bones");
        for(var e:bones){var b=e.getAsJsonObject();tree.put(name(b,"name"),b);}
        for(var e:bones){
            var bone=e.getAsJsonObject();
            // Muzzle-flash planes have their own runtime texture. Their full-atlas
            // UV rectangle must not reclassify a complete vehicle as bare steel.
            String local=name(bone,"name").toLowerCase(Locale.ROOT);
            if(local.matches("(flare|muzzleflash|muzzle_flash|fireflash)\\d*"))continue;
            StringBuilder labels=new StringBuilder();
            for(JsonObject b=bone;b!=null&&labels.length()<512;b=tree.get(name(b,"parent")))labels.append(name(b,"name")).append(' ');
            var parts=labels.toString().toLowerCase(Locale.ROOT);
            Finish material=part(id,parts);
            if(bone.has("poly_mesh"))mesh(id,local,material,bone.getAsJsonObject("poly_mesh"));
            if(!bone.has("cubes"))continue;
            int index=-1;
            for(var el:bone.getAsJsonArray("cubes")){
                index++;
                var c=el.getAsJsonObject();var uv=c.get("uv");if(uv==null)continue;
                Finish f=material;
                // A wheel bone can include the bright hydraulic ram and dark tyre.
                if(f==Finish.TREAD||f==Finish.STRUT){
                    var size=c.getAsJsonArray("size");
                    double a=num(size,0),b=num(size,1),d=num(size,2);
                    if(b>2*Math.max(a,d)&&!id.equals("wheel_chair")&&!id.equals("lav_150"))f=Finish.STRUT;
                    else if(b>=4&&d>=4&&a<.76*b&&Math.abs(b-d)<b*.19)f=Finish.TREAD;
                }
                if(uv.isJsonObject()){
                    for(var side:uv.getAsJsonObject().entrySet()){
                        var face=side.getValue().getAsJsonObject();var at=face.getAsJsonArray("uv");var dim=face.getAsJsonArray("uv_size");
                        if(at==null||dim==null)continue;
                        pane=window(id,local,index,side.getKey());
                        face(f,num(at,0),num(at,1),num(dim,0),num(dim,1),side.getKey());
                        pane=false;
                    }
                }else if(uv.isJsonArray()){
                    var at=uv.getAsJsonArray();var dim=c.getAsJsonArray("size");
                    double x=num(at,0),y=num(at,1),a=num(dim,0),b=num(dim,1),d=num(dim,2);
                    face(f,x,y+d,d,b,"west");face(f,x+d,y+d,a,b,"north");face(f,x+d+a,y+d,d,b,"east");
                    face(f,x+2*d+a,y+d,a,b,"south");face(f,x+d,y,a,d,"up");face(f,x+d+a,y,a,d,"down");
                }
            }
        }
    }
    // Only the transparent areas of identified glazing faces are holes in
    // the canopy. Wheel cutouts, intakes, decal planes and interior bulkheads
    // must remain open. Names/indices refer to the source model, not new parts.
    private static boolean window(String id,String bone,int cube,String face){
        boolean side=face.equals("east")||face.equals("west");
        return switch(id){
            case "j10c" -> (bone.equals("all9")||bone.equals("all10")||bone.equals("all11"))&&(side||face.equals("up"));
            case "ah64d" -> bone.equals("body")&&((cube==21||cube==22)&&side
                    ||(cube==100||cube==103||cube==106)&&face.equals("south"));
            case "rafale" -> bone.equals("cap")&&(cube==7||cube==9)&&face.equals("south");
            case "truck","dump_truck" -> bone.equals("window")||
                    ((bone.equals("door_left")||bone.equals("door_right"))&&cube==18&&side);
            case "hiace" -> bone.equals("window");
            default -> false;
        };
    }
    private Finish part(String id,String labels){
        String local=labels.substring(0,labels.indexOf(' '));
        switch(id){
            case "drone" -> {
                if(local.startsWith("wing"))return Finish.FIBRE;
                return local.equals("body")?Finish.ARMOR:Finish.STEEL;
            }
            case "vehicle_assembling_table" -> {return local.equals("bone3")?Finish.STEEL:Finish.ARMOR;}
            case "m1a2" -> {
                if(local.matches("bone[234678]")&&labels.contains("wheel"))return Finish.TRACK;
            }
            case "cssa5" -> {
                if(local.startsWith("seat"))return Finish.FIBRE;
                if(local.equals("ctrl"))return Finish.STEEL;
            }
            case "wheel_chair" -> {
                if(local.startsWith("w_")||local.startsWith("zuowailun")||local.startsWith("bashou"))return Finish.TREAD;
                if(local.contains("dianchizu"))return Finish.RECESS;
                if(local.contains("yishen")||local.contains("zuodian"))return Finish.FIBRE;
                if(local.contains("kuangjia"))return Finish.STRUT;
                return Finish.RIM;
            }
            case "air_sheep" -> {return labels.contains("sheep")?Finish.FIBRE:local.equals("bone2")?Finish.STEEL:Finish.RECESS;}
            case "mortar" -> {return local.equals("paotong")?Finish.STEEL:local.equals("move_monitor")?Finish.RECESS:skin;}
            case "assault_boat" -> {return local.equals("root4")?Finish.RIM:local.equals("root3")?Finish.STEEL:skin;}
            case "bgm_71_tow" -> {
                if(local.equals("aim"))return Finish.RECESS;
                if(local.matches("leg[0-9]+|stand|rotator"))return Finish.STEEL;
            }
            case "quadcopter" -> {
                if(local.startsWith("wing"))return Finish.RECESS;
                if(local.startsWith("battery"))return Finish.RIM;
                if(local.startsWith("rope"))return Finish.FIBRE;
            }
            case "z10" -> {
                if(local.startsWith("fatigue_")||local.startsWith("z10w_tail_"))return Finish.FIN;
                if(local.equals("z10w_canno")||local.equals("z10w_top"))return Finish.STEEL;
                if(local.equals("z10w_camera"))return Finish.RECESS;
            }
            case "j36" -> {
                if(local.contains("wheel"))return Finish.TREAD;
                if(local.contains("landing")&&!local.contains("cap"))return Finish.STRUT;
                if(local.equals("ctr_cockpit_cap"))return Finish.WINDOW;
                if(local.startsWith("ctr_tail"))return Finish.FIN;
            }
            case "a_10a" -> {
                if(local.startsWith("move_qianzhou"))return Finish.STEEL;
                if(local.startsWith("gear"))return Finish.STRUT;
                if(local.equals("zuoyi"))return skin; // left wing, not the homonymous seat
            }
            case "j10c" -> {
                if(local.equals("all8")||local.equals("bone29"))return Finish.HOT;
                if(local.matches("all(9|10|11|12)"))return Finish.WINDOW;
            }
        }
        if((id.equals("lav_25")||id.equals("lav_ad"))&&local.startsWith("guanchachuang"))return Finish.WINDOW;
        if(id.equals("t_90a")&&local.equals("chuang"))return Finish.WINDOW;
        if(id.equals("rafale")&&local.equals("group16"))return Finish.WINDOW;
        if(labels.matches(".*(lamp|headlight|taillight|lightbar|led_|deng|strobe|illum_).*"))return Finish.LAMP;
        if(labels.matches(".*(windshield|glass|window|canopy|mirror).*"))return Finish.WINDOW;
        if(labels.matches(".*(cockpit|hud|seat|zuoyi|sight|dashboard|inlet).*"))return Finish.RECESS;
        if(labels.matches(".*(hub|rim|spoke|wheelcap).*"))return Finish.RIM;
        if(local.startsWith("wheel_armor"))return skin;
        if(id.equals("j_16")&&(local.equals("group11")||local.equals("group12")))return Finish.STRUT;
        if(local.startsWith("trackrot")||local.startsWith("trackmov")||local.equals("trackl")||local.equals("trackr"))
            return Finish.TRACK;
        if(id.equals("j_16")&&labels.contains("wheel1")){
            return labels.matches(".*(qqlj|qljyyg).*")?Finish.STRUT:skin;
        }
        if(labels.matches(".*(axle|strut|shock|hydraulic|piston|qqlj|qljyyg|qlj ).*"))return Finish.STRUT;
        if(labels.matches(".*(tire|tyre|lun[tz]|wheel|luntai).*"))return Finish.TREAD;
        if(labels.matches(".*(exhaust|nozzle|afterburn|turbine|engine[lr]|enginge_|tailpipe|muffler|penkou).*"))return Finish.HOT;
        if(labels.matches(".*(engine|cannon|barrel|gun|paoguan|gear|chain|propeller|rotor|track|cylinder|trk ).*"))return Finish.STEEL;
        if(labels.matches(".*(vfl|fin_|rudder|weiyi|wingflap|airbrake).*"))return Finish.FIN;
        return skin;
    }
    // Bedrock poly_mesh uses bottom-origin V coordinates. Fill triangles in
    // texture space, including quads and repeated closing vertices. Bounding
    // rectangles would spill onto unrelated parts of J-36 and HTF5980.
    private void mesh(String id,String bone,Finish f,JsonObject mesh){
        var uv=mesh.getAsJsonArray("uvs");
        var polygons=mesh.get("polys");
        if(uv==null||polygons==null||!polygons.isJsonArray())return;
        boolean normalized=mesh.has("normalized_uvs")&&mesh.get("normalized_uvs").getAsBoolean();
        double[] u=new double[uv.size()],v=new double[uv.size()];
        for(int i=0;i<u.length;i++){
            var p=uv.get(i).getAsJsonArray();
            u[i]=num(p,0)*(normalized?w:sx);
            v[i]=h-num(p,1)*(normalized?h:sy);
        }
        faceNumber++;
        for(var polygon:polygons.getAsJsonArray()){
            var corners=polygon.getAsJsonArray();
            // The J-16 canopy is an independent, welded 28-vertex
            // region of the body mesh. Do not fill the open tub below it.
            pane=id.equals("j_16")&&bone.equals("body")&&mesh.getAsJsonArray("positions").size()==89;
            if(pane)for(var ref:corners)if(ref.getAsJsonArray().get(0).getAsInt()>=28){pane=false;break;}
            if(corners.size()<3)continue;
            int first=corners.get(0).getAsJsonArray().get(2).getAsInt();
            int prev=corners.get(1).getAsJsonArray().get(2).getAsInt();
            for(int j=2;j<corners.size();j++){
                int next=corners.get(j).getAsJsonArray().get(2).getAsInt();
                if(next!=first&&next!=prev)triangle(f,u[first],v[first],u[prev],v[prev],u[next],v[next]);
                prev=next;
            }
        }
        pane=false;
    }
    private void triangle(Finish f,double ax,double ay,double bx,double by,double cx,double cy){
        double area=(bx-ax)*(cy-ay)-(by-ay)*(cx-ax);
        if(Math.abs(area)<1e-7)return;
        // The GPU samples cells cut by a UV edge even when their centres are
        // outside this triangle. Include exactly those cells on panes only.
        double r=pane?.5/Math.abs(area):0;
        double du=(Math.abs(cx-ax)+Math.abs(cy-ay))*r;
        double dv=(Math.abs(bx-ax)+Math.abs(by-ay))*r;
        double dw=(Math.abs(cx-bx)+Math.abs(cy-by))*r;
        int x0=Math.max(0,(int)Math.floor(Math.min(ax,Math.min(bx,cx))));
        int x1=Math.min(w,(int)Math.ceil(Math.max(ax,Math.max(bx,cx))));
        int y0=Math.max(0,(int)Math.floor(Math.min(ay,Math.min(by,cy))));
        int y1=Math.min(h,(int)Math.ceil(Math.max(ay,Math.max(by,cy))));
        for(int y=y0;y<y1;y++)for(int x=x0;x<x1;x++){
            double dx=x+.5-ax,dy=y+.5-ay;
            double u=(dx*(cy-ay)-dy*(cx-ax))/area;
            double v=((bx-ax)*dy-(by-ay)*dx)/area;
            if(u>=-du&&v>=-dv&&u+v<=1+dw)assign(f,y*w+x);
        }
    }
    private void assign(Finish f,int i){
        if(pane)apertures.set(i);
        if(f==skin&&finish[i]!=skin.ordinal())return;
        finish[i]=(byte)f.ordinal();island[i]=faceNumber;
    }
    private int faceNumber;
    private static int light(int pixel){return ((pixel>>16&255)*3+(pixel>>8&255)*6+(pixel&255))/10;}
    private int slope(int[] pixels,int i,int neighbor){
        if(island[i]==0||island[i]!=island[neighbor]||(pixels[neighbor]>>>24)<215)return 0;
        int d=light(pixels[neighbor])-light(pixels[i]);
        // Keep lettering and insignia printed flat. Only relief already suggested
        // by the actual texture contributes, with no grain or random fasteners.
        return Math.abs(d)>78?0:d;
    }
    // On several models the windshield, periscopes or camera lenses are
    // painted straight onto the hull atlas, with no glass bone. These are
    // source palette entries verified against their actual UV faces. A
    // fleet-wide "anything blue is glass" test would include camouflage.
    private static boolean paintedOptics(String id,int rgb){
        return switch(id){
            case "ac_130h" -> rgb==0x2c4252||rgb==0x596e7e||rgb==0x253a49;
            case "z10" -> rgb==0x2d4e69||rgb==0x527f91||rgb==0x1b3244||rgb==0x203c53
                    ||rgb==0xb1abf5||rgb==0x5bbcf4;
            case "lav150","lav_150" -> rgb==0x98b8dc;
            case "bradley","m_1a_2" -> rgb==0x4a5577;
            case "t_90a" -> rgb==0x495d98||rgb==0x8ca5fe||rgb==0x556bb9||rgb==0x2b3b6f||rgb==0x1f2e62;
            case "a_10a" -> rgb==0xdcf7ff;
            default -> false;
        };
    }
    // Local height is inferred only on the UV island that owns a face. A
    // narrow line with matching neighbours on both sides is a seam or rib.
    // A lone colour step is most often camouflage or a decal.
    private static int ridge(int a,int b){
        return a*b<=0?0:Integer.signum(a)*Math.min(Math.abs(a),Math.abs(b));
    }
    private static int height(Finish f,int l,int r,int up,int down){
        int across=ridge(l,r),along=ridge(up,down);
        int line=Math.abs(across)>Math.abs(along)?across:along;
        int strength=switch(f){
            case TREAD,TRACK -> 58;
            case HOT,RECESS,STEEL -> 46;
            case ARMOR,MARINE -> 38;
            case FIBRE -> 17;
            default -> 30;
        };
        int depth=Math.min(strength,(Math.abs(line)*strength+12)/25);
        return -Integer.signum(line)*depth;
    }
    private int adjacent(int[] detail,int i,int b){
        return island[i]==island[b]&&finish[i]==finish[b]&&z[b]!=0?detail[b]:detail[i];
    }
    private void normals(int[] pixels,int[] detail){
        var palette=Finish.values();
        for(int y=1;y<h-1;y++)for(int x=1;x<w-1;x++){
            int i=y*w+x;
            if(z[i]==0||(pixels[i]>>>24)<215)continue;
            var f=palette[finish[i]];
            if(f==Finish.WINDOW||f==Finish.LAMP)continue;
            int l=adjacent(detail,i,i-1),r=adjacent(detail,i,i+1);
            int up=adjacent(detail,i,i-w),down=adjacent(detail,i,i+w);
            boolean mechanical=f==Finish.HOT||f==Finish.TREAD||f==Finish.TRACK||f==Finish.STEEL;
            // Centred differences sample the signed relief and a restrained
            // bevel from the artist's source shading. V points down in the PNG.
            double bevel=mechanical?.29:.14;
            double xSlope=(l-r)*.86+bevel*(slope(pixels,i,i-1)-slope(pixels,i,i+1));
            double ySlope=(down-up)*.86+bevel*(slope(pixels,i,i+w)-slope(pixels,i,i-w));
            double scale=127/Math.sqrt(112*112+xSlope*xSlope+ySlope*ySlope);
            int dx=(int)Math.round(xSlope*scale),dy=(int)Math.round(ySlope*scale);
            int recess=Math.max(0,-detail[i]);
            int ao=255-Math.min(62,recess+Math.max(0,(l+r+up+down-4*detail[i])/7));
            int height=clamp(255-2*recess);
            n[i]=height<<24|(128+dx)<<16|(128+dy)<<8|ao;
            int gloss=(s[i]>>>16)&255;
            int lip=Math.min(14,(Math.abs(dx)+Math.abs(dy))/4);
            // Polished metal edges catch light. Rubber and fabric stay rough.
            if(f==Finish.TREAD||f==Finish.FIBRE)lip=0;
            gloss=clamp(gloss+lip+Math.max(0,detail[i])/3-recess);
            s[i]=(s[i]&0xff00ffff)|gloss<<16;
            z[i]=(f.zone&0xffffff00)|clamp((f.zone&255)+recess);
        }
    }
    private void relief(String id,int[] pixels){
        int[] detail=new int[w*h];
        boolean flanker=id.equals("j_16"),vigorous=id.equals("j10c");
        var palette=Finish.values();
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){
            int i=y*w+x,alpha=pixels[i]>>>24;
            n[i]=0xff8080ff;
            boolean fill=alpha==0&&apertures.get(i);
            if((alpha==0&&!fill)||island[i]==0){s[i]=0xff000000;continue;}
            var f=palette[finish[i]];
            int value=light(pixels[i]);
            if(f==Finish.TREAD&&value>=108)f=Finish.RIM;
            if(f==Finish.TRACK&&value<39)f=Finish.TREAD;
            if(f==Finish.STRUT&&value<52)f=Finish.TREAD;
            if(f==Finish.HOT&&value>155)f=Finish.STEEL;
            int rgb=pixels[i]&0xffffff;
            if((flanker||vigorous)&&f==Finish.RECESS&&(rgb==0xaad6e4||rgb==0xb4d4e1||rgb==0x6a8495))
                f=Finish.WINDOW;
            if(vigorous&&f==Finish.WINDOW&&rgb!=0xffffff&&rgb!=0xaad6e4&&rgb!=0xb4d4e1&&rgb!=0x6a8495)
                f=value<80?Finish.RECESS:skin;
            if(f==Finish.RECESS&&alpha>=64&&alpha<210)f=Finish.WINDOW;
            if(f==Finish.WINDOW){
                // Painted bezels, gaskets and doors share a hierarchy with
                // lenses. Do not give the whole structural bone a mirror coat.
                if((id.equals("j36")||id.equals("rafale"))&&alpha>=240)f=skin;
                if(id.equals("t_90a")&&(rgb&255)<(rgb>>8&255)+15)f=skin;
                if((id.equals("lav_ad")||id.equals("lav_25"))&&rgb!=0x434755)f=skin;
                if(id.equals("hiace")||id.equals("ah64d")||id.equals("yx_100")||id.equals("htf5980"))
                    f=value<75?Finish.RECESS:skin;
            }
            if(id.equals("j_16")&&apertures.get(i)&&alpha>0&&rgb==0xffffff)f=Finish.WINDOW;
            if(alpha!=0&&paintedOptics(id,rgb))f=Finish.WINDOW;
            if(fill){
                f=Finish.WINDOW;
                // A neutral, lightly smoked base. The live specular term is
                // supplied by the surface renderer, never baked into albedo.
                glazing.setRGB(x,y,flanker||vigorous?0xb733495a:0x83405c6c);
            }
            boolean smooth=f==Finish.WINDOW||f==Finish.LAMP;
            finish[i]=(byte)f.ordinal();
            if(!smooth&&alpha>=215&&x>0&&y>0&&x+1<w&&y+1<h){
                detail[i]=height(f,slope(pixels,i,i-1),slope(pixels,i,i+1),
                        slope(pixels,i,i-w),slope(pixels,i,i+w));
            }
            int gloss=smooth?f.gloss:clamp(f.gloss+(value-120)/8);
            s[i]=0xff000000|gloss<<16|f.metal<<8|f.pores;
            z[i]=f.zone;
        }
        normals(pixels,detail);
    }
    private void face(Finish f,double u,double v,double a,double b,String side){
        int x0=Math.max(0,(int)Math.round(Math.min(u,u+a)*sx)),y0=Math.max(0,(int)Math.round(Math.min(v,v+b)*sy));
        int x1=Math.min(w,(int)Math.round(Math.max(u,u+a)*sx)),y1=Math.min(h,(int)Math.round(Math.max(v,v+b)*sy));
        faceNumber++;
        for(int y=y0;y<y1;y++)for(int x=x0;x<x1;x++){
            assign(f,y*w+x);
        }
    }
    private record Coating(double coat,double coatRoughness,double anisotropy){}
    private void verify(String key){
        int first=-1;
        boolean distinct=false,relief=false;
        for(int i=0;i<s.length;i++){
            if((s[i]>>>24)!=255)throw new IllegalStateException("Unexpected emissive mask in "+key);
            if((z[i]>>>24)==0){
                if(s[i]!=0xff000000||n[i]!=0xff8080ff)
                    throw new IllegalStateException("Material outside the original surface in "+key);
                continue;
            }
            int metal=(s[i]>>>8)&255;
            if(first<0)first=metal;
            distinct|=metal!=first;
            relief|=(n[i]&0xffff00)!=0x808000;
        }
        if(!distinct||!relief)throw new IllegalStateException("Missing surface variation in "+key);
    }
    private static void write(BufferedImage image,Path path)throws IOException{
        Files.createDirectories(path.getParent());
        if(!ImageIO.write(image,"png",path.toFile()))throw new IOException("No PNG writer");
    }
    public static void main(String[] args)throws Exception{
        ImageIO.setUseCache(false);
        var root=Path.of(args[1]);
        var canopy=Files.createDirectories(root.resolve("resourcepacks/sortie_canopy"));
        Files.writeString(canopy.resolve("pack.mcmeta"),"{\"pack\":{\"description\":{\"translate\":\"sortie.pack.canopy.desc\"},\"pack_format\":"+args[2]+"}}");
        var pack=root.resolve("resourcepacks/sortie_pbr");Files.createDirectories(pack);
        Files.writeString(pack.resolve("pack.mcmeta"),"{\"pack\":{\"description\":\"Sortie | Original skins · LabPBR\",\"pack_format\":"+args[2]+"}}");
        bake(pack, args[0], false);
        bake(pack, args[3], true);
    }
    // Read the actual renderer manifests, including alternate skins and shared
    // LOD atlases. Each texture has just one LumenFX binding, even on two models.
    private record Atlas(String id,String key,String source,String texture,List<String> models){}
    private static String path(String loc){return "assets/"+loc.replace(':','/');}
    private static JsonObject json(ZipFile zip,String path)throws IOException{
        var entry=zip.getEntry(path);
        if(entry==null)throw new FileNotFoundException(path);
        try(var in=new InputStreamReader(zip.getInputStream(entry),java.nio.charset.StandardCharsets.UTF_8)){
            return JsonParser.parseReader(in).getAsJsonObject();
        }
    }
    private static void bind(Map<String,Atlas> table,String id,String key,String texture,String geometry){
        String source=texture.equals("superbwarfare:textures/bedrock/vehicle/plz_05.lod.png")
                ?texture.replace("/vehicle/","/vehicle_lod/"):texture;
        var atlas=table.computeIfAbsent(source,k->new Atlas(id,key,k,texture,new ArrayList<>()));
        if(!atlas.models.contains(geometry))atlas.models.add(geometry);
    }
    private static void bake(Path pack,String file,boolean extra)throws IOException{
        String prefix=extra?"default_vehicle/":"";
        String defs=extra?prefix+"assets/ywzj_vehicle/display/vehicle/":"data/superbwarfare/sbw/vehicles/";
        var table=new TreeMap<String,Atlas>();
        int vehicles=0;
        try(var zip=new ZipFile(file)){
            for(var entry:Collections.list(zip.entries())){
                String resource=entry.getName();
                if(!resource.startsWith(defs)||!resource.endsWith(".json"))continue;
                String id=resource.substring(defs.length(),resource.length()-5);
                if(!id.matches("[a-z0-9_]+"))throw new IOException(resource);
                vehicles++;
                if(extra){
                    var display=json(zip,resource);
                    for(String slot:List.of("","cabin_")){
                        if(!slot.isEmpty()&&!display.has("cabin_model"))continue;
                        String model=name(display,slot+"model").replace(":",
                                ":models/bedrock/")+".json";
                        bind(table,id,"ywzj_"+slot+id,name(display,slot+"texture"),model);
                    }
                }else{
                    var display=json(zip,ROOT+"sbw/vehicles/"+id+".json");
                    JsonArray variants=display.getAsJsonArray("Models");
                    if(variants==null){variants=new JsonArray();variants.add(display.get("Model"));}
                    if(variants.size()==0)throw new IOException("No vehicle renderer for "+id);
                    for(int i=0;i<variants.size();i++){
                        var part=variants.get(i).getAsJsonObject();
                        bind(table,id,i==0?id:id+"_lod"+i,name(part,"Texture"),name(part,"Model"));
                    }
                    String colors="data/superbwarfare/sbw/vehicle_skins/"+id+".json";
                    if(zip.getEntry(colors)!=null)for(var skin:json(zip,colors).getAsJsonArray("Skins")){
                        var variant=skin.getAsJsonObject();
                        bind(table,id,id+"_"+name(variant,"Id"),name(variant,"Texture"),
                                name(variants.get(0).getAsJsonObject(),"Model"));
                    }
                }
            }
            if(vehicles<(extra?21:43))throw new IOException("Missing vehicle definitions: "+vehicles);
            var keys=new HashSet<String>();
            for(Atlas atlas:table.values()){
                if(!keys.add(atlas.key))throw new IOException("Duplicate profile "+atlas.key);
                emit(pack,zip,prefix,atlas);
            }
            System.out.println("Sortie "+(extra?"LV":"SBW")+" profiles: "+vehicles+" definitions, "+table.size()+" distinct atlases");
        }
    }
    private static void emit(Path pack,ZipFile zip,String root,Atlas job)throws IOException{
        String key=job.key;
        var entry=zip.getEntry(root+path(job.source));
        if(entry==null)throw new FileNotFoundException(job.id+" texture "+job.source);
        BufferedImage base;
        try(var stream=zip.getInputStream(entry)){base=ImageIO.read(stream);}
        List<JsonObject> geometry=new ArrayList<>();
        for(String model:job.models){
            for(var shape:json(zip,root+path(model)).getAsJsonArray("minecraft:geometry"))
                geometry.add(shape.getAsJsonObject());
        }
        var atlas=new FleetPaint(job.id,geometry,base);
        atlas.verify(key);
        String loc=job.source.substring(0,job.source.length()-4);
        String targets=job.source.equals(job.texture)?"\""+job.source+"\"":
                "\""+job.source+"\",\""+job.texture+"\"";
        for(String binding:new LinkedHashSet<>(List.of(job.texture,job.source))){
            String stem=path(binding.substring(0,binding.length()-4));
            write(atlas.normal,pack.resolve(stem+"_n.png"));
            write(atlas.specular,pack.resolve(stem+"_s.png"));
        }
        write(atlas.zone,pack.resolve("assets/sortie/textures/zones/"+key+".png"));
        if(!atlas.apertures.isEmpty()){
            long patched=Arrays.stream(data(atlas.glazing)).filter(c->c!=0).count();
            if(patched==0)throw new IllegalStateException("Lost canopy alpha mask for "+key);
            String mask=(key.startsWith("ywzj_")?"ywzj_":"")+loc.substring(loc.lastIndexOf('/')+1);
            write(atlas.glazing,pack.resolve("assets/sortie/glazing/"+mask+".png"));
            System.out.println("Glass aperture "+key+" "+patched+" texels");
        }
        var profile=pack.resolve("assets/sortie/lumenfx/entity_surfaces/"+key+".json");
        Files.createDirectories(profile.getParent());
        var coating=switch(atlas.skin){
            case MARINE -> new Coating(.60,.14,.08);
            case PAINT -> new Coating(.31,.22,.09);
            default -> new Coating(.11,.37,.05);
        };
        Files.writeString(profile,String.format(Locale.ROOT,"""
            {"priority":15,"targets":{"textures":[%7$s]},"crisp_pixel_albedo":true,
             "material":{"preset":"painted_metal","native_labpbr":false,"normal_filter":"linear",
                "shape_normal_lighting":true,"height_scale":0.26,"static_sheen_scale":1.00},
             "ue5_material":{"shading_model":"SubstrateSlab",
                "clear_coat":%4$.2f,"clear_coat_roughness":%5$.2f,"anisotropy":%6$.2f},
             "wetness":{"enabled":true,"max_darkening":0.14,"wet_smoothness_target":0.91,
                "entity_space_pattern":true,"droplet_strength":0.96,"droplet_scale":1.15,
                "micro_droplet_scale":1.3,"droplet_speed":0.83,"streak_strength":0.94,
                "droplet_refraction_darken":0.19,"stain_contrast":0.62},
             "textures":{"normal":"%1$s_n.png","specular":"%1$s_s.png",
             "surface_zones":"sortie:textures/zones/%2$s.png","bedrock_geo":"%3$s"}}
            """,loc,key,job.models.get(0),coating.coat,coating.coatRoughness,coating.anisotropy,targets));
        System.out.println("Fleet PBR "+key+" "+atlas.w+"x"+atlas.h+" "+targets);
    }
}

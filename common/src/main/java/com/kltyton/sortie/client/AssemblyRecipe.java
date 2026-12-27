package com.kltyton.sortie.client;

import java.util.Locale;
import java.util.Map;

/** A number identifies a delivery lane, not a timestamp. Negative values are
 * resolved in the posed vehicle's axes (several exporters mirror their bones). */
final class AssemblyRecipe {
    enum Line { ROAD, TRACK, BOAT, FIXED, ROTOR, AIRSHIP }
    static final int WHEEL=-2, SIDE=-3, BODY=-4, GEAR=-5;
    private final String id;
    final Line line;

    AssemblyRecipe(String key,String kind){
        id=key.substring(key.lastIndexOf(':')+1).toLowerCase(Locale.ROOT);
        line=switch(id){
            case "kirov","air_sheep","happiest_ghast" -> Line.AIRSHIP;
            case "quadcopter" -> Line.ROTOR;
            case "kv_16" -> Line.FIXED;
            case "assault_boat","tiny_speedboat","speedboat" -> Line.BOAT;
            case "m_1a_2","m1a2","ztz99a","ztz_99a","t_90a","bmp_2","bradley","plz_05","prism_tank","yx_100" -> Line.TRACK;
            default -> switch(kind){
                case "AIRPLANE" -> Line.FIXED;
                case "HELICOPTER" -> Line.ROTOR;
                case "BOAT","SHIP" -> Line.BOAT;
                case "TANK","TRACKED" -> Line.TRACK;
                default -> Line.ROAD;
            };
        };
    }

    boolean runningGear(){return line==Line.ROAD||line==Line.TRACK;}
    boolean rack(int lane){return id.equals("hiace")&&lane!=3&&lane!=4;}
    int[] order(){
        return switch(line){
            case ROAD -> new int[]{0,1,2,5,6,3,4,7};
            case TRACK -> new int[]{0,1,2,3,4,5,6,7};
            case BOAT -> new int[]{0,5,6,1,2,3,4,7};
            case FIXED -> new int[]{0,1,2,5,6,3,4,7};
            case ROTOR -> new int[]{0,1,2,3,4,5,6,7};
            case AIRSHIP -> new int[]{0,1,2,5,6,3,4,7};
        };
    }

    // Work out the nearest named subassembly before partitioning anonymous mesh.
    // A turret, propeller, cabin door or suspension upright stays rigid even
    // when it contains several generations of unnamed children.
    int module(String bone,Map<String,String> parents){
        int part=BODY;
        for(int i=0;bone!=null&&i<=parents.size();i++,bone=parents.get(bone)){
            String n=bone.toLowerCase(Locale.ROOT);
            if(line==Line.ROTOR&&(n.contains("propeller")||n.contains("rotor")||n.contains("xuan"))){
                if(n.contains("tail")||n.contains("wei"))return 2;
                return 7;
            }
            if(line==Line.BOAT){
                if(n.contains("propeller")||n.contains("rudder")||n.contains("outboard")||n.equals("root3"))return 2;
                if(n.equals("di")||n.equals("watermask"))return 0;
                if(n.equals("ding")||n.equals("fxp")||n.contains("control"))return 1;
                if(n.contains("turret")||n.contains("weapon")||n.contains("deng"))return 7;
                continue;
            }
            if(n.equals("turret")||n.startsWith("turret_")||n.startsWith("paota")||n.equals("senpai"))return 7;
            if(n.startsWith("wheel_armor")||n.startsWith("sidearmor"))return SIDE;
            if(n.equals("wheels")||n.equals("wheel")||n.equals("track")){
                if(part==BODY)part=0; // shared axle, never a tyre
                continue;
            }
            if(n.contains("wheel")||n.contains("tyre")||n.startsWith("tire")||n.startsWith("track")
                    ||n.startsWith("hull_big")||n.startsWith("w_")||n.contains("lvdai")||n.contains("qqlj")
                    ||n.contains("landing")||n.contains("gear")||n.startsWith("boarding_")||n.endsWith("lun")){
                if(part==BODY||part==0)part=runningGear()?WHEEL:GEAR;
                continue;
            }
            if(part!=BODY)continue;
            if(id.equals("hiace")){
                if(n.equals("group")||n.equals("group4")||n.contains("door"))part=SIDE;
                else if(n.equals("control"))part=1;
            }else if(id.startsWith("sodayo_pick_up")){
                if(n.contains("door"))part=SIDE;
                else if(n.equals("top")||n.endsWith("chuang")||n.equals("icon"))part=7;
                else if(n.equals("dipan")||n.endsWith("lunzu")||n.equals("bottom"))part=0;
                else if(n.equals("chetou"))part=1;
                else if(n.equals("dou"))part=2;
            }else if(id.equals("truck")||id.equals("dump_truck")){
                if(n.equals("back_door"))part=2;
                else if(n.startsWith("door"))part=SIDE;
                else if(n.equals("base")||n.startsWith("lift"))part=0;
                else if(n.equals("back"))part=2;
                else if(n.equals("head"))part=1;
            }else if(id.equals("j_16")&&n.equals("group"))part=GEAR;
            if(part!=BODY)continue;
            if(n.contains("glass")||n.contains("window")||n.contains("canopy")||n.contains("hood")
                    ||n.contains("cockpit")||n.contains("hud")||n.equals("cap")||n.equals("tail4")
                    ||n.equals("body2")&&id.equals("ah64d"))part=7;
            else if(n.contains("tail")||n.contains("rudder")||n.startsWith("vf")||n.contains("weiyi"))part=2;
            else if(n.contains("wing")||n.contains("flap")||n.contains("hanger")||n.contains("guajia")
                    ||n.contains("missile")||n.contains("huojiandan"))part=SIDE;
            else if(n.contains("door")||n.contains("mirror"))part=runningGear()?SIDE:7;
            else if(n.contains("engine")||n.contains("inlet")||n.equals("motor"))part=2;
            else if(n.startsWith("seat")||n.equals("zuowei")||n.contains("control"))part=1;
            else if(n.contains("barrel")||n.contains("radar")||n.contains("weapon")||n.startsWith("mg")
                    ||n.contains("gun")||n.contains("rocket"))part=7;
        }
        return part;
    }

    // Individual passenger rows have their own lifting points on the same beam.
    // Keep the long, rotated drive shaft with the floor rather than assigning it
    // by its unrotated export bounding box. A replacement mesh uses the general cuts.
    int cut(String bone,int index,int count,int module,float x,float y,float z){
        // Four fixed panes share one transparent bone. Keep them with their
        // own seals, using separate bins even for the two opposing sides.
        if(id.equals("hiace")&&bone.equals("window")&&count==4&&index>=0)
            return switch(index){case 0 -> 13; case 2 -> 21; case 1 -> 9; default -> 1;};
        if(module!=BODY)return module;
        if(id.equals("hiace")&&bone.equals("main")&&count==134&&index>=0){
            if(index<=19||index>=49&&index<=61||index==66||index>=86&&index<=90||index>=117&&index<=131)return 1;
            if(index>=91&&index<=108)return 2+8*(1+(index-91)/3);
            if(index==62||index==63||index>=67&&index<=74||index>=78&&index<=80)return 9;
            if(index==64||index==75||index==77)return 13;
            if(index==65||index==76)return 21;
            if(index>=132)return 7;
            // Floor over both axles, prop shaft and bench rails travel on the
            // sill jig. Their rotated export centres are outside their bounds.
            if(index<=29||index==45||index>=81&&index<=85)return 8;
            if(index>=36&&index<=44||index==48||index>=112)return 16;
            return 0;
        }
        if(id.equals("assault_boat")){
            if(bone.equals("root2")&&index>=0)return index==0?1:0;
            if(bone.equals("root"))return 2;
            if(bone.equals("cylinder_selection"))return x<0?5:6;
        }
        // Both 99A exports have a single lower tub. Their distant rotated
        // attachments distort the whole-model bounds, so use the hull pieces.
        if((id.equals("ztz99a")||id.equals("ztz_99a"))&&bone.equals("main")&&count==125
                &&index>=0&&(index<=1||index==117))return 0;
        if(id.equals("motorcycle"))return bone.equals("body")&&y<.24?0:bone.equals("front")?1:7;
        return switch(line){
            case BOAT -> y<-.18?0:Math.abs(x)>.53&&y<.4?SIDE:y>.49?7:1;
            case TRACK -> y<-.08?0:y>.57?7:Math.abs(x)>.62?SIDE:z>.24?2:1;
            case ROAD -> y<-.27?0:y>.62?7:Math.abs(x)>.66?SIDE:z>.18?2:1;
            case FIXED,ROTOR,AIRSHIP -> Math.abs(x)>.31?SIDE:z>.42?2:z<-.42?1:0;
        };
    }

    int lane(int module,double x,double y,double z){
        if(module==WHEEL)return (id.equals("motorcycle")?z:x)<0?3:4;
        if(module==GEAR)return x<0?3:4;
        if(module==SIDE||module==5||module==6||id.equals("hiace")&&(module==13||module==21))return x<0?5:6;
        if(line==Line.FIXED||line==Line.ROTOR||line==Line.AIRSHIP){
            if(module==7||module==2&&z<-.18)return module;
            if(z<-.61)return 2;
            if(Math.abs(x)>.32)return x<0?5:6;
            if(z>.44)return 1;
            if(z<-.32)return 2;
            return 0;
        }
        return module&7;
    }
}

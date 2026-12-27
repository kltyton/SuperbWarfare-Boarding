package com.kltyton.sortie.client;

import com.kltyton.sortie.hangar.Workshop;
import java.util.List;
import java.util.Locale;

/** Index recipe IDs once. Browsing a category never spawns its entire fleet. */
final class WorkshopCatalog {
    enum Type { ALL,ROAD,ARMOR,FIXED,ROTOR,AIRSHIP,BOAT,DEFENSE }
    private enum Source { ALL, SUPERB, LIMITLESS }
    private record Entry(Workshop.Order order,Type type,Source source){}
    private final List<Entry> entries;
    private Type type=Type.ALL;
    private Source source=Source.ALL;

    WorkshopCatalog(List<Workshop.Order> orders){
        entries=orders.stream().map(o->new Entry(o,category(o.vehicle()),
                o.printing()?Source.LIMITLESS:Source.SUPERB)).toList();
    }
    static Type category(String key){
        return switch(key.substring(key.lastIndexOf(':')+1)){
            case "kirov","air_sheep","happiest_ghast" -> Type.AIRSHIP;
            case "ah_6","mi_28","z10","ah64d","quadcopter","drone" -> Type.ROTOR;
            case "j10c","j36","rafale","a_10a","j_16","ac_130h","kv_16","tom_6","ju_87" -> Type.FIXED;
            case "m_1a_2","m1a2","ztz99a","ztz_99a","t_90a","bmp_2","bradley","plz_05","prism_tank",
                    "lav150","lav_150","lav_ad","lav_25","ztl11","yx_100","fh_77bw","cssa5" -> Type.ARMOR;
            case "annihilator","bl_132","hpj_11","laser_tower","mk_42","mle_1934","mortar","tow","type_63",
                    "waveforce_tower","bgm_71_tow" -> Type.DEFENSE;
            case "speedboat","tiny_speedboat","assault_boat" -> Type.BOAT;
            default -> Type.ROAD;
        };
    }
    private boolean matches(Entry entry){
        return (type==Type.ALL||type==entry.type)&&(source==Source.ALL||source==entry.source);
    }
    List<Workshop.Order> orders(){return entries.stream().filter(this::matches).map(Entry::order).toList();}
    void cycle(boolean mod,int step){
        if(entries.isEmpty())return;
        do{
            if(mod)source=Source.values()[Math.floorMod(source.ordinal()+step,Source.values().length)];
            else type=Type.values()[Math.floorMod(type.ordinal()+step,Type.values().length)];
        }while(entries.stream().noneMatch(this::matches));
    }
    String source(){return source==Source.ALL?"filter.sources":source.name().toLowerCase(Locale.ROOT);}
    String type(){return type.name().toLowerCase(Locale.ROOT);}
}

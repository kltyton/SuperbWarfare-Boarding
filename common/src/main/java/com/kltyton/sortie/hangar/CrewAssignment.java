package com.kltyton.sortie.hangar;

import net.minecraft.nbt.CompoundTag;

/** Scoped to the selected vehicle. An absent order always leaves the seat free. */
public record CrewAssignment(boolean enabled,boolean slim,int skin,String name,String helmet) {
    public static final CrewAssignment NONE=new CrewAssignment(false,false,0,"","");
    public static final int SKINS=4;
    public static final int CUSTOM=1<<29;
    public static boolean validSkin(int skin){
        return skin>=0&&(skin<SKINS||skin>=CUSTOM&&skin<2*CUSTOM);
    }
    public CrewAssignment {
        if(!validSkin(skin))skin=0;
        if(!helmet.isEmpty()&&!PilotHelmets.allowed(helmet))helmet="";
        name=name.replaceAll("[\\p{C}§]","").strip();
        if(name.codePointCount(0,name.length())>16)name=name.substring(0,name.offsetByCodePoints(0,16));
    }
    public String call(int bay){return name.isBlank()?"Echo 0"+(bay+1):name;}
    public int bits(){return (enabled?1:0)|(slim?2:0);}
    public static CrewAssignment from(int flags,int skin,String name,String helmet){
        return new CrewAssignment((flags&1)!=0,(flags&2)!=0,skin,name,helmet);
    }
    public CompoundTag write(){
        var n=new CompoundTag();
        n.putInt("flags",bits());n.putInt("skin",skin);n.putString("call",name);n.putString("helmet",helmet);
        return n;
    }
    public static CrewAssignment read(CompoundTag n){
        return from(n.getInt("flags"),n.getInt("skin"),n.getString("call"),n.getString("helmet"));
    }
}

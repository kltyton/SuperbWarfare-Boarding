package com.kltyton.sortie.hangar;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;

public record Action(BlockPos center, long version, int op, int a, int b, int c, DispatchPlan plan, String key) {
    public static final int SAVE=0, LAUNCH=1, MARK=3, ROUTE=4, ACCESS=5,
            DISC=6, BOARD=7, SKIP=11, CLEAR=12, REPAIR=13, OUTLINE=14,
            AREA=16, PICK=17, CAPTURE=18, INTAKE=19, RESET_AREA=20, ORDER=22, ROSTER=23, ASSEMBLE=24, TRACK=25, REFRESH=26, LAYOUT=27, ENTRY=28;
    public static final int ENTRY_TICKS=207, ENTRY_PULSE=5;
    public static Action entry(int ride,long take,int phase){
        return new Action(BlockPos.ZERO,take,ENTRY,ride,phase,0);
    }
    public Action(BlockPos center,long version,int op,int a,int b,int c,DispatchPlan plan){
        this(center,version,op,a,b,c,plan,"");
    }
    public static Action request(BlockPos center,long version,int op,String key){
        return new Action(center,version,op,0,0,0,null,key);
    }
    public Action(BlockPos center,long version,int op,int a,int b,int c){this(center,version,op,a,b,c,null);}
    public Action {
        if((op==SAVE||op==LAUNCH)!=(plan!=null))throw new IllegalArgumentException("Missing or unexpected dispatch plan");
    }
    public void encode(FriendlyByteBuf buf){
        buf.writeBlockPos(center);buf.writeLong(version);buf.writeInt(op);
        buf.writeInt(a);buf.writeInt(b);buf.writeInt(c);
        if(plan!=null)plan.encode(buf);
        if(op==ASSEMBLE||op==TRACK)buf.writeUtf(key,256);
    }
    public static Action decode(FriendlyByteBuf buf){
        var block=buf.readBlockPos();
        long rev=buf.readLong();
        int kind=buf.readInt();
        return new Action(block,rev,kind,buf.readInt(),buf.readInt(),buf.readInt(),
                kind==SAVE||kind==LAUNCH?DispatchPlan.decode(buf):null,kind==ASSEMBLE||kind==TRACK?buf.readUtf(256):"");
    }
}

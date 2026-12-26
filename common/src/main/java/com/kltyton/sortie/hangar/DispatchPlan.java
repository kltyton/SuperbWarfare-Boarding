package com.kltyton.sortie.hangar;

import java.util.List;
import net.minecraft.network.FriendlyByteBuf;

/** A single revision-checked transaction. The server never receives a partially edited roster. */
public record DispatchPlan(List<Position> positions) {
    public record Position(int slot, CrewAssignment pilot) {}
    public DispatchPlan {
        positions=List.copyOf(positions);
        if(positions.size()!=4)throw new IllegalArgumentException("Expected four positions");
    }
    public static DispatchPlan of(int[] slots,CrewAssignment[] pilots,boolean formation){
        var rows=new java.util.ArrayList<Position>(4);
        for(int i=0;i<4;i++){
            var pilot=formation&&i>0&&slots[i]>=0&&pilots[i].enabled()?pilots[i]:CrewAssignment.NONE;
            rows.add(new Position(slots[i],pilot));
        }
        return new DispatchPlan(rows);
    }
    public Position get(int i){return positions.get(i);}
    void encode(FriendlyByteBuf buf){
        for(var row:positions){
            buf.writeByte(row.slot);
            if(row.pilot.enabled()){
                buf.writeByte(row.pilot.bits());
                buf.writeInt(row.pilot.skin());
                buf.writeUtf(row.pilot.name(),32);
                buf.writeUtf(row.pilot.helmet(),160);
            }else buf.writeByte(0);
        }
    }
    static DispatchPlan decode(FriendlyByteBuf buf){
        var rows=new java.util.ArrayList<Position>(4);
        for(int i=0;i<4;i++){
            int slot=buf.readByte(),flags=buf.readUnsignedByte();
            var crew=flags==0?CrewAssignment.NONE:CrewAssignment.from(flags,buf.readInt(),buf.readUtf(32),buf.readUtf(160));
            rows.add(new Position(slot,crew));
        }
        return new DispatchPlan(rows);
    }
}

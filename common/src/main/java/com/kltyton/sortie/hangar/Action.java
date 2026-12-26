package com.kltyton.sortie.hangar;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

public record Action(BlockPos center, long version, int op, int a, int b, int c) {
    // Retired opcodes 2, 9 and 10 must stay unused for older clients.
    public static final int SELECT=0, LAUNCH=1, MARK=3, ROUTE=4, ACCESS=5,
            DISC=6, BOARD=7, SKIP=11, CLEAR=12, REPAIR=13, OUTLINE=14, SOLO=15,
            AREA=16, PICK=17, CAPTURE=18, INTAKE=19, RESET_AREA=20;
    public CompoundTag write() {
        var n = new CompoundTag();
        n.putLong("pos",center.asLong()); n.putLong("rev",version); n.putInt("op",op);
        n.putInt("a",a); n.putInt("b",b); n.putInt("c",c);
        return n;
    }
    public static Action read(CompoundTag n) {
        return new Action(BlockPos.of(n.getLong("pos")),n.getLong("rev"),n.getInt("op"),n.getInt("a"),n.getInt("b"),n.getInt("c"));
    }
}

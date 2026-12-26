package com.kltyton.sortie.hangar;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;

public final class Berth {
    public BlockPos offset;
    public Direction facing;
    public final List<BlockPos> route = new ArrayList<>();
    public Berth(BlockPos offset, Direction facing) {
        this.offset = offset;
        this.facing = facing;
    }
    public Vec3 at(BlockPos center) { return Vec3.atBottomCenterOf(center.offset(offset)); }
    public Vec3 local(BlockPos center, double x, double y, double z) {
        return at(center).add(new Vec3(x, y, z).yRot((float) Math.toRadians(-facing.toYRot())));
    }
    public CompoundTag write() {
        var n = new CompoundTag();
        n.putLong("offset", offset.asLong());
        n.putInt("facing", facing.get2DDataValue());
        n.putLongArray("route", route.stream().mapToLong(BlockPos::asLong).toArray());
        return n;
    }
    public static Berth read(CompoundTag n) {
        var b = new Berth(BlockPos.of(n.getLong("offset")), Direction.from2DDataValue(n.getInt("facing")));
        for (long p : n.getLongArray("route")) b.route.add(BlockPos.of(p));
        return b;
    }
}

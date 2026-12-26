package com.kltyton.sortie;

import com.kltyton.sortie.hangar.Hangar;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;

public final class Terminal extends Hangar {
    public Terminal(BlockPos pos, BlockState state) { super(pos,state); }
    @Override protected void saveAdditional(CompoundTag data) {
        super.saveAdditional(data);
        write(data);
    }
    @Override public void load(CompoundTag data) {
        super.load(data);
        read(data);
    }
    @Override public CompoundTag getUpdateTag() {
        return snapshot(false);
    }
}

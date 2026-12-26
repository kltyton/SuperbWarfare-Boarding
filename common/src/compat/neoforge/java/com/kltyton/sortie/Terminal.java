package com.kltyton.sortie;

import com.kltyton.sortie.hangar.Hangar;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;

public final class Terminal extends Hangar {
    public Terminal(BlockPos pos, BlockState state) { super(pos,state); }
    @Override protected void saveAdditional(CompoundTag data, HolderLookup.Provider registry) {
        super.saveAdditional(data,registry);
        write(data);
    }
    @Override public void loadAdditional(CompoundTag data, HolderLookup.Provider registry) {
        super.loadAdditional(data,registry);
        read(data);
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registry) {
        return snapshot(false);
    }
}

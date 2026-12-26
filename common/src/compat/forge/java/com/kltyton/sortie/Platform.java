package com.kltyton.sortie;

import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.ModList;

public final class Platform {
    public static ResourceLocation id(String ns,String path) { return new ResourceLocation(ns,path); }
    public static boolean present(String id) { return ModList.get().isLoaded(id); }
    public static CompoundTag payload(ItemStack stack) {
        return stack.hasTag() ? stack.getTag().copy() : new CompoundTag();
    }
    public static void writePayload(ItemStack stack,CompoundTag tag) {
        stack.setTag(tag);
    }
    public static CompoundTag data(ItemStack stack) {
        var n = BlockItem.getBlockEntityData(stack);
        return n == null ? new CompoundTag() : n.copy();
    }
    public static void save(CompoundTag n, NonNullList<ItemStack> items, Level level) {
        ContainerHelper.saveAllItems(n,items);
    }
    public static void load(CompoundTag n, NonNullList<ItemStack> items, Level level) {
        ContainerHelper.loadAllItems(n,items);
    }
    public static boolean disc(ItemStack s) { return s.getItem() instanceof RecordItem; }
    public static boolean same(ItemStack a, ItemStack b) { return ItemStack.isSameItemSameTags(a,b); }
}

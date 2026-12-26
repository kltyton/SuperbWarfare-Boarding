package com.kltyton.sortie;

import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;
public final class Platform {
    public static ResourceLocation id(String ns,String path) { return ResourceLocation.fromNamespaceAndPath(ns,path); }
    public static boolean present(String id) { return ModList.get().isLoaded(id); }
    public static CompoundTag payload(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
    }
    public static void writePayload(ItemStack stack,CompoundTag tag) {
        stack.set(DataComponents.CUSTOM_DATA,CustomData.of(tag));
    }
    public static CompoundTag data(ItemStack stack) {
        return stack.getOrDefault(DataComponents.BLOCK_ENTITY_DATA,CustomData.EMPTY).copyTag();
    }
    public static void save(CompoundTag n, NonNullList<ItemStack> items, Level level) {
        ContainerHelper.saveAllItems(n,items,level.registryAccess());
    }
    public static void load(CompoundTag n, NonNullList<ItemStack> items, Level level) {
        ContainerHelper.loadAllItems(n,items,level.registryAccess());
    }
    public static boolean disc(ItemStack s) { return s.has(DataComponents.JUKEBOX_PLAYABLE); }
    public static boolean same(ItemStack a, ItemStack b) { return ItemStack.isSameItemSameComponents(a,b); }
}

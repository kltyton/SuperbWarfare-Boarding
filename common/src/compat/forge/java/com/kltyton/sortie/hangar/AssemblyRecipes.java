package com.kltyton.sortie.hangar;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.resources.ResourceLocation;

final class AssemblyRecipes {
    static void applyRecipe(ItemStack spawn,ItemStack recipe){
        spawn.setCount(recipe.getCount());
        if(recipe.hasTag())spawn.getOrCreateTag().merge(recipe.getTag());
    }
    interface Visitor {void accept(ResourceLocation id,Recipe<?> recipe);}
    static void visit(RecipeManager manager,Visitor visitor){
        for(var r:manager.getRecipes())visitor.accept(r.getId(),r);
    }
    static Recipe<?> get(RecipeManager manager,ResourceLocation id){
        return manager.byKey(id).orElse(null);
    }
}

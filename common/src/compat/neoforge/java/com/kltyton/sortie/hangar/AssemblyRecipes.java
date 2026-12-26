package com.kltyton.sortie.hangar;

import java.util.Collection;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.resources.ResourceLocation;

final class AssemblyRecipes {
    interface Visitor {void accept(ResourceLocation id,Recipe<?> recipe);}
    static void visit(RecipeManager manager,Visitor visitor){
        for(var r:manager.getRecipes())visitor.accept(r.id(),r.value());
    }
    static Recipe<?> get(RecipeManager manager,ResourceLocation id){
        return manager.byKey(id).map(net.minecraft.world.item.crafting.RecipeHolder::value).orElse(null);
    }
}

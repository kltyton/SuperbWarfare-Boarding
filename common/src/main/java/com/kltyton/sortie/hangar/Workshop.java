package com.kltyton.sortie.hangar;

import com.kltyton.sortie.Platform;
import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.Level;

/** Use live datapack recipes. No client-supplied output, counts, NBT or duration. */
public final class Workshop {
    private Workshop(){}
    public static final int QUICK_TICKS=200, REVEAL_TICKS=320;
    public record Display(long id, CompoundTag vehicle, Berth station, int duration, long finish, boolean delivered){
        public float progress(long time,float partial){
            return delivered?1:Math.max(0,Math.min(1,1-(finish-time-partial)/duration));
        }
        public static Display from(CompoundTag n){
            if(!n.contains("assembly"))return null;
            var info=n.getCompound("assembly");
            return new Display(info.getLong("id"),info.getCompound("vehicle"),Berth.read(info.getCompound("station")),
                    Math.max(1,info.getInt("duration")),info.getLong("finish"),info.getBoolean("delivered"));
        }
    }
    public record Material(Ingredient ingredient,int count){}
    public record Order(String recipe,ItemStack output,boolean printing,int ticks,List<Material> materials){
        public String vehicle(){return Vehicles.box(output).getString("EntityType");}
        public boolean free(Player p){return !printing&&p.isCreative();}
        public int[] allocate(Player p){
            var stacks=p.getInventory().items;
            if(free(p))return new int[stacks.size()];
            return allocateMaterials(stacks,materials);
        }
    }
    public static List<Order> list(Level level){
        var result=new ArrayList<Order>();
        AssemblyRecipes.visit(level.getRecipeManager(),(id,recipe)->{
            var entry=read(level,id,recipe);
            if(entry!=null)result.add(entry);
        });
        result.sort(Comparator.comparing(Order::printing).thenComparing(Order::recipe));
        return List.copyOf(result);
    }
    static Order find(Level level,String key){
        var id=ResourceLocation.tryParse(key);
        return id==null?null:read(level,id,AssemblyRecipes.get(level.getRecipeManager(),id));
    }
    private static final boolean SBW=Platform.present("superbwarfare"),LV=Platform.present("ywzj_vehicle");
    private static Order read(Level level,ResourceLocation id,Recipe<?> recipe){
        if(recipe==null||id.toString().length()>256)return null;
        Order order=SBW?SuperbOrders.read(level,id,recipe):null;
        if(order==null&&LV)order=PrintingOrders.read(level,id,recipe);
        if(order==null||order.output().getCount()!=1||order.materials().isEmpty()||order.materials().size()>128
                ||order.materials().stream().anyMatch(m->m.count()<=0||m.ingredient()==null)
                ||!Vehicles.accepts(order.output(),level))return null;
        return order;
    }
    private static class SuperbOrders {
        static Order read(Level level,ResourceLocation id,Recipe<?> recipe){
            if(!(recipe instanceof com.atsuishio.superbwarfare.recipe.vehicle.VehicleAssemblingRecipe sb))return null;
            return new Order(id.toString(),recipe.getResultItem(level.registryAccess()).copy(),false,QUICK_TICKS,
                    sb.inputs.stream().map(i->new Material(i.getIngredient(),i.count)).toList());
        }
    }
    private static class PrintingOrders {
        static Order read(Level level,ResourceLocation id,Recipe<?> recipe){
            if(!(recipe instanceof org.ywzj.vehicle.recipe.VehiclePrintingRecipe lv))return null;
            return new Order(id.toString(),Limitless.printed(recipe.getResultItem(level.registryAccess())),true,Math.max(1,lv.getPrintingTime()),
                    lv.getInputs().stream().map(i->new Material(i.ingredient(),i.count())).toList());
        }
    }
    // Capacities allow overlapping tag and exact-item requirements to be reassigned
    // without charging any stack twice or depending on ingredient order.
    static int[] allocateMaterials(List<ItemStack> stacks,List<Material> costs){
        int first=1+stacks.size(),sink=first+costs.size();
        int[][] remaining=new int[sink+1][sink+1];
        for(int i=0;i<stacks.size();i++){
            ItemStack item=stacks.get(i);
            if(item.isEmpty())continue;
            remaining[0][i+1]=item.getCount();
            for(int k=0;k<costs.size();k++)if(costs.get(k).ingredient().test(item))
                remaining[i+1][first+k]=item.getCount();
        }
        for(int k=0;k<costs.size();k++)remaining[first+k][sink]=costs.get(k).count();
        int[] parent=new int[sink+1],queue=new int[sink+1];
        while(true){
            Arrays.fill(parent,-1);parent[0]=0;
            int head=0,tail=1;
            while(head<tail&&parent[sink]<0){
                int u=queue[head++];
                for(int v=1;v<=sink;v++)if(parent[v]<0&&remaining[u][v]>0){
                    parent[v]=u;queue[tail++]=v;
                }
            }
            if(parent[sink]<0)break;
            int n=Integer.MAX_VALUE;
            for(int v=sink;v!=0;v=parent[v])n=Math.min(n,remaining[parent[v]][v]);
            for(int v=sink;v!=0;v=parent[v]){
                remaining[parent[v]][v]-=n;remaining[v][parent[v]]+=n;
            }
        }
        for(int i=first;i<sink;i++)if(remaining[i][sink]>0)return null;
        int[] debit=new int[stacks.size()];
        for(int i=0;i<debit.length;i++)debit[i]=remaining[i+1][0];
        return debit;
    }
}

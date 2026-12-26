package com.kltyton.sortie.client;

import com.kltyton.sortie.ClientHooks;
import com.kltyton.sortie.Settings;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Curved optional glass does not use the Bedrock atlas. Advect a sparse
 * film over the actual section mesh, with the same rain supply as Luoyu. */
public final class RainFilm {
    private static final Map<Entity,Film> films=new WeakHashMap<>();
    private static long stamp=Long.MIN_VALUE;
    private static float storm;
    private static java.lang.ref.WeakReference<ClientLevel> current=new java.lang.ref.WeakReference<>(null);
    private static class Film { double amount; long tick=-1; }
    public static void weather(ClientLevel level,float supply){
        if(level==null)return;
        if(current.get()!=level){films.clear();current=new java.lang.ref.WeakReference<>(level);}
        storm=Mth.clamp(supply,0,1);stamp=level.getGameTime();
    }
    static void draw(Entity v,Vec3 center,Vec3[] grid,int arc,float partial,VertexConsumer batch,Matrix4f matrix){
        if(!Settings.vehiclePbr||v.level()!=current.get())return;
        long now=v.level().getGameTime();
        if(now-stamp>3 || now<stamp)return;
        var f=films.computeIfAbsent(v,k->new Film());
        if(now!=f.tick){
            long elapsed=f.tick<0?1:Math.max(1,now-f.tick);
            double exposure=v.level().isRainingAt(BlockPos.containing(center.add(0,.25,0)))?storm:0;
            f.amount=Mth.clamp(f.amount+Mth.clamp(exposure-f.amount,-.006*elapsed,.035*elapsed),0,1);
            f.tick=now;
        }
        if(f.amount<.015)return;
        int rows=grid.length/(arc+1);
        double time=(now%600000+partial)*.05;
        int total=(int)(f.amount*150);
        double wind=Math.min(1,v.getDeltaMovement().horizontalDistance());
        for(int k=0;k<total;k++){
            // Fixed vehicle-space seeds. Sliding beads leave a dim capillary tail.
            double seed=(k*.61803398875)%1;
            double cycle=time*(.10+.19*((k*53)%37)/37.0)+seed;
            double u=cycle-Math.floor(cycle);
            double x=arc*(.5+(k%2==0?1:-1)*(.015+.463*u));
            double z=(rows-1)*(.04+.91*((k*73)%151)/151.0-wind*.16*u);
            if(z<.03)continue;
            int i=(int)x,j=(int)z;
            int a=j*(arc+1)+i,b=a+arc+1;
            if(b+1>=grid.length||grid[a]==null||grid[a+1]==null||grid[b]==null||grid[b+1]==null)continue;
            Vec3 lateral=grid[a+1].subtract(grid[a]);
            Vec3 along=grid[b].subtract(grid[a]);
            Vec3 normal=along.cross(lateral).normalize();
            Vec3 point=grid[a].lerp(grid[a+1],x-i).lerp(grid[b].lerp(grid[b+1],x-i),z-j);
            if(point.lengthSqr()>32*32)continue;
            if(normal.dot(point)>0)normal=normal.scale(-1);
            point=point.add(normal.scale(.004));
            double width=.0045+.006*seed;
            Vec3 cross=along.normalize().scale(width);
            Vec3 down=lateral.normalize().scale(k%2==0?1:-1);
            int alpha=(int)(185*Math.min(1,Math.min(u,1-u)*10)*Math.min(1,f.amount*3));
            if(alpha<5)continue;
            Vec3 trail=point.subtract(down.scale(.028+.111*seed*u));
            quad(batch,matrix,point,trail,cross.scale(.56),(alpha/3<<24)|0xacc8d6);
            quad(batch,matrix,point.add(down.scale(width)),point.subtract(down.scale(width)),cross,(alpha<<24)|0xcce8f7);
        }
    }
    private static void quad(VertexConsumer batch,Matrix4f m,Vec3 p,Vec3 q,Vec3 side,int color){
        vertex(batch,m,p.add(side),color);vertex(batch,m,p.subtract(side),color);
        vertex(batch,m,q.subtract(side),color);vertex(batch,m,q.add(side),color);
    }
    private static void vertex(VertexConsumer batch,Matrix4f m,Vec3 v,int color){
        ClientHooks.hologramVertex(batch,m,(float)v.x,(float)v.y,(float)v.z,color);
    }
}

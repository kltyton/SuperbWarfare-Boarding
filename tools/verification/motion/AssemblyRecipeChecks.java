package com.kltyton.sortie.client;

import java.util.HashSet;
import java.util.Map;

public final class AssemblyRecipeChecks {
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
    }
    public static void main(String[] args){
        var bus=new AssemblyRecipe("ywzj_vehicle:hiace","WHEEL");
        var names=Map.of("hub","wheel1","wheel1","wheels","wheels","main");
        check(bus.module("hub",names)==AssemblyRecipe.WHEEL,"wheel subtree split");
        check(bus.lane(AssemblyRecipe.WHEEL,-1,0,1)==3&&bus.lane(AssemblyRecipe.WHEEL,1,0,1)==4,"wheel jacks");
        var grips=new HashSet<Integer>();
        for(int i=91;i<=108;i++){
            int group=bus.cut("main",i,134,AssemblyRecipe.BODY,0,0,0);
            check(bus.lane(group,0,0,0)==2,"passenger row");
            grips.add(group);
        }
        check(grips.size()==6,"seat lifting points");
        for(String id:new String[]{"ztz99a","ztz_99a"}){
            var tank=new AssemblyRecipe(id,"TANK");
            check(tank.cut("main",0,125,AssemblyRecipe.BODY,0,.5f,0)==0,"missing lower hull");
            check(tank.module("turret",Map.of())==7,"turret");
        }
        var boat=new AssemblyRecipe("assault_boat","BOAT");
        check(boat.module("root3",Map.of())==2,"outboard");
        check(boat.cut("root2",1,6,AssemblyRecipe.BODY,0,0,0)==0,"first keel");
        System.out.println("OK recipe: running gear, seat carriers, tracked hull, turret, boat");
    }
}

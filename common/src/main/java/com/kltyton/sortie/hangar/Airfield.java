package com.kltyton.sortie.hangar;

import com.kltyton.sortie.Sortie;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

/** Coordinates are measured from the pedestrian entrance, looking down the taxiway. */
final class Airfield {
    final LinkedHashMap<BlockPos,BlockState> plan=new LinkedHashMap<>();
    final BlockPos origin,desk;
    final Direction forward,right;
    final boolean dock,sloped;
    private static final int[] LANES={14,-14,42,66};
    Airfield(BlockPos origin,Direction facing,boolean dock){
        this(origin,facing,dock,true);
    }
    Airfield(BlockPos origin,Direction facing,boolean dock,boolean sloped){
        this.sloped=sloped;
        this.origin=origin;this.forward=facing;right=facing.getClockWise();this.dock=dock;
        desk=at(0,0,2);
        if(dock)pier();else hangar();
        plan.put(desk,Sortie.BLOCK.get().defaultBlockState().setValue(TerminalBlock.FACE,forward.getOpposite()));
    }
    BlockPos at(int x,int y,int z){return origin.relative(right,x).relative(forward,z).above(y);}
    private void put(int x,int y,int z,Block b){plan.put(at(x,y,z),b.defaultBlockState());}
    void configure(Hangar h){
        if(!dock&&sloped)h.doors.configure(forward);
        for(int i=0;i<4;i++){
            int x=LANES[i];
            h.bays[i]=new Berth(at(x,0,18).subtract(desk),forward);
            h.bays[i].route.add(at(x,0,51).subtract(desk));
        }
        h.sync();
    }
    private void pier(){
        for(int z=0;z<=36;z++)for(int x:new int[]{-2,-1,0,1,2,26,27,28,29}){
            put(x,-1,z,(x==-2||x==2||x==26||x==29)?Blocks.YELLOW_CONCRETE:Blocks.SMOOTH_STONE);
            if((x==-2||x==29)&&z%6==0)put(x,0,z,Blocks.SEA_LANTERN);
        }
    }
    private void beam(int x,int y,int z,boolean lamp){
        plan.put(at(x,y,z),(lamp?Sortie.LIGHT:Sortie.FRAME).get().defaultBlockState()
                .setValue(StructuralMember.FACE,lamp?right:forward));
    }
    int course(int a){return sloped?RoofPanel.course(a):14-(a+1)/3;}
    private void trim(int x,int y,int z,int part){
        plan.put(at(x,y,z),Sortie.PORTAL.get().defaultBlockState().setValue(Portal.PART,part)
                .setValue(Portal.FACE,z<18?forward.getOpposite():forward));
    }
    private void hangar(){
        for(int z=-13;z<=54;z++)for(int u=-17;u<=17;u++){
            int a=Math.abs(u), x=14+u;
            Block floor=Sortie.APRON.get();
            if(a>=12||z>36||z<0)floor=Blocks.SMOOTH_STONE;
            if(a==11||z==2&&a<11||z==34&&a<11)floor=Blocks.WHITE_CONCRETE;
            if(a==0&&(z%6<4||z>34)||a==13&&z%4<3)floor=Blocks.YELLOW_CONCRETE;
            if(a==10&&z%12==0)floor=Blocks.SEA_LANTERN;
            if(a==6&&(z==10||z==26))floor=Blocks.ORANGE_CONCRETE;
            put(x,-1,z,floor);
            if(z>36||z<0)continue;
            boolean rib=z%6==0;
            int roof=course(a);
            boolean door=z==0||z==36;
            Block shell=Sortie.LINER.get(),steel=Sortie.POST.get();
            // Clerestory and ridge lighting run between the trusses.
            boolean sky=!rib&&(a==1||a==2||a==8||a==9);
            Block sheet=sky?Sortie.GLASS.get():shell;
            if(sloped)plan.put(at(x,roof,z),RoofPanel.sheet(sheet,u>=0?right:right.getOpposite(),a,door||a==17));
            else put(x,roof,z,sheet);
            if(rib){
                beam(x,roof-1,z,false);
                if(sloped?a>0&&a<16&&roof>course(a+1):a%3==2&&a<17)beam(x,roof-2,z,false);
                if(door){
                    for(int y=10;y<roof-1;y++)put(x,y,z,shell);
                    if(!sloped||roof>9)beam(x,9,z,false);
                }
            }else if(a==5||a==12)beam(x,roof-1,z,true);
            if(a==17)for(int y=0;y<roof;y++){
                Block wall=y==0?Blocks.GRAY_CONCRETE:y==2?Blocks.CYAN_TERRACOTTA:
                        !rib&&y>=5&&y<=7?Sortie.GLASS.get():shell;
                put(x,y,z,wall);
            }
            if(a==16&&rib)for(int y=0;y<roof-1;y++)
                put(x,y,z,y==0?Blocks.POLISHED_ANDESITE:y==1?Blocks.YELLOW_TERRACOTTA:steel);
            if(a==15){
                if(!rib)plan.put(at(x,7,z),Sortie.FRAME.get().defaultBlockState().setValue(StructuralMember.FACE,right));
                if(z%6==3)beam(x,6,z,true);
            }
            if(door&&a>=13){
                for(int y=0;y<9;y++){
                    if(z==0&&u<0&&a<=15&&y<=2)continue; // Pedestrian entrance
                    put(x,y,z,a==13?steel:y==3||y==4?Sortie.GLASS.get():y==1?Blocks.CYAN_TERRACOTTA:shell);
                }
                if(a==13)for(int y=0;y<=8;y++)put(x,y,z==0?-1:37,y%2==0?Blocks.YELLOW_TERRACOTTA:Blocks.BLACK_CONCRETE);
            }
            if(a==15&&z%12==8){
                for(int k=-1;k<=1;k++)put(x,0,z+k,Blocks.CUT_COPPER);
                put(x,1,z,Blocks.IRON_BLOCK);put(x,2,z,Blocks.LANTERN);
            }
            if(a==14&&z%12==6){
                put(x,0,z,Blocks.RED_CONCRETE);put(x,1,z,Blocks.SMOOTH_STONE_SLAB);
            }
            if(a==15&&z%12==4){
                put(x,0,z,Blocks.POLISHED_ANDESITE);put(x,1,z,Blocks.IRON_BARS);
                put(x,2,z,Blocks.IRON_TRAPDOOR);
            }
        }
        // A deep sliding-door pocket, weather hood, number plate, clerestory
        // and recessed service grilles. Keep the full 25 x 9 passage clear.
        if(sloped)for(int end:new int[]{0,36})for(int u=-17;u<=17;u++){
            int a=Math.abs(u),x=u+14,out=end==0?-1:37,screen=end==0?u:-u;
            if(a<=16)trim(x,9,out,a==0||a==6||a==12?3:2);
            if(a==13)for(int y=0;y<9;y++)trim(x,y,out,y<2?1:0);
            if(a>=14&&a<=16)for(int y=0;y<9;y++){
                if(end==0&&u<0&&a<=15&&y<3)continue;
                if(y==3||y==4)put(x,y,end,Sortie.GLASS.get());
                else trim(x,y,end,y==7?6:7);
            }
            // Close the triangular end on the outer plane of the last rib.
            // The roof shell supplies the sloping infill above this course.
            for(int y=10;y<course(a);y++)put(x,y,end,Sortie.LINER.get());
            if(a<=10){
                if(a<10&&a%5!=0)put(x,10,end,Sortie.GLASS.get());
                else trim(x,10,end,7);
            }
            if(a<=7&&a>=3)trim(x,11,end,6);
            if(screen==-1||screen==0)trim(x,12,out,screen==-1?4:5);

        }
        // Open door tracks and a suspended maintenance crane on the service rails.
        for(int x=-1;x<=29;x++){
            beam(x,8,12,false);
            if(x%6==2)beam(x,8,13,true);
        }
        for(int x=24;x<=26;x++)put(x,7,12,Blocks.YELLOW_TERRACOTTA);
        for(int y=5;y<=6;y++)put(26,y,12,Blocks.CHAIN);
        for(int side:new int[]{-1,1}){
            for(int k=0;k<6;k++){
                int x=14+side*(9+k);
                put(x,0,-8,Blocks.POLISHED_DEEPSLATE);
                if(k!=2)put(x,1,-8,k==0?Blocks.YELLOW_TERRACOTTA:Blocks.BROWN_TERRACOTTA);
                if(k%2==0)put(x,2,-8,Blocks.LIGHT_GRAY_CONCRETE);
            }
            for(int i=0;i<11;i++)put(14+side*(6+i),0,-13,Blocks.IRON_BARS);
            for(int i=0;i<5;i++)put(14+side*16,i,-12,Blocks.IRON_BARS);
            put(14+side*16,5,-12,Blocks.SEA_LANTERN);
        }
        for(int i=1;i<LANES.length;i++)for(int z=1;z<=54;z++)for(int side=-10;side<=10;side++){
            boolean edge=Math.abs(side)==10;
            Block floor=edge?(z%8==0?Blocks.SEA_LANTERN:Blocks.WHITE_CONCRETE):Blocks.SMOOTH_STONE;
            if(side==0&&z%5<3||Math.abs(side)==7&&(z==10||z==26))floor=Blocks.YELLOW_CONCRETE;
            if(z==3&&Math.abs(side)<=8)floor=Blocks.WHITE_CONCRETE;
            put(LANES[i]+side,-1,z,floor);
        }
    }
}

package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;
import static java.lang.Math.*;
import static cn.crownatlas.WaysidePlan.Kind;

/**
 * Three independent excavations. Coordinates are in the portal's frame and
 * Y is relative to the road clearing. Build containment first, then cut the
 * openings. Every ramp has a landing before a turn and is three blocks wide.
 */
final class BurialGround {
    private final RelicSite s;
    private final Block wall,trim,step,ledge,metal;
    private static final int[] SIDES={-1,1};
    private BurialGround(RelicSite s,Kind type){
        this.s=s;
        var land=s.tradition();
        boolean dry=type==Kind.WELL,deep=land==Tradition.IRON||land==Tradition.FROST;
        wall=dry?SANDSTONE:deep?DEEPSLATE_BRICKS:STONE_BRICKS;
        trim=dry?CUT_SANDSTONE:deep?POLISHED_DEEPSLATE:POLISHED_ANDESITE;
        step=dry?SMOOTH_SANDSTONE_STAIRS:deep?DEEPSLATE_BRICK_STAIRS:STONE_BRICK_STAIRS;
        ledge=dry?SMOOTH_SANDSTONE_SLAB:deep?DEEPSLATE_BRICK_SLAB:STONE_BRICK_SLAB;
        metal=switch(land){
            case BAY,RIVER,FIR -> WAXED_OXIDIZED_CUT_COPPER;
            case IRON,FROST -> POLISHED_BLACKSTONE_BRICKS;
            case MAPLE,RED -> WAXED_EXPOSED_CUT_COPPER;
            case SAND,GRAIN -> CUT_RED_SANDSTONE;
        };
    }
    static void paint(RelicSite s,Kind k){
        var tomb=new BurialGround(s,k);
        switch(k){
            case WELL->tomb.sunCourt();
            case FLOOD->tomb.tide();
            case CAIRN->tomb.knoll();
            default->throw new IllegalArgumentException(k.name());
        }
    }
    // y refers to the solid floor at the upper end. A reverse climb uses
    // exactly the same staircase. Never clear the cover above the tunnel.
    private void descent(int x0,int y,int z0,Direction down,int n,boolean tunnel){
        int dx=down.getStepX(),dz=down.getStepZ();
        for(int i=0;i<n;i++)for(int k=-2;k<=2;k++){
            int x=x0+dx*i+dz*k,z=z0+dz*i-dx*k,h=y-i;
            if(!s.owns(x,z))continue;
            if(abs(k)==2){
                if(tunnel){
                    s.column(x,z,h-2,h+5,wall);
                    if((i+k+6)%4==0){
                        s.put(x,h+2,z,OCHRE_FROGLIGHT);
                        s.put(x,h+3,z,metal);
                    }
                }else{
                    s.column(x,z,h-2,h,trim);
                    s.put(x,h+1,z,ledge);
                    if(i==2||i==n-2){
                        s.put(x,h+1,z,metal);s.put(x,h+2,z,LANTERN);
                    }
                }
            }else{
                s.column(x,z,h-2,h-1,trim);
                s.cut(x,z,h+1,h+4);
                s.stair(x,h,z,step,down.getOpposite());
                if(tunnel)s.put(x,h+5,z,i%4==1?metal:wall);
            }
        }
    }
    private void room(int left,int right,int front,int back,int y,int clear){
        s.box(left-1,y-1,front-1,right+1,y+clear+1,back+1,wall);
        s.box(left,y+1,front,right,y+clear,back,AIR);
        s.box(left,y,front,right,y,back,trim);
    }
    private void plinth(int x,int y,int z,boolean across){
        int a=across?2:1,b=across?1:2;
        s.box(x-a,y+1,z-b,x+a,y+1,z+b,metal);
        s.box(x-a+1,y+2,z-b+1,x+a-1,y+2,z+b-1,CHISELED_STONE_BRICKS);
        s.box(x-a+1,y+3,z-b+1,x+a-1,y+3,z+b-1,ledge);
        s.put(x-a,y+2,z-b,SOUL_LANTERN);s.put(x+a,y+2,z+b,SOUL_LANTERN);
    }
    private void standing(int x,int y,int z,int h){
        s.box(x-1,y+1,z-1,x+1,y+2,z+1,trim);
        s.column(x,z,y+3,y+h-1,wall);
        s.put(x,y+h-2,z,metal);s.put(x,y+h,z,CHISELED_STONE_BRICKS);
        s.put(x,y+h+1,z,ledge);
    }
    private void sunCourt(){
        // An open well. Three galleries per side, alternating flights and
        // landings. Both arms lead to the tomb behind the reflecting pool.
        for(int z=max(s.z1,-16);z<=min(16,s.z2);z++)for(int x=max(s.x1,-16);x<=min(16,s.x2);x++){
            int r=max(abs(x),abs(z));
            if(r<=14){
                s.column(x,z,-24,-23,wall);s.put(x,-22,z,trim);
                s.cut(x,z,-21,max(2,s.ground(x,z)+1));
            }else{
                s.floor(x,0,z,trim);
                s.column(x,z,-23,-1,wall);
                for(int y:new int[]{-21,-16,-8,-1})s.put(x,y,z,metal);
                if(r==15&&(abs(x)>2||z<0)){
                    s.put(x,1,z,ledge);
                    if(floorMod(x+z,7)==0){
                        s.put(x,1,z,trim);s.put(x,2,z,CHISELED_SANDSTONE);
                    }
                }
            }
        }
        // Main pool only a single source deep. Its entire perimeter and base
        // are solid; the ambulatory stays dry even on chunk boundaries.
        for(int x=-7;x<=7;x++)for(int z=-6;z<=7;z++){
            int d=max(max(abs(x),abs(z)),abs(x)+abs(z)-4);
            if(d>7)continue;
            s.put(x,-22,z,d==7?CUT_RED_SANDSTONE:WATER);
            if(d<=1){
                s.put(x,-22,z,trim);s.column(x,z,-21,-20,metal);
                if(d==0){s.column(x,z,-19,-16,CHISELED_SANDSTONE);s.put(x,-15,z,OCHRE_FROGLIGHT);}
            }
        }
        s.box(-2,-2,9,2,0,14,trim);
        s.path(0,15,19,0,2);
        s.box(-2,1,12,2,4,14,AIR);
        for(int sign:SIDES){
            int side=12*sign;
            s.box(sign*10,-10,10,sign*14,-8,14,trim);
            s.box(sign*10,-18,-1,sign*14,-16,1,trim);
            s.box(sign*10,-22,-14,sign*14,-22,-8,trim);
            s.box(sign*10,-22,13,sign*14,-11,14,wall);
            s.box(sign*10,-22,0,sign*14,-19,1,wall);
            // A ribbed arcade on the well side. Avoid every walking file.
            for(int z:new int[]{-9,-1,9}){
                int x=9*sign;
                s.column(x,z,-22,1,trim);
                for(int y:new int[]{-20,-13,-5}){
                    s.put(x,y,z,CHISELED_SANDSTONE);
                    s.put(x-sign,y,z,metal);
                    s.put(x-sign,y+1,z,LANTERN);
                }
                s.box(x,-2,z,sign*15,0,z,trim);
            }
            for(int y:new int[]{-15,-7})for(int j=-9;j<=9;j++){
                int high=y+5-max(0,abs(j)%8-4);
                if(abs(j)<2||abs(j)>7)high=y+3;
                // Narrow stone ribs between the vertical supports.
                s.column(sign*9,j,high,y+6,wall);
            }
            descent(2*sign,0,12,sign==1?EAST:WEST,8,false);
            descent(side,-8,9,NORTH,8,false);
            descent(side,-16,-2,NORTH,6,false);
            // Mortuary shelves line the far wall under a carved baldachin.
            for(int k:new int[]{3,7,11}){
                s.column(sign*k,-14,-21,-15,wall);
                s.put(sign*k,-14,-14,CHISELED_SANDSTONE);
                s.put(sign*k,-20,-13,SOUL_LANTERN);
                s.put(sign*k,-21,-13,trim);
            }
            standing(7*sign,0,-11,sign>0?10:6);
            s.box(6*sign,-22,-12,8*sign,0,-11,trim);
            s.box(sign*3,-22,9,sign*3,-3,9,trim);
            s.box(sign*9,-22,9,sign*9,-1,9,trim);
            standing(4*sign,0,15,7);
        }
        // A high sun opening, and a covered, darker burial hall below it.
        s.box(-8,-14,-14,8,-13,-8,trim);
        s.box(-2,-14,-12,2,-13,-10,AIR);
        s.box(-8,-1,-14,8,0,-8,wall);
        s.box(-2,-1,-12,2,0,-10,AIR);
        for(int z:new int[]{-14,-8})for(int x:new int[]{-8,-4,4,8}){
            s.column(x,z,-21,-2,trim);
            s.put(x,-16,z,metal);s.put(x,-7,z,metal);
        }
        for(int i=-5;i<=5;i++)for(int h=1;h<8;h++){
            int d=i*i+(h-4)*(h-4);
            s.put(i,-22+h,-14,d<2?OCHRE_FROGLIGHT:d<7?CUT_RED_SANDSTONE:d<12?metal:wall);
        }
        plinth(0,-22,-13,true);
        s.box(-4,7,15,4,8,15,trim);s.put(0,7,15,OCHRE_FROGLIGHT);
        s.box(-2,-22,-8,2,-22,-8,metal);
        // The shadow of a graduated brass sight falls on the well dial.
        // A low coping warns of the drop without masking the stairs.
        s.box(-2,1,9,2,1,9,ledge);
        for(int x=-5;x<=5;x++)for(int z=9;z<=14;z++)
            if(abs(x)<=1&&z%2==0)s.put(x,0,z,x==0?CUT_RED_SANDSTONE:CHISELED_SANDSTONE);
        for(int sign:SIDES){
            s.box(8*sign,0,-14,13*sign,1,-14,CUT_RED_SANDSTONE);
            // A pair of gilded meridian markers over the tree line.
            // Both obelisks bear on the outside of the well, clear of stairs.
            int tip=sign>0?23:18;
            s.column(13*sign,-14,-22,3,trim);
            s.box(sign*11,0,-16,sign*15,2,-14,trim);
            s.box(sign*12,3,-16,sign*14,tip-5,-14,wall);
            for(int h:new int[]{3,7,tip-6}){
                s.box(sign*12,h,-16,sign*14,h,-14,metal);
                s.put(sign*13,h,-14,CHISELED_SANDSTONE);
            }
            s.column(sign*13,-15,tip-4,tip,metal);
            for(int d:SIDES){
                s.column(sign*13+d,-15,tip-4,tip-2,trim);
                s.column(sign*13,-15+d,tip-4,tip-2,trim);
                s.put(sign*13,tip-3,-15+d,OCHRE_FROGLIGHT);
            }
            s.put(sign*13,tip,-15,CHISELED_SANDSTONE);
            s.put(sign*13,tip+1,-15,LIGHTNING_ROD);
            for(int v=-13;v<=13;v++)for(int y:new int[]{-21,-14,-6}){
                int a=floorMod(v+15,6);
                if(a<=1){
                    s.column(15*sign,v,y,y+4,CHISELED_SANDSTONE);
                    for(int k:new int[]{0,3})s.put(15*sign,y+k,v,metal);
                }else if(a==3){
                    s.put(15*sign,y+2,v,RED_GLAZED_TERRACOTTA);
                    s.put(15*sign,y+3,v,OCHRE_FROGLIGHT);
                }
            }
            for(int j=0;j<9;j++){
                int x=sign*(j+1);
                s.put(x,-22,-9,j%3==0?CUT_RED_SANDSTONE:CHISELED_SANDSTONE);
                if(j<6){
                    s.column(x,-14,-11,-2,wall);
                    s.put(x,-10,-14,CHISELED_SANDSTONE);
                    s.put(x,-9,-14,j==3?OCHRE_FROGLIGHT:metal);
                }
            }
        }
        // The inscription continues around the soffit, lit from the shaft.
        for(int v=-12;v<=-9;v++)for(int u=-4;u<=4;u++)
            if(abs(u)==4||v==-9)s.put(u,-14,v,(u+v)%3==0?CHISELED_SANDSTONE:metal);
    }
    private void tide(){
        // The canal crosses the direct axis, so the dry route follows two
        // timbers to the far shore. A second stair comes up beside the mound.
        room(-14,14,-15,13,-12,9);
        for(int u=-9;u<=11;u++)for(int v=-8;v<=9;v++){
            if(v< -6&&abs(u)>7||v>7&&abs(u)>6)continue;
            s.put(u,-13,v,PRISMARINE_BRICKS);
            s.put(u,-12,v,WATER);
        }
        for(int sign:SIDES){
            int x=sign*8;
            s.box(x-1,-12,-11,x+1,-12,-4,SPRUCE_PLANKS);
            for(int z:new int[]{-9,-5,0,5,9}){
                s.column(sign*6,z,-12,-3,DARK_OAK_LOG);
                s.put(sign*6,-6,z,metal);
                s.box(sign*6,-4,z,sign*14,-4,z,s.aligned(DARK_OAK_LOG,true));
                s.hang(sign*7,-5,z);
            }
            for(int z:new int[]{-13,-10,-5}){
                s.box(sign*11,-11,z-1,sign*13,-11,z+1,wall);
                s.put(sign*12,-10,z,CHISELED_STONE_BRICKS);
                s.put(sign*12,-9,z,SOUL_LANTERN);
            }
            for(int z:new int[]{2,5,8})s.box(sign*4,-12,z,sign*5,-12,z+1,MOSSY_STONE_BRICKS);
        }
        // Raised dock and wooden braces in front of the flooded chamber.
        s.box(-2,-12,-5,8,-12,-3,SPRUCE_PLANKS);
        s.box(-8,-12,-11,8,-12,-9,PRISMARINE_BRICKS);
        s.box(-2,-12,-3,2,-12,-2,trim);
        s.box(-9,-12,-10,-7,-12,10,DARK_OAK_PLANKS);
        for(int z:new int[]{-7,-3,2,6}){
            s.column(-10,z,-12,-10,STRIPPED_DARK_OAK_LOG);s.put(-10,-9,z,LANTERN);
        }
        for(int j=0;j<3;j++){
            s.box(4,-12,j*2,4+j%2,-12,j*2+1,SPRUCE_SLAB);
            s.put(5,-12,j*2,SPRUCE_LOG);
        }
        // Cool bars of light in the water; raised stone kerbs on the roof.
        for(int x:new int[]{-5,4}){
            s.box(x-1,0,-2,x+1,1,4,trim);
            s.box(x,-3,-1,x+1,2,3,AIR);
            for(int z=-1;z<=3;z++)s.rail(x,0,z,IRON_BARS,false);
            s.box(x+1,0,-1,x+1,0,3,CYAN_STAINED_GLASS);
        }
        for(int x=-5;x<=5;x++){
            int h=7-abs(x)/2;
            s.column(x,-14,-11+h,-4,metal);
            s.put(x,-12+h,-14,PRISMARINE_BRICK_SLAB);
        }
        plinth(0,-12,-13,true);
        s.box(-3,-11,-15,3,-5,-15,DARK_PRISMARINE);
        s.box(0,-10,-14,0,-6,-14,SEA_LANTERN);
        for(int sign:SIDES)for(int j=0;j<3;j++)
            s.put(sign*(1+j),-8+j,-14,WAXED_OXIDIZED_CUT_COPPER);
        // The funeral skiff lies against the rotten pontoon. Keep it off
        // the dry walkway and leave both buried stairs at full width.
        for(int v=0;v<=6;v++){
            int w=v==0||v==6?0:1;
            s.box(2-w,-12,v,2+w,-12,v,DARK_OAK_PLANKS);
            if(w==0)s.put(2,-11,v,s.face(DARK_OAK_STAIRS,v==0?NORTH:SOUTH));
            else{
                for(int side:SIDES)s.put(2+side,-11,v,s.face(DARK_OAK_STAIRS,side>0?EAST:WEST));
                if(v==2||v==4)s.put(2,-11,v,SPRUCE_SLAB);
            }
        }
        for(int x:new int[]{3,5}){
            s.column(x,-2,-12,-10,STRIPPED_DARK_OAK_LOG);
            s.put(x,-10,-2,metal);s.put(x,-9,-2,LANTERN);
        }
        s.put(5,-11,1,BARREL);s.put(4,-11,4,SPRUCE_SLAB);
        // Waterline and bronze mooring rings run along the buried quays.
        for(int side:SIDES){
            for(int v=-14;v<=11;v++){
                int patina=s.roll(v,side,17,5);
                s.put(15*side,-11,v,patina==1?MOSSY_STONE_BRICKS:PRISMARINE_BRICKS);
                s.put(15*side,-10,v,patina==2?DARK_PRISMARINE:metal);
                if((v+16)%4==0){
                    s.column(15*side,v,-9,-5,DARK_PRISMARINE);
                    s.put(15*side,-7,v,SEA_LANTERN);
                    s.put(15*side,-4,v,CHISELED_STONE_BRICKS);
                }
            }
            for(int x=3;x<=13;x++){
                int y=-7+abs(x-8)/2;
                s.put(side*x,y,-16,metal);
                s.put(side*x,y-1,-16,DARK_PRISMARINE);
                if(x%4==0){
                    s.column(side*x,-15,-11,-4,POLISHED_BASALT);
                    s.put(side*x,-9,-15,metal);s.put(side*x,-8,-15,SEA_LANTERN);
                }
            }
            for(int z:new int[]{-8,-3,2,7}){
                s.box(side*3,-4,z,side*6,-4,z,s.aligned(DARK_OAK_LOG,true));
                s.column(side*4,z,-6,-5,CHAIN);s.hang(side*4,-7,z);
            }
        }
        // Lower courses are sheltered by the ship ribs; salt has broken
        // away the high courses. The water always stays below the causeway.
        for(int x=-10;x<=10;x++){
            s.put(x,-9,14,x%5==0?SEA_LANTERN:DARK_PRISMARINE);
            for(int v=-13;v<=-8;v++)
                if(s.roll(x,1,v,7)==0)s.put(x,-12,v,PRISMARINE);
        }
        // A battered boat shed over the descending flight.
        s.pad(0,8,3,6,0,PRISMARINE_BRICKS);
        s.path(0,13,19,0,2);
        for(int sign:SIDES){
            for(int z:new int[]{3,8,13}){
                s.column(sign*3,z,1,6,STRIPPED_DARK_OAK_LOG);
                s.box(sign*3,6,z,0,6,z,s.aligned(DARK_OAK_LOG,true));
                s.hang(sign*2,5,z);
            }
            for(int u=1;u<=5;u++){
                int h=10-(u+1)/2;
                s.box(sign*u,h,2,sign*u,h,14,s.face(DARK_PRISMARINE_STAIRS,sign>0?WEST:EAST));
                s.box(sign*u,h-1,2,sign*u,h-1,14,DARK_PRISMARINE);
            }
            for(int x=5;x<=11;x+=3){
                int z=9+s.roll(x,2,sign,4);
                int y=s.ground(sign*x,z);
                s.column(sign*x,z,y,y+2,WAXED_WEATHERED_CUT_COPPER);
                s.put(sign*x,y+3,z,CHISELED_STONE_BRICKS);
            }
        }
        s.box(0,9,1,0,10,15,s.aligned(SPRUCE_LOG,false));
        s.hang(0,8,15);
        descent(0,0,10,NORTH,12,true);
        s.box(-1,-11,-3,1,-8,-2,AIR);
        s.box(-1,-12,-3,1,-12,-2,trim);
        // The return passage surfaces away from the first threshold.
        s.pad(-12,-7,2,2,0,trim);
        s.box(-14,-12,8,-7,-12,11,DARK_OAK_PLANKS);
        s.box(-14,-11,8,-7,-6,11,AIR);
        descent(-12,0,-4,SOUTH,12,true);
        s.box(-13,1,-6,-11,4,-5,AIR);
        s.box(-13,5,-5,-11,5,-5,metal);
        // A low boathouse over the second stair. Its long sides support
        // a shallow copper roof, with the stair mouth open to the bank.
        for(int u=-3;u<=3;u++){
            int x=-12+u,h=9-abs(u);
            for(int v=-8;v<=2;v++){
                if(abs(u)==3){
                    if(v==-8||v==-4||v==1){
                        s.column(x,v,min(0,s.ground(x,v)),6,wall);
                        s.put(x,4,v,metal);
                    }else if(v<2){
                        s.column(x,v,min(0,s.ground(x,v)),1,MOSSY_STONE_BRICKS);
                        s.put(x,2,v,ledge);
                    }
                    s.put(x,6,v,s.aligned(STRIPPED_DARK_OAK_LOG,false));
                }
                if(v==-8||v==1)s.column(x,v,6,h,trim);
                if(v==1&&abs(u)<3)s.column(x,v,0,6,wall);
                if(u==0)s.put(x,h,v,s.aligned(DARK_OAK_LOG,false));
                else s.put(x,h+1,v,s.tile(WAXED_OXIDIZED_CUT_COPPER_STAIRS,
                        u>0?WEST:EAST,RoofTile.Profile.PITCH));
            }
        }
        s.put(-12,6,-8,CHISELED_STONE_BRICKS);s.hang(-12,5,-8);
        // A tide mark and a copper-rimmed oculus face the main stair.
        for(int u=-2;u<=2;u++){
            s.put(-12+u,1,1,DARK_PRISMARINE);
            s.put(-12+u,2,1,metal);
            s.put(-12+u,6,1,STRIPPED_SPRUCE_LOG);
            for(int h=-1;h<=1;h++){
                int ring=abs(u)+abs(h);
                if(ring<=2)s.put(-12+u,4+h,1,ring==0?SEA_LANTERN:
                        ring==1?WAXED_OXIDIZED_CUT_COPPER:DARK_PRISMARINE);
            }
            if(abs(u)==2){
                s.column(-12+u,2,1,6,DARK_OAK_LOG);
                s.put(-12+u,2,2,metal);s.put(-12+u,3,2,LANTERN);
            }
        }
        for(int v=0;v<=5;v++){
            int ledge=-10+v;
            s.put(2,ledge,v,metal);
            s.put(2,ledge+1,v,v%3==0?SEA_LANTERN:DARK_PRISMARINE);
        }
        for(int side:SIDES){
            s.column(-12+side*2,-5,-1,5,wall);
            s.put(-12+side*2,6,-5,LANTERN);
        }
    }

    private void knoll(){
        // Fallen dolmen above a three-flight dog-leg, split by a memorial
        // screen. The shaft illuminates one end of a long transverse hall.
        for(int x=max(-16,s.x1);x<=min(16,s.x2);x++)
            for(int z=max(-16,s.z1);z<=min(15,s.z2);z++){
                double d=hypot((x+1)*.91,z+1)+.85*sin(.54*x+.28*z)+.66*sin(.71*z);
                int y=s.ground(x,z),high=(int)round(8.5*max(0,1-d*d/179));
                if(high<=max(y,0))continue;
                s.column(x,z,y,high-1,d>11?COBBLESTONE:DIRT);
                boolean rib=abs(z+2)<=1&&abs(x)>5||abs(x)<=1&&z< -6;
                s.put(x,high,z,rib?s.rock(x,high,z):GRASS_BLOCK);
                if(!rib&&abs(x)>3&&s.roll(x,1,z,9)==2)s.put(x,high+1,z,FERN);
            }
        for(int sign:SIDES){
            int x=sign*4;
            standing(x,-1,12,sign==1?8:7);
            s.column(x-sign,11,-2,6,wall);
            s.column(x-sign,13,-2,6,wall);
            s.column(x-sign,12,-2,6,wall);
            s.put(x-sign,5,14,CHISELED_STONE_BRICKS);
            s.put(x-sign,6,14,SOUL_LANTERN);
        }
        s.box(-4,7,11,4,8,13,trim);
        s.box(-2,9,12,2,9,13,MOSSY_COBBLESTONE_SLAB);
        s.put(0,7,13,metal);
        s.path(0,12,19,0,2);
        s.box(-2,1,12,2,6,14,AIR);
        // Vaulted southern vestibule and the turning flight.
        room(-3,6,1,5,-6,5);
        s.box(-2,-5,2,3,-1,2,wall);
        for(int x=0;x<=2;x++){
            s.put(x,-4,2,CHISELED_STONE_BRICKS);s.put(x,-3,2,metal);
            s.put(x,-2,2,CHISELED_STONE_BRICKS);
        }
        s.put(1,-3,2,OCHRE_FROGLIGHT);
        s.column(5,4,-5,-3,trim);s.put(5,-2,4,LANTERN);
        room(-14,-10,1,5,-14,6);
        room(-13,13,-14,-5,-20,10);
        room(9,13,-5,10,-20,6);
        // Continuous transverse ribs and dark recessed burial niches.
        for(int x:new int[]{-12,-7,-3,3,7,12}){
            for(int z=-14;z<=-5;z++){
                int h=10-max(0,abs(z+10)-1);
                s.column(x,z,-20+h,-10,trim);
                if(z==-14||z==-5){
                    s.column(x,z,-19,-10,wall);
                    s.put(x,-17,z,metal);
                }
            }
        }
        for(int x:new int[]{-10,-5,5,10}){
            for(int h:new int[]{-19,-16}){
                s.box(x-1,h,-14,x+1,h,-13,trim);
                s.box(x-1,h+1,-14,x+1,h+1,-14,BONE_BLOCK);
                s.put(x,h+1,-13,CHISELED_STONE_BRICKS);
            }
        }
        for(int x:new int[]{-8,0,8}){
            s.column(x,-10,-12,-10,CHAIN);s.hang(x,-13,-10);
        }
        plinth(0,-20,-13,true);
        for(int sign:SIDES){
            s.column(sign*3,-12,-19,-15,CHISELED_DEEPSLATE);
            s.put(sign*3,-14,-12,SOUL_LANTERN);
        }
        for(int x=-2;x<=2;x++)for(int z=-8;z<=-6;z++){
            if((abs(x)+abs(z+7))>2)continue;
            s.cut(x,z,-9,13);
            s.put(x,-20,z,abs(x)==2?MOSS_BLOCK:MOSSY_STONE_BRICKS);
        }
        descent(0,0,11,NORTH,6,true);
        descent(-2,-6,4,WEST,8,true);
        descent(-11,-14,1,NORTH,6,true);
        s.box(-1,-5,4,1,-2,5,AIR);
        s.box(-13,-13,2,-10,-9,5,AIR);
        s.box(-12,-19,-7,-10,-15,-5,AIR);
        s.box(-12,-20,-7,-10,-20,-5,trim);
        // The two lines of bronze and slate are an astronomical calendar.
        // It can be recognised from both aisles. The broken vault casts a
        // moving pool of sunlight on a matching ring in the pavement.
        for(int x=-5;x<=5;x++)for(int h=1;h<=9;h++){
            int d=x*x+(h-5)*(h-5);
            if(d>19)continue;
            Block stone=d<=1?SEA_LANTERN:d<=4?GILDED_BLACKSTONE:
                    d<=9?POLISHED_DEEPSLATE:d<14?metal:d<=17?CHISELED_STONE_BRICKS:wall;
            s.put(x,-20+h,-15,stone);
            if(d>=13&&d<=17)s.put(x,-20+h,-14,stone);
        }
        for(int x=-7;x<=7;x++)for(int z=-12;z<=-5;z++){
            int d=x*x+(z+8)*(z+8);
            if(d>=8&&d<=13)s.put(x,-20,z,(x+z)%3==0?metal:CHISELED_STONE_BRICKS);
            if(abs(x)>=4&&z==-9)s.put(x,-20,z,COBBLED_DEEPSLATE);
        }
        for(int side:SIDES){
            int x=6*side;
            s.box(x-1,-19,-6,x+1,-19,-5,wall);
            s.column(x,-6,-18,-16,CHISELED_DEEPSLATE);
            s.put(x,-15,-6,metal);s.put(x,-14,-6,SOUL_LANTERN);
            for(int z:new int[]{-14,-8,-3})if(z< -6){
                s.box(12*side,-12,z,14*side,-11,z,CRACKED_STONE_BRICKS);
            }
            s.box(side*3,1,11,side*4,5,11,trim);
            s.put(side*3,5,13,CHISELED_DEEPSLATE);
        }
        for(int x=-3;x<=3;x++)s.put(x,7,13,x==0?GILDED_BLACKSTONE:CHISELED_STONE_BRICKS);
        // The return stair and ladder shaft surface in a hollow behind a
        // standing stone. Its ledge remains open to the east.
        s.box(9,-20,-3,13,-13,11,trim);
        s.box(9,-12,-3,13,-7,11,AIR);
        s.box(10,-19,-7,12,-13,-4,AIR);
        s.box(10,-20,-7,12,-20,-2,trim);
        s.box(10,-19,-3,12,-13,-2,AIR);
        descent(11,-12,6,NORTH,8,true);
        s.box(9,-12,7,13,-12,11,trim);
        s.box(10,-11,7,12,-7,10,AIR);
        s.pad(11,11,2,2,0,trim);
        s.box(10,-11,10,12,5,11,AIR);
        s.box(10,-11,12,12,2,12,wall);
        s.ladder(11,11,-11,1,NORTH);
        s.put(10,3,12,SOUL_LANTERN);s.put(12,3,12,SOUL_LANTERN);
        s.put(13,-10,8,OCHRE_FROGLIGHT);s.put(13,-11,8,trim);
    }
}

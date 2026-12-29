package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BellAttachType;
import net.minecraft.world.level.block.state.properties.Half;

import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

/**
 * Occupied places on the country lanes. The centreline is always clear from
 * the approach to the hearth stair, chapel aisle or saw floor. Outbuildings
 * and working yards have independent footings on the original slope.
 */
final class RoadHouses {
    private static final int[] SIDES={-1,1};
    private final RelicSite s;
    private final Tradition region;
    private final HousePalette mat;
    private final HousePalette.Cover roof;
    private final Block stone,cloth,glass;
    private final boolean shallow;

    static void paint(RelicSite s,int type){
        if(!s.near(0,0,18))return;
        var site=new RoadHouses(s);
        s.path(0,5,18,type==2?0:1,2);
        switch(type){
            case 0->site.inn();
            case 1->site.chapel();
            case 2->site.mill();
            default->throw new IllegalArgumentException("Road house "+type);
        }
    }
    private RoadHouses(RelicSite site){
        s=site;region=s.tradition();mat=HousePalette.of(region);
        roof=mat.cover(s.roll(4,7,-5,3));
        shallow=region==Tradition.SAND||region==Tradition.BAY||region==Tradition.MAPLE;
        stone=switch(region){
            case RED->BRICKS;
            case IRON,FROST->DEEPSLATE_BRICKS;
            case SAND->CUT_SANDSTONE;
            case FIR,BAY->POLISHED_DIORITE;
            case MAPLE->MUD_BRICKS;
            default->STONE_BRICKS;
        };
        cloth=switch(region){
            case RED,MAPLE->RED_WOOL;
            case RIVER,FIR->CYAN_WOOL;
            case FROST,BAY->BLUE_WOOL;
            case IRON->GRAY_WOOL;
            case SAND,GRAIN->YELLOW_WOOL;
        };
        glass=switch(region){
            case RED,MAPLE->RED_STAINED_GLASS;
            case RIVER,FIR->CYAN_STAINED_GLASS;
            case FROST,BAY->BLUE_STAINED_GLASS;
            case IRON->PURPLE_STAINED_GLASS;
            case SAND,GRAIN->ORANGE_STAINED_GLASS;
        };
    }
    private void deck(int x1,int z1,int x2,int z2,int h,Block b){
        for(int x=max(s.x1,x1);x<=min(s.x2,x2);x++)
            for(int z=max(s.z1,z1);z<=min(s.z2,z2);z++)s.floor(x,h,z,b);
    }
    private void beam(int x,int y,int z,int end){
        s.box(x,y,z,end,y,z,s.aligned(mat.log,true));
    }
    private void purlin(int x,int y,int z,int end){
        s.box(x,y,z,x,y,end,s.aligned(mat.log,false));
    }
    private void brace(int x,int y,int z,Direction d){
        s.put(x,y,z,s.face(mat.stairs,d).setValue(HALF,Half.TOP));
    }
    private void taper(int x,int y,int z,int count){
        s.put(x,y,z,CANDLE.defaultBlockState().setValue(CANDLES,count).setValue(LIT,true));
    }
    private void trough(int x,int y,int z){
        s.put(x,y,z,WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL,3));
    }
    private void bed(int x,int z,Block b){
        var cover=s.face(b,Direction.NORTH);
        s.put(x,7,z,cover.setValue(BED_PART,BedPart.HEAD));
        s.put(x,7,z+1,cover.setValue(BED_PART,BedPart.FOOT));
    }
    /** A crosswise roof. At low pitch the slabs and full courses alternate. */
    private void roofAcross(int x1,int x2,int z,int r,int y){
        for(int i=-r;i<=r;i++){
            int v=z+i,d=r-abs(i),h=y+(shallow?d/2:d);
            if(i==0)s.box(x1,h,v,x2,h,v,shallow&&d%2==0?roof.slab():roof.full());
            else s.box(x1,h,v,x2,h,v,s.tile(roof.stairs(),i>0?Direction.NORTH:Direction.SOUTH,
                    !shallow?RoofTile.Profile.PITCH:d%2==0?RoofTile.Profile.LOW:RoofTile.Profile.HIGH));
            if(h>y)s.box(x1,h-1,v,x2,h-1,v,mat.planks);
            if(region==Tradition.MAPLE&&abs(i)==r){
                s.put(x1,h+1,v,roof.slab());s.put(x2,h+1,v,roof.slab());
            }
        }
    }

    // A high, broad coaching inn. The gallery cantilevers over the porch.
    // The central stair climbs straight away from the door to four rooms.
    private void inn(){
        deck(-8,-12,8,1,1,mat.planks);
        deck(-7,2,7,4,1,mat.planks);
        for(int side:SIDES){
            int x=8*side;
            s.box(x,2,-12,x,10,1,mat.wall);
            for(int z=-12;z<=0;z+=4){
                s.column(x,z,2,11,mat.log);
                for(int y:new int[]{3,8})for(int i=1;i<=2;i++)
                    for(int j=y;j<=y+1;j++)s.rail(x,j,z+i,mat.glass,false);
            }
            s.column(7*side,4,2,6,mat.log);
            s.column(3*side,4,2,6,mat.log);
            brace(2*side,5,4,side<0?Direction.WEST:Direction.EAST);
            for(int h:new int[]{6,11})purlin(x,h,-12,2);
        }
        for(int z:new int[]{-12,1,2}){
            boolean upper=z!=1;
            for(int y=z==2?7:2;y<=(upper?10:5);y+=5){
                s.box(-8,y,z,8,y+3,z,mat.wall);
                for(int x:new int[]{-8,-6,-2,2,6,8})s.column(x,z,y,y+3,mat.log);
                for(int side:SIDES)for(int i=3;i<=5;i++)for(int j=1;j<=2;j++)
                    s.rail(side*i,y+j,z,mat.glass,true);
                if(z!=-12){
                    s.box(-1,y,z,1,y+2,z,AIR);
                    for(int side:SIDES)brace(side,y+2,z,side<0?Direction.WEST:Direction.EAST);
                }else s.column(0,z,y+1,y+2,glass);
                beam(-8,y+4,z,8);
            }
        }
        s.box(-8,6,-12,8,6,3,mat.planks);
        beam(-7,6,4,7);
        s.box(-8,11,-12,8,11,2,mat.planks);
        for(int x:new int[]{-7,-3,3,7})purlin(x,6,-12,4);
        for(int x=-7;x<=7;x++){
            if(abs(x)==3||abs(x)==7)s.put(x,7,4,mat.log);
            else s.rail(x,7,4,SPRUCE_FENCE,true);
        }
        for(int side:SIDES){
            s.hang(side*3,5,3);
            s.put(side*7,8,4,LANTERN);
            s.box(side*3,7,-11,side*3,10,1,mat.planks);
            s.box(side*4,7,-5,side*7,10,-5,mat.planks);
            for(int z:new int[]{-8,-1}){
                s.cut(3*side,z,7,9);
                s.column(3*side,z-1,7,10,mat.log);
                s.put(4*side,7,z-2,BARREL);
                taper(4*side,8,z-2,2);
                bed(6*side,z-2,side<0?CYAN_BED:RED_BED);
                s.stair(6*side,7,z+1,mat.stairs,side<0?Direction.WEST:Direction.EAST);
            }
        }
        // The galleries on both sides continue past the stairwell.
        for(int i=0;i<5;i++){
            int z=-2-i;
            if(i<4)s.put(0,6,z,AIR);
            s.box(-1,1,z,1,1+i,z,mat.planks);
            s.stair(0,2+i,z,mat.stairs,Direction.NORTH);
            for(int x:SIDES){
                s.column(x,z,2+i,6,mat.planks);
                s.rail(x,7,z,SPRUCE_FENCE,false);
            }
        }
        s.rail(0,7,-1,SPRUCE_FENCE,true);
        for(int z=-4;z>=-9;z-=5){
            s.put(0,10,z,CHAIN);s.hang(0,9,z);
        }
        // Hot meal, ale counter, side benches and travellers' provisions.
        for(int z=-2;z>=-6;z--){
            s.put(-5,2,z,mat.planks);
            s.stair(-6,2,z,mat.stairs,Direction.WEST);
            s.stair(-4,2,z,mat.stairs,Direction.EAST);
            s.put(4,2,z,mat.planks);
        }
        taper(-5,3,-5,3);s.put(-5,3,-2,CAKE);
        s.put(4,3,-6,LANTERN);s.put(4,3,-3,FLOWER_POT);
        s.box(7,2,-7,7,3,-5,BOOKSHELF);
        s.box(6,2,-4,7,2,-3,BARREL);
        s.put(6,2,-1,CRAFTING_TABLE);
        s.box(-7,2,-11,-3,5,-11,stone);
        s.box(-6,2,-10,-4,4,-10,stone);
        s.put(-5,2,-10,s.face(SMOKER,Direction.SOUTH));
        s.put(-5,3,-10,IRON_BARS);
        beam(-7,5,-10,-3);
        s.box(3,2,-11,6,2,-10,HAY_BLOCK);
        s.put(3,3,-10,LANTERN);
        for(int side:SIDES){
            s.hang(3*side,5,-4);
            s.hang(3*side,5,-9);
        }
        innRoof();
        stable();
        shelter();
    }
    private void innRoof(){
        // Southern houses cool through a ventilated square wind tower.
        if(region==Tradition.SAND){
            s.box(-9,12,-13,9,12,4,SMOOTH_SANDSTONE);
            for(int side:SIDES){
                s.box(side*9,13,-13,side*9,13,4,stone);
                s.box(-8,13,side<0?-13:4,8,13,side<0?-13:4,stone);
                for(int x=-8;x<=8;x+=4)s.put(x,14,side<0?-13:4,CHISELED_SANDSTONE);
            }
            for(int i=-2;i<=2;i++)for(int j=-2;j<=2;j++){
                if(max(abs(i),abs(j))==2)s.column(i+5,j-2,13,abs(i*j)==4?19:15,mat.wall);
                s.put(i+5,20,j-2,mat.trim);
                s.put(i+5,21,j-2,roof.slab());
            }
            for(int k:new int[]{-2,0,2})s.column(5+k,0,16,19,stone);
        }else{
            roofAcross(-9,9,-4,9,12);
            for(int k=-7;k<=7;k++){
                int h=12+(shallow?(9-abs(k))/2:9-abs(k));
                for(int side:SIDES){
                    int x=side*8,z=k-4;
                    s.column(x,z,12,h-1,k%3==0?mat.log:mat.wall);
                    if(abs(k)==1)s.column(x,z,13,h-2,glass);
                }
            }
            // Projecting attic lights break up the long eave.
            for(int centre:new int[]{-4,4})for(int i=-2;i<=2;i++){
                int x=centre+i,h=15-abs(i);
                s.box(x,12,1,x,h,4,abs(i)==2?mat.log:mat.wall);
                s.box(x,h,1,x,h,5,mat.planks);
                s.box(x,h+1,1,x,h+1,5,i==0?roof.full().defaultBlockState():
                        s.face(roof.stairs(),i<0?Direction.EAST:Direction.WEST));
                if(abs(i)<=1)s.rail(x,13,4,mat.glass,true);
                if(i==0)s.put(x,14,4,glass);
            }
        }
        int top=region==Tradition.IRON?24:shallow?18:21;
        s.column(-5,-11,5,top,stone);
        s.put(-5,top+1,-11,mat.trim);
        s.put(-5,top+2,-11,STONE_BRICK_SLAB);
        // A painted lozenge on a bracket identifies the inn from the fork.
        purlin(6,10,2,8);
        s.column(6,7,8,9,CHAIN);
        s.column(6,8,8,9,CHAIN);
        for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++)
            s.put(6+i,7+j,8,abs(i)+abs(j)==1?cloth:i==0?YELLOW_WOOL:mat.log);
        s.hang(6,5,8);
    }
    private void stable(){
        int h=s.ground(9,8);
        deck(4,7,13,10,h,PACKED_MUD);
        for(int x:new int[]{4,9,13}){
            s.column(x,7,h+1,h+2,mat.log);
            if(x!=9)s.put(x,h+3,7,LANTERN);
        }
        beam(4,h+2,7,13);
        for(int x=5;x<=8;x++)trough(x,h+1,8);
        s.box(10,h+1,8,12,h+1,9,HAY_BLOCK);
        s.put(12,h+2,8,HAY_BLOCK);
        s.put(13,h+1,10,BARREL);
        s.put(10,h+1,10,COMPOSTER);
    }
    private void shelter(){
        int h=s.ground(-9,8);
        deck(-13,6,-5,11,h,mat.planks);
        for(int x:new int[]{-13,-5}){
            for(int z:new int[]{6,11})s.column(x,z,h+1,h+4,mat.log);
            purlin(x,h+4,6,11);
        }
        beam(-13,h+4,6,-5);beam(-13,h+4,11,-5);
        roofAcross(-14,-4,9,4,h+5);
        s.box(-13,h+1,7,-13,h+2,10,mat.planks);
        s.box(-12,h+1,6,-6,h+1,6,s.face(mat.stairs,Direction.NORTH));
        s.box(-11,h+1,8,-9,h+1,8,mat.planks);
        s.put(-11,h+2,8,POTTED_FERN);
        s.hang(-7,h+3,11);
        s.put(-12,h+1,10,BARREL);
    }
    // A tall nave with an inset chancel. The two aisles of pews leave the
    // rose window visible all the way from the last turn of the footpath.
    private void chapel(){
        deck(-5,-9,5,3,1,stone);
        deck(-3,-13,3,-10,1,stone);
        deck(-3,4,3,4,1,stone);
        for(int side:SIDES){
            int x=side*5;
            s.box(x,2,-9,x,9,3,mat.wall);
            for(int z=-9;z<=3;z+=4){
                s.column(x,z,2,10,stone);
                int u=6*side;
                s.floor(u,1,z,stone);
                s.column(u,z,2,6,stone);
                s.stair(u,7,z,STONE_BRICK_STAIRS,side>0?Direction.WEST:Direction.EAST);
                if(z==3)continue;
                for(int i=-1;i<=1;i++)for(int y=4;y<=8-abs(i);y++){
                    int ring=abs(i)+abs(y-6);
                    s.put(x,y,z+2+i,ring==0?HONEYCOMB_BLOCK:ring==1?glass:YELLOW_STAINED_GLASS);
                }
                s.column(side*4,z,2,8,mat.log);
                brace(side*3,8,z,side>0?Direction.EAST:Direction.WEST);
                beam(-4,9,z,4);
                if(z!= -9){
                    s.column(side*3,z,6,8,CHAIN);
                    s.hang(side*3,5,z);
                }
            }
            s.box(side*3,2,-13,side*3,9,-10,mat.wall);
            s.box(side*3,2,-9,side*5,10,-9,stone);
            s.column(side*3,-11,4,7,glass);
            // Pew backs face the road. Kneelers are low wooden slabs.
            for(int z=-5;z<=1;z+=3)for(int i=2;i<=3;i++){
                s.stair(i*side,2,z,mat.stairs,Direction.SOUTH);
                s.put(i*side,2,z-1,mat.slab);
            }
        }
        for(int x=-5;x<=5;x++){
            int h=15-abs(x);
            s.column(x,3,2,h,abs(x)==3?stone:mat.wall);
            if(abs(x)<=1)s.cut(x,3,2,5-abs(x));
            if(abs(x)==2)s.column(x,3,2,5,stone);
            s.column(x,-9,9,h,stone);
            if(abs(x)<=3)s.column(x,-13,2,11-abs(x),stone);
        }
        for(int x=-6;x<=6;x++){
            int y=16-abs(x);
            s.box(x,y-1,-10,x,y-1,4,mat.planks);
            s.box(x,y,-10,x,y,4,x==0?roof.full().defaultBlockState():
                    s.face(roof.stairs(),x>0?Direction.WEST:Direction.EAST));
            if(abs(x)<=4){
                int h=13-abs(x);
                s.box(x,h-1,-14,x,h-1,-10,mat.planks);
                s.box(x,h,-14,x,h,-10,x==0?roof.full().defaultBlockState():
                        s.face(roof.stairs(),x>0?Direction.WEST:Direction.EAST));
            }
        }
        for(int z:new int[]{3,-13}){
            int mid=z==3?9:6;
            for(int x=-3;x<=3;x++)for(int k=-3;k<=3;k++){
                int r=x*x+k*k;
                if(r>10)continue;
                Block in=r>=8?mat.trim:r==0?YELLOW_STAINED_GLASS:
                        x==0||k==0?glass:r==2?LIGHT_BLUE_STAINED_GLASS:ORANGE_STAINED_GLASS;
                s.put(x,mid+k,z,in);
            }
        }
        // Deep front arch, four lit taper stands and carved stone mensa.
        for(int u:SIDES){
            s.column(u*2,4,2,5,stone);
            brace(u,5,4,u<0?Direction.WEST:Direction.EAST);
            s.put(u*2,3,5,s.face(WALL_TORCH,Direction.SOUTH));
            for(int z:new int[]{-11,-8}){
                s.column(u*2,z,2,3,z==-11?mat.trim:stone);
                taper(u*2,4,z,z==-11?4:2);
            }
        }
        beam(-2,6,4,2);s.put(0,7,4,STONE_BRICK_SLAB);
        for(int z=-9;z<=2;z++)
            s.put(0,2,z,region==Tradition.RED||region==Tradition.MAPLE?RED_CARPET:BLUE_CARPET);
        s.box(-1,2,-11,1,2,-11,stone);
        s.box(-1,3,-11,1,3,-11,SMOOTH_STONE_SLAB);
        s.put(0,2,-10,s.face(LECTERN,Direction.SOUTH));
        belfry();
        herbGarden();
    }
    private void belfry(){
        int x=-8,z=1;
        deck(x-2,z-2,x+2,z+2,1,stone);
        for(int i=-2;i<=2;i++)for(int j=-2;j<=2;j++){
            int u=x+i,v=z+j,d=max(abs(i),abs(j));
            if(d==2){
                s.column(u,v,2,abs(i*j)==4?16:11,abs(i*j)==4?stone:mat.wall);
                if(i*j==0){
                    s.column(u,v,5,8,glass);
                    s.put(u,13,v,mat.log);
                }
            }
            s.put(u,12,v,stone);
            s.put(u,17,v,mat.trim);
        }
        for(int sign:SIDES){
            s.box(x-3,11,z+sign*3,x+3,11,z+sign*3,STONE_BRICK_SLAB);
            s.box(x+sign*3,11,z-2,x+sign*3,11,z+2,STONE_BRICK_SLAB);
            beam(x-2,16,z+2*sign,x+2);
            purlin(x+sign*2,16,z-2,z+2);
        }
        beam(x-2,15,z,x+2);
        s.put(x,14,z,s.face(BELL,Direction.SOUTH).setValue(BELL_ATTACHMENT,BellAttachType.CEILING));
        for(int i=-3;i<=3;i++)for(int j=-3;j<=3;j++){
            int r=max(abs(i),abs(j));
            int h=shallow?21-r:24-r*2;
            s.column(x+i,z+j,18,h,roof.full());
            if(r>0)s.put(x+i,h+1,z+j,roof.slab());
        }
        int peak=shallow?21:24;
        s.column(x,z,peak+1,peak+2,mat.log);
        beam(x-1,peak+2,z,x+1);
        s.put(x,peak+3,z,mat.log);
    }
    private void herbGarden(){
        int h=s.ground(11,-1);
        // The long beds flank a lane, each with its own edging and crop.
        for(int z=-8;z<=5;z++){
            int y=h+floorDiv((z+2)*(s.ground(11,5)-h),7);
            for(int x=8;x<=14;x++){
                if(!s.owns(x,z))continue;
                boolean edge=x==8||x==14||z==-8||z==5;
                if(x==11||z==-1){
                    s.floor(x,y,z,s.earth(x,z));
                    continue;
                }
                if(edge){
                    s.floor(x,y,z,stone);
                    s.put(x,y+1,z,STONE_BRICK_SLAB);
                    continue;
                }
                s.floor(x,y,z,ROOTED_DIRT);
                int k=s.roll(x,3,z,9);
                Block herb=x<11?(z<0?FERN:OXEYE_DAISY):(z<0?ALLIUM:CORNFLOWER);
                s.put(x,y+1,z,k==0?AZURE_BLUET:k<3?GRASS:herb);
            }
        }
        int y=s.ground(11,5);
        deck(9,6,13,8,y,mat.planks);
        for(int i:new int[]{9,13}){
            s.column(i,6,y+1,y+4,mat.log);
            s.column(i,8,y+1,y+4,mat.log);
        }
        s.box(8,y+5,5,14,y+5,9,mat.slab);
        s.box(9,y+5,6,13,y+5,8,mat.planks);
        s.put(10,y+1,7,BARREL);
        s.put(10,y+2,7,POTTED_LILY_OF_THE_VALLEY);
        s.put(12,y+1,7,CRAFTING_TABLE);
        s.put(12,y+2,7,BREWING_STAND);
        trough(13,y+1,7);
        s.hang(11,y+4,6);
    }

    // A saw hall under a raised, louvred ridge. Logs enter by the jib,
    // pass the saw bench and dry under the lower side roof.
    private void mill(){
        deck(-6,-11,6,4,0,mat.planks);
        for(int side:SIDES){
            int x=side*6;
            s.box(x,1,-11,x,2,-6,mat.planks);
            for(int z=-11;z<=4;z+=5){
                s.column(x,z,1,6,mat.log);
                s.put(x,1,z,stone);
                brace(x-side,5,z,side>0?Direction.EAST:Direction.WEST);
                beam(-6,6,z,6);
                s.column(2*side,z,7,11,mat.log);
                beam(-2,11,z,2);
                if(z!=-11)s.hang(2*side,5,z);
            }
            purlin(x,6,-11,4);
            for(int i=3;i<=7;i++){
                int y=7+(7-i)/2;
                if(y>7)purlin(i*side,y-1,-12,5);
                s.box(i*side,y,-12,i*side,y,5,(i&1)==0?roof.full():roof.slab());
            }
            for(int z=-11;z<=4;z++){
                s.put(2*side,9,z,mat.log);
                if((z+11)%5!=0)s.rail(2*side,10,z,SPRUCE_FENCE,false);
            }
        }
        for(int i=-3;i<=3;i++){
            int h=14-abs(i);
            s.box(i,h-1,-12,i,h-1,5,mat.planks);
            s.box(i,h,-12,i,h,5,i==0?roof.full().defaultBlockState():
                    s.face(roof.stairs(),i>0?Direction.WEST:Direction.EAST));
        }
        for(int z:new int[]{-11,4}){
            for(int x=-2;x<=2;x++)s.column(x,z,11,13-abs(x),mat.log);
            if(region==Tradition.FROST||region==Tradition.IRON)
                s.box(-6,7,z,6,8,z,mat.planks);
            else beam(-3,8,z,3);
        }
        s.box(-6,1,-11,6,5,-11,mat.planks);
        for(int x=-5;x<=5;x++){
            s.put(x,1,-11,stone);
            if(abs(x)%3==1)s.column(x,-11,3,4,glass);
        }
        // Bench on trestles, hanging saw and a sharpening stone.
        for(int z:new int[]{-7,-3,1}){
            beam(-4,1,z,-2);
            s.put(-3,2,z,mat.planks);
        }
        purlin(-3,2,-8,2);
        s.put(-3,3,-6,s.face(STONECUTTER,Direction.SOUTH));
        for(int x:new int[]{-4,-2})s.column(x,-6,1,5,mat.log);
        s.column(-3,-6,4,5,IRON_BARS);
        s.put(-5,1,-9,CRAFTING_TABLE);s.put(-4,1,-9,BARREL);
        s.put(-5,2,-9,LANTERN);
        s.put(-2,1,-10,s.face(GRINDSTONE,Direction.SOUTH));
        for(int z=-9;z<=-5;z++)s.put(5,1,z,mat.planks);
        s.put(5,2,-9,s.face(STONECUTTER,Direction.WEST));
        s.put(5,2,-7,LANTERN);
        for(int z=-4;z<=3;z+=7)beam(1,6,z,5);
        for(int z:new int[]{-4,3})s.column(3,z,4,5,CHAIN);
        purlin(3,3,-5,4);
        for(int i:new int[]{-3,2}){
            beam(2,1,i,4);
            s.put(3,2,i,mat.log);
        }
        s.box(2,1,-10,4,2,-9,mat.planks);
        s.put(3,3,-9,BARREL);
        dryingRack();
        hoist();
    }
    private void dryingRack(){
        int h=s.ground(11,-2);
        deck(8,-9,14,3,h,COARSE_DIRT);
        for(int z=-9;z<=3;z+=6){
            for(int x:new int[]{8,14}){
                s.column(x,z,h+1,x==8?h+7:h+4,mat.log);
                s.put(x,h+1,z,stone);
            }
            beam(8,h+4,z,14);
            for(int y=1;y<=3;y++)beam(9,h+y,z,13);
        }
        for(int x=8;x<=15;x++){
            int y=h+5+(15-x)/2;
            if(x<14)purlin(x,y-1,-10,4);
            s.box(x,y,-10,x,y,4,s.tile(roof.stairs(),Direction.WEST,
                    (x&1)==0?RoofTile.Profile.HIGH:RoofTile.Profile.LOW));
        }
        for(int z:new int[]{-6,0}){
            for(int x=9;x<=13;x++){
                int n=x==9||x==13?3:2+s.roll(x,1,z,2);
                s.box(x,h+1,z-2,x,h+n,z+2,s.aligned(mat.log,false));
            }
            s.box(9,h+4,z-1,13,h+4,z+1,mat.slab);
        }
        s.put(8,h+1,2,BARREL);s.put(8,h+2,2,LANTERN);
    }
    private void hoist(){
        int h=s.ground(-10,7);
        deck(-13,6,-6,10,h,COARSE_DIRT);
        deck(-14,2,-9,5,h,COARSE_DIRT);
        s.column(-11,7,h+1,h+13,mat.log);
        s.column(-10,7,h+1,h+11,mat.log);
        s.box(-12,h+1,6,-9,h+2,8,stone);
        beam(-14,h+10,7,-4);
        beam(-13,h+11,7,-5);
        for(int i=1;i<=4;i++){
            s.column(i-10,7,h+5+i,h+6+i,mat.log);
            // The upper stay is a timber truss. A diagonal line of vertical
            // chains leaves visible gaps and cuts through the carrying beam.
            if(i<=3){
                s.put(i-10,h+14-i,7,mat.log);
                s.put(i-10,h+15-i,7,s.face(mat.stairs,Direction.WEST));
            }
        }
        s.column(-11,7,h+12,h+14,mat.log);
        s.put(-10,h+14,7,mat.log);
        s.put(-11,h+15,7,roof.slab());
        s.box(-14,h+8,7,-13,h+9,7,stone);
        s.put(-5,h+10,7,STRIPPED_DARK_OAK_LOG);
        s.column(-5,7,h+5,h+9,CHAIN);
        purlin(-5,h+4,4,11);
        for(int z:new int[]{5,9})s.put(-5,h+4,z,mat.trim);
        // The cut ends face the track. Small stacks lie on sleepers.
        for(int z:new int[]{2,5})beam(-14,h+1,z,-9);
        for(int x=-14;x<=-9;x++){
            int height=x==-14||x==-9?2:3;
            s.box(x,h+2,2,x,h+height,5,s.aligned(mat.log,false));
        }
        s.put(-8,h+1,9,CRAFTING_TABLE);
        s.put(-8,h+2,9,LANTERN);
        s.put(-6,h+1,8,BARREL);
    }
}

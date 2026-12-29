package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import static cn.crownatlas.HouseFrame.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Grain terraces, roadside booths and planted yards are independent of
 * neighbouring chunks. The unobstructed width of both main roads is 11m. */
final class HouseGardens {
    private HouseGardens(){}
    static void paint(HouseFrame m){
        alleys(m);
        street(m);
        // The first public square has the well and bread awning. In larger
        // towns the eastern and western approaches have their own booths.
        booth(m,-10,37,m.face(-1),0);
        if(m.kind!=0)booth(m,11,37,m.face(-1),m.coast?3:1);
        well(m,10,-37,m.front);
        if(m.kind!=0)booth(m,-11,-37,m.front,2);
        if(m.city||m.coast){
            booth(m,-37,11,m.side,3);
            booth(m,37,-11,m.edge(-1),1);
        }
        if(m.city){
            booth(m,37,11,m.edge(-1),0);
            well(m,-37,-11,m.side);
        }
        for(int i:HouseHall.BOTH){
            lamp(m,i*7,29,m.edge(-i));
            lamp(m,i*7,-29,m.edge(-i));
            lamp(m,i*56,i*7,m.face(-i));
            lamp(m,i*27,-i*7,m.face(i));
            lamp(m,-i*7,i*56,m.edge(i));
            // On the coast the eastern bank is given over to drying yards.
            // On the hills the outlying yards contain a hayloft instead.
            for(int j:HouseHall.BOTH){
                if(!m.city){
                    field(m,14*i,73*j,m.face(-j),j==1?0:1);
                    if(i>0||!m.mountain)field(m,26*i,73*j,m.face(-j),j==1?0:2);
                    if(!m.coast||i<0){
                        field(m,73*i,15*j,m.edge(-i),i<0?1:3);
                        if(i<0&&!m.mountain)field(m,73*i,27*j,m.edge(-i),0);
                    }else yard(m,73*i,16*j,m.edge(-i),true);
                }
                if(i*j>0)field(m,43*i,72*j,m.face(-j),m.city?2:0);
                else yard(m,72*i,43*j,m.edge(-i),m.coast);
                if(m.mountain&&i>0)yard(m,47,47*j,m.face(-j),false);
                tree(m,29*i,39*j,2);
                tree(m,40*i,29*j,2);
                tree(m,58*i,10*j,2);
                tree(m,10*i,58*j,2);
                if(m.dice(i,j,3)>0)tree(m,29*i,28*j,2);
                tree(m,55*i,65*j,3);
                tree(m,53*i,70*j,3);
                tree(m,67*i,55*j,3);
                tree(m,39*i,57*j,2);
                if(i*j>0)tree(m,69*i,42*j,3);
                else tree(m,43*i,70*j,3);
                tree(m,35*i,82*j,3);
                tree(m,81*i,35*j,3);
                if(!m.city){
                    tree(m,84*i,14*j,3);
                    tree(m,20*i,85*j,3);
                }
            }
        }
    }
    private static void alleys(HouseFrame m){
        for(int x=m.p.x0;x<m.p.x0+16;x++)for(int z=m.p.z0;z<m.p.z0+16;z++){
            int u=(x-m.cx)*m.fz-(z-m.cz)*m.fx,v=(x-m.cx)*m.fx+(z-m.cz)*m.fz;
            int a=Math.abs(u),b=Math.abs(v);
            if(a<=5||b<=5||a*a+b*b>89*89||m.kind==4&&a>=62&&b>=62)continue;
            // The outside tracks turn into the field gates. Splay the wheel
            // ruts slightly on the turns instead of paving squared corners.
            int lane=Math.min(Math.abs(a-33-bend(v,u)),Math.abs(b-33-bend(u,-v)));
            if(a>66||b>66)lane+=Math.max(a,b)-66;
            int stop=m.kind==4?63:53;
            if(a<=stop)lane=Math.min(lane,Math.abs(b-61-(m.city?0:bend(u,v))));
            if(b<=stop)lane=Math.min(lane,Math.abs(a-61-(m.city?0:bend(-v,u))));
            int roll=m.dice(u,v,15);
            if(((a==6||b==6)&&roll<5)||lane==0||lane==1&&(m.city||roll<13)||lane==2&&roll<(m.city?9:4)||lane==3&&roll<1){
                int y=m.grade(u,v);
                Block surf=m.city?(roll<2?TUFF:roll<5?ANDESITE:COBBLESTONE):
                        roll<2?GRAVEL:roll<6||lane>1?COARSE_DIRT:lane==0&&roll>12?ROOTED_DIRT:PACKED_MUD;
                m.terrace(u,v,y,y,surf);
            }else if(lane>=3&&(a>=58||b>=58||a<=8||b<=8||a%28<4||b%28<4)){
                int herb=m.dice(u+31,v,80);
                if(herb>20)continue;
                Block cover=herb==0?DANDELION:herb==1?POPPY:herb==2?CORNFLOWER:
                        herb==3?AZURE_BLUET:m.mountain?FERN:GRASS;
                m.put(u,m.grade(u,v)+1,v,cover);
            }
        }
    }
    /** Bends bow around gardens but return to the centre at each gate. */
    private static int bend(int along,int transverse){
        int t=Math.abs(along);
        int k=t<14?-1:Math.abs(t-26)<6?-(6-Math.abs(t-26))/3:
                Math.abs(t-39)<5?(5-Math.abs(t-39))/3:Math.abs(t-54)<5?1:0;
        return along*transverse<0?k:-k;
    }
    private static void street(HouseFrame m){
        tree(m,-8,42,2);tree(m,9,43,3);
        tree(m,-8,26,2);tree(m,10,28,3);
        tree(m,8,11,2);tree(m,-9,9,3);
        tree(m,-9,-24,3);tree(m,8,-8,2);
        tree(m,8,-43,2);tree(m,-9,-53,3);
        tree(m,41,8,2);tree(m,-43,-8,2);
        tree(m,54,-9,3);tree(m,-54,8,2);
        tree(m,24,-8,2);tree(m,15,8,2);
        tree(m,-27,8,2);tree(m,-37,-18,3);
        // Keep a clear path through every building's approach. Short
        // sections of clipped hedge alternate with the uncut verges.
        for(int i:HouseHall.BOTH){
            hedge(m,7*i,23,5,m.front);
            hedge(m,7*i,51,4,m.front);
            hedge(m,8*i,-27,6,m.front);
            hedge(m,7*i,-14,5,m.front);
            hedge(m,8*i,-56,4,m.front);
            hedge(m,23,7*i,6,m.side);
            hedge(m,-16,7*i,5,m.side);
            hedge(m,51,8*i,4,m.side);
            hedge(m,-46,7*i,5,m.side);
        }
        cart(m,-8,13,m.face(-1),false);
        cart(m,7,-18,m.front,true);
        cart(m,42,-8,m.edge(-1),false);
        cart(m,-43,8,m.side,true);
    }
    private static void hedge(HouseFrame m,int x,int z,int size,Direction along){
        int dx=along.getStepX(),dz=along.getStepZ();
        int u=m.x(x,z),v=m.z(x,z);
        if(!m.p.intersects(u,v,u+dx*size,v+dz*size))return;
        for(int i=0;i<size;i++){
            int a=u+dx*i,b=v+dz*i;
            if(a<m.p.x0||a>=m.p.x0+16||b<m.p.z0||b>=m.p.z0+16)continue;
            int y=m.p.ground(a,b);
            int k=m.dice(a,b,11);
            if(k==0)m.p.set(a,y+1,b,DANDELION);
            else if(k==1)m.p.set(a,y+1,b,POPPY);
            else m.p.set(a,y+1,b,
                    (k>8?FLOWERING_AZALEA_LEAVES:k>4?OAK_LEAVES:AZALEA_LEAVES)
                            .defaultBlockState().setValue(BlockStateProperties.PERSISTENT,true));
        }
    }
    private static void cart(HouseFrame m,int x,int z,Direction face,boolean hay){
        if(!m.hit(x-3,z-3,x+3,z+3))return;
        HouseFrame f=place(m,x,z,face);
        base(f,1,2,COARSE_DIRT);
        f.railV(0,1,-1,1);
        for(int i:HouseHall.BOTH){
            f.put(i,1,-1,flap(DARK_OAK_TRAPDOOR,f.edge(i)));
            f.put(i,1,1,flap(DARK_OAK_TRAPDOOR,f.edge(i)));
            f.fill(i,2,-1,i,2,1,flap(SPRUCE_TRAPDOOR,f.edge(i)));
            f.put(i,1,2,link(SPRUCE_FENCE.defaultBlockState(),f.face(-1)));
        }
        f.put(0,2,-1,hay?HAY_BLOCK:BARREL);f.put(0,2,0,hay?HAY_BLOCK:PUMPKIN);
        f.put(0,2,1,hay?HAY_BLOCK:MELON);
        if(hay)f.put(0,3,0,HAY_BLOCK);
    }
    private static HouseFrame place(HouseFrame m,int x,int z,Direction facing){
        return new HouseFrame(m.p,m.x(x,z),m.z(x,z),facing,m.ground(x,z),m.kind,mix(m.seed,x,z));
    }
    private static void base(HouseFrame f,int a,int b,Block cover){
        for(int i=-a;i<=a;i++)for(int j=-b;j<=b;j++){
            if(f.local(i,j))f.terrace(i,j,0,f.grade(i,j),cover);
        }
    }
    private static void booth(HouseFrame m,int x,int z,Direction face,int use){
        if(!m.hit(x-3,z-3,x+3,z+3))return;
        HouseFrame f=place(m,x,z,face);
        base(f,3,1,COARSE_DIRT);
        Block accent=switch(use){case 0->RED_WOOL;case 1->YELLOW_WOOL;case 2->GREEN_WOOL;default->CYAN_WOOL;};
        for(int i:HouseHall.BOTH){
            f.fill(i*2,1,-1,i*2,3,-1,SPRUCE_FENCE);
            f.fill(i*2,1,1,i*2,3,1,SPRUCE_FENCE);
            f.railV(2*i,4,-1,1);
        }
        f.railU(-2,4,0,2);
        for(int i=-3;i<=3;i++){
            Block fabric=(i&1)==0?accent:WHITE_WOOL;
            f.fill(i,5,-1,i,5,1,fabric);
            f.put(i,4,2,fabric);
            f.put(i,4,-2,stair(SPRUCE_STAIRS,face,false));
        }
        f.fill(-1,1,1,1,1,1,STRIPPED_OAK_LOG);
        f.put(-1,1,-1,BARREL);f.put(1,1,-1,use==0?HAY_BLOCK:BARREL);
        f.put(-1,2,1,switch(use){case 0->CAKE;case 1->PUMPKIN;case 2->POTTED_FERN;default->WHITE_CARPET;});
        f.put(0,2,1,use==1?MELON:WHITE_CARPET);
        f.put(1,2,1,use==2?POTTED_DANDELION:FLOWER_POT);
        f.light(-1,3,0);
    }
    private static void well(HouseFrame m,int x,int z,Direction face){
        if(!m.hit(x-3,z-3,x+3,z+3))return;
        HouseFrame f=place(m,x,z,face);
        base(f,2,2,STONE_BRICKS);
        f.fill(-1,1,-1,1,1,1,MOSSY_STONE_BRICKS);
        f.put(0,0,0,WATER);f.put(0,1,0,AIR);
        for(int i:HouseHall.BOTH){
            f.upright(i,0,1,4);
            f.put(0,1,i,STONE_BRICK_SLAB);
            f.fill(-2,4,i,2,4,i,stair(f.stairs,f.face(-i),false));
        }
        f.railU(-2,4,0,2);
        f.fill(-2,5,0,2,5,0,f.slab);
        f.put(0,3,0,CHAIN);f.put(0,2,0,CHAIN);
        f.light(-2,3,0);
    }
    private static void lamp(HouseFrame m,int x,int z,Direction face){
        if(!m.hit(x-1,z-1,x+1,z+1))return;
        HouseFrame f=place(m,x,z,face);
        f.put(0,1,0,STONE_BRICKS);
        f.upright(0,0,2,4);
        f.railV(0,5,0,1);
        f.put(0,6,0,SPRUCE_SLAB);f.light(0,4,1);
    }
    private static void field(HouseFrame m,int x,int z,Direction face,int crop){
        if(!m.hit(x-12,z-12,x+12,z+12))return;
        HouseFrame f=place(m,x,z,face);
        int lane=Math.max(Math.abs(x),Math.abs(z))-61;
        gatePath(f,lane);
        // One stone-lined cistern keeps a whole nine-metre plot wet.
        // Its cover keeps the water contained, including across chunk edges.
        for(int i=-5;i<=5;i++)for(int j=-5;j<=5;j++){
            if(!f.local(i,j))continue;
            int ground=f.grade(i,j);
            if(Math.abs(i)==5||Math.abs(j)==5){
                f.terrace(i,j,0,ground,(i+j)%3==0?COARSE_DIRT:DIRT);
                if(i==0&&j==5)f.put(i,1,j,OAK_FENCE_GATE.defaultBlockState()
                        .setValue(BlockStateProperties.HORIZONTAL_FACING,face));
                else if(Math.abs(i)==5&&Math.abs(j)==5)f.put(i,1,j,SPRUCE_LOG);
                else if(crop!=1||j==5||Math.abs(i)==5)
                    f.put(i,1,j,rail(OAK_FENCE,Math.abs(i)==5?face:f.side));
                continue;
            }
            f.terrace(i,j,0,ground,DIRT);
            if(i==0&&j==0){
                f.put(0,0,0,top(STONE_BRICK_SLAB).setValue(BlockStateProperties.WATERLOGGED,true));
                continue;
            }
            f.put(i,0,j,FARMLAND.defaultBlockState().setValue(BlockStateProperties.MOISTURE,7));
            int n=f.dice(i,j,17)==0?4:Math.floorMod(i+f.seed,4)==2?6:7;
            Block plant=switch(crop){case 1->CARROTS;case 2->POTATOES;case 3->BEETROOTS;default->WHEAT;};
            f.put(i,1,j,crop==3?plant.defaultBlockState().setValue(BlockStateProperties.AGE_3,n==7?3:2):
                    plant.defaultBlockState().setValue(BlockStateProperties.AGE_7,n));
        }
        if(crop==0){
            f.upright(-5,-5,2,3);f.railU(-6,3,-5,-4);
            f.put(-5,4,-5,CARVED_PUMPKIN.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,face));
            f.put(-5,5,-5,OAK_SLAB);
        }
        // The strip beside the gate is worked as a threshing floor or
        // left as a bank of field flowers, depending on the crop.
        for(int i=-5;i<=5;i++)for(int j=6;j<=8;j++){
            if(Math.abs(i)<2||!f.local(i,j))continue;
            int n=f.dice(i+59,j,18),y=f.grade(i,j);
            if(i<0&&crop==0&&j<8){
                f.terrace(i,j,0,y,n<5?COARSE_DIRT:PACKED_MUD);
                if(i<=-4||j==6)f.put(i,1,j,HAY_BLOCK);
                if(i==-5&&j==6)f.put(i,2,j,HAY_BLOCK);
            }else if(n<9)f.put(i,y+1,j,n==0?CORNFLOWER:n==1?POPPY:n==2?OXEYE_DAISY:GRASS);
        }
    }
    private static void gatePath(HouseFrame f,int lane){
        for(int k=6;k<=lane;k++)for(int i=-1;i<=1;i++){
            if(!f.local(i,k))continue;
            int y=f.grade(i,k);
            f.terrace(i,k,k==6?0:y,y,COARSE_DIRT);
        }
    }
    private static void yard(HouseFrame m,int x,int z,Direction face,boolean drying){
        if(!m.hit(x-14,z-14,x+14,z+14))return;
        var f=place(m,x,z,face);
        base(f,6,5,COARSE_DIRT);
        gatePath(f,Math.max(Math.abs(x),Math.abs(z))-(Math.abs(x)==47?33:61));
        for(int i:HouseHall.BOTH){
            f.fill(i*6,1,-4,i*6,1,4,rail(SPRUCE_FENCE,face));
            f.fill(i*2,1,5,i*5,1,5,rail(SPRUCE_FENCE,f.side));
            f.put(i*2,1,5,f.post);f.put(i*6,1,5,f.post);f.put(i*6,1,-5,f.post);
            for(int j:new int[]{-4,0})f.upright(i*4,j,1,4);
        }
        f.fill(-5,1,-5,5,1,-5,rail(SPRUCE_FENCE,f.side));
        f.railU(-4,4,-4,4);f.railU(-4,4,0,4);
        f.fill(-5,5,-4,5,5,0,SPRUCE_PLANKS);
        for(int i:HouseHall.BOTH)f.fill(-5,5,-2+i*3,5,5,-2+i*3,stair(f.stairs,f.face(-i),false));
        f.fill(-5,6,-3,5,6,-1,SPRUCE_SLAB);
        f.light(3,3,0);
        if(drying){
            for(int i=-3;i<=3;i+=3){
                f.upright(i,3,1,3);
                f.railV(i,3,-1,3);
                f.put(i,1,-2,BARREL);
            }
            f.railU(-3,3,3,3);
            for(int i:HouseHall.BOTH){
                f.put(i,2,3,WHITE_WOOL);f.put(i*2,2,3,LIGHT_GRAY_WOOL);
            }
        }else{
            f.fill(-3,1,-4,-1,2,-2,HAY_BLOCK);
            f.fill(-3,3,-4,-2,3,-3,HAY_BLOCK);
            f.fill(2,1,-4,4,2,-2,axis(SPRUCE_LOG,f.front));
            f.fill(2,3,-4,3,3,-2,axis(SPRUCE_LOG,f.front));
            f.put(-5,1,3,CAULDRON);
        }
    }
    private static void tree(HouseFrame m,int x,int z,int r){
        if(!m.hit(x-r,z-r,x+r,z+r))return;
        int y=m.ground(x,z),h=6+m.dice(x,z,4);
        boolean pine=m.mountain||!m.coast&&m.dice(x+7,z,7)==0;
        boolean birch=!pine&&m.dice(x,z-5,5)==0;
        Block log=pine?SPRUCE_LOG:birch?BIRCH_LOG:OAK_LOG;
        BlockState leaves=(pine?SPRUCE_LEAVES:birch?BIRCH_LEAVES:OAK_LEAVES)
                .defaultBlockState().setValue(BlockStateProperties.PERSISTENT,true);
        if(pine)h+=3;
        for(int k=pine?-6:-3;k<=2;k++){
            int radius=pine?Math.min(r,Math.max(0,(3-k)/2-(k%2==0?0:1))):
                    Math.max(1,r-(k==-3||k==1?1:k==2?2:0));
            if(k==2&&pine)radius=0;
            for(int i=-radius;i<=radius;i++)for(int j=-radius;j<=radius;j++){
                int d=i*i+j*j;
                if(d>radius*radius+1||d>radius*radius&&m.dice(x+i,z+j+k,3)==0)continue;
                m.put(x+i,y+h+k,z+j,leaves);
            }
        }
        m.fill(x,y+1,z,x,y+h,z,log);
        if(!pine){
            int branch=m.dice(x,z+2,2)==0?1:-1;
            m.put(x+branch,y+h-3,z,axis(log,m.side));
            m.put(x+branch,y+h-2,z,log);
            m.put(x,y+h-2,z-branch,axis(log,m.front));
        }
    }
}

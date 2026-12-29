package cn.crownatlas;

import cn.crownatlas.SettlementPlan.Plot;
import cn.crownatlas.SettlementPlan.Use;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import static cn.crownatlas.HouseFrame.*;
import static cn.crownatlas.HouseHall.BOTH;
import static net.minecraft.world.level.block.Blocks.*;
import static java.lang.Math.*;

/**
 * One inhabited address in a two- to five-family terrace. U runs along the
 * street, V out through the front door. A single owner draws each party wall.
 * All other pieces stop one block before it, even if drawing in a new chunk.
 */
final class HouseRow {
    final HouseFrame f;
    final CityStreets.Row row;
    final Plot plot;
    final int half,b,back,top,attic,variant,left;
    final boolean first,last,wicket,shop,poor;
    final Block base,wall,post;
    final HousePalette.Cover roof;
    static void paint(HouseFrame f,Plot p,CityStreets.Row row,CityStreets streets){
        if(f.hit(-p.a()-2,-p.b()-2,p.a()+2,p.b()+p.approach()))new HouseRow(f,p,row,streets);
    }
    private HouseRow(HouseFrame f,Plot p,CityStreets.Row r,CityStreets streets){
        this.f=f;plot=p;row=r;
        half=p.a()+2;b=p.b();back=b-(b>=7?10:9);top=p.floors()*5;
        first=r.index()==0;last=r.index()+1==r.count();variant=f.dice(25,8,6);
        shop=p.use()!=Use.HOME;poor=f.ward==CityPlan.Ward.LOW;
        int rear=-b-3;
        wicket=streets.street(f.x(0,rear)-streets.city.t.x(),f.z(0,rear)-streets.city.t.z())!=0;
        // One level ridge, but separate entrance heights. Read the immutable
        // terrain at each sill instead of sampling blocks in another chunk.
        int rise=0,neighbour=0;
        for(int i=0;i<r.count();i++)if(i!=r.index()){
            int dy=f.grade((i-r.index())*half*2,b+1);
            if(i==r.index()-1)neighbour=dy;
            rise=max(rise,dy);
        }
        left=neighbour;attic=top+rise;
        base=switch(f.tradition){
            case RED->variant%3==0?STONE_BRICKS:BRICKS;
            case MAPLE->MUD_BRICKS;
            case SAND->CUT_SANDSTONE;
            case BAY,FIR->POLISHED_DIORITE;
            case FROST->COBBLED_DEEPSLATE;
            case IRON->DEEPSLATE_BRICKS;
            default->COBBLESTONE;
        };
        post=switch(f.tradition){
            case SAND->CHISELED_SANDSTONE;
            case BAY,FIR->poor?f.beams:QUARTZ_PILLAR;
            case IRON->POLISHED_BLACKSTONE_BRICKS;
            case RED->poor||variant==3?f.beams:variant==0?POLISHED_DIORITE:BRICKS;
            default->f.beams;
        };
        wall=poor?f.infill:switch(f.tradition){
            case FROST->STRIPPED_SPRUCE_WOOD;
            case RIVER->f.wood;
            case MAPLE->variant%3==0?WHITE_TERRACOTTA:SMOOTH_SANDSTONE;
            default->f.infill;
        };
        roof=HousePalette.of(f.tradition).cover(r.seed()%4);
        foundations();
        for(int y=0;y<top;y+=5)storey(y);
        if(attic>top)for(int v:new int[]{back,b}){
            f.fill(1-half,top+1,v,half-1,attic,v,wall);
            for(int s:BOTH)f.upright(s*(half-1),v,top+1,attic);
        }
        party(-1);
        if(last)party(1);
        for(int y=0;y+5<top;y+=5)steps(y);
        rooms();
        HouseRowRoof.paint(this);
        HouseRowCourt.paint(this);
    }
    private void foundations(){
        for(int u=1-half;u<half;u++){
            for(int v=back;v<=b;v++){
                if(!f.local(u,v))continue;
                f.terrace(u,v,0,f.grade(u,v),v==back||v==b?base:f.wood);
            }
        }
        // A stoop with a distinct threshold at the address in the directory.
        // Beyond the porch the lane belongs to the street painter.
        for(int j=1;j<=2;j++){
            int v=b+j,reach=half-1;
            for(int u=-reach;u<=reach;u++){
                if(!f.local(u,v))continue;
                f.terrace(u,v,0,f.grade(u,v),j==1?base:apron());
                if(abs(u)<=1&&j==2)HouseHall.streetStep(f,u,v);
            }
        }
    }
    private Block apron(){
        return switch(f.tradition){
            case RIVER,MAPLE->f.wood;
            case GRAIN->PACKED_MUD;
            case SAND->SMOOTH_SANDSTONE;
            default->base;
        };
    }
    private void party(int s){
        int u=half*s;
        boolean exterior=s>0||first;
        int low=s<0?min(0,left):0;
        for(int v=back;v<=b;v++){
            if(!f.local(u,v))continue;
            int y=min(low,f.grade(u,v));
            f.fill(u,y,v,u,0,v,base);
            f.fill(u,1,v,u,attic,v,exterior?wall:base);
            if(v==back||v==b||v==0)f.fill(u,1,v,u,attic,v,post);
            else if(exterior)for(int i=0;i<top;i+=5){
                if(v==back+2||v==b-2)f.fill(u,i+2,v,u,i+3,v,f.sidePane);
                f.put(u,i+5,v,f.along);
            }
        }
        f.railV(u,attic,back,b);
    }
    private void storey(int y){
        // No shared interior. The stair landing is on the right, the hearth
        // and bed on the left. Leave the rear door in line with the street.
        f.fill(1-half,y+5,back,half-1,y+5,b,f.wood);
        for(int v:new int[]{back,b}){
            f.fill(1-half,y+1,v,half-1,y+4,v,wall);
            f.railU(1-half,y+5,v,half-1);
            for(int s:BOTH){
                int u=(half-1)*s;
                // Harbour gallery beams bear on timber at the street wall.
                Block jamb=v==b&&f.tradition==Tradition.BAY?STRIPPED_ACACIA_LOG:post;
                f.fill(u,y+1,v,u,y+4,v,jamb);
                int edge=s*(half-2);
                f.fill(2*s,y+2,v,edge,y+(f.tradition==Tradition.FROST?2:3),v,
                    f.tradition==Tradition.SAND?f.grate:f.pane);
                f.upright(s,v,y+1,y+4);
                f.fill(2*s,y+1,v,edge,y+1,v,y==0?base:f.trim);
                if(v==b&&f.tradition==Tradition.GRAIN){
                    f.put(u-s,y+4,v,f.post);
                    f.put(u,y+3,v,f.post);
                }
            }
            if(y==0||v==b&&y==5&&HouseRowRoof.balcony(this)){
                f.fill(0,y+1,v,0,y+2,v,AIR);
                f.door(0,y+1,v,v==b?f.front:f.face(-1),v==b);
                f.railU(-1,y+3,v,1);
                if(y==0&&v==back)f.put(0,3,v,AIR);
                f.put(0,y+4,v,f.pane);
            }else f.fill(0,y+2,v,0,y+3,v,f.pane);
        }
        f.railU(1-half,y+5,b-4,half-1);
        f.put(-1,y+4,b-4,CHAIN);f.light(-1,y+3,b-4);
    }
    private void steps(int y){
        int u=half-2;
        for(int k=0;k<5;k++){
            int v=b-2-k;
            if(k>0&&y==0)f.fill(u,y+1,v,u+1,y+k,v,f.wood);
            f.fill(u,y+1+k,v,u+1,y+1+k,v,stair(f.stairs,f.face(-1),false));
            if(k>0&&k<4)f.fill(u,y+5,v,u+1,y+5,v,AIR);
        }
        f.fill(u-1,y+6,b-5,u-1,y+6,b-2,rail(SPRUCE_FENCE,f.front));
        if(y+10==top)f.fill(u,y+6,b-2,u+1,y+6,b-2,rail(SPRUCE_FENCE,f.side));
    }
    private void rooms(){
        int x=1-half;
        f.fill(x,1,back+1,x,3,back+2,base);
        f.put(x,1,back+2,(plot.use()==Use.BAKE?SMOKER:FURNACE).defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING,f.side));
        f.put(x,2,back+2,f.sideGrate);
        f.put(x,1,back+3,CRAFTING_TABLE);
        // Homes have work benches and a small pantry. Upstairs sleeping
        // space allows working households to turn the front room to trade.
        if(shop){
            f.fill(x,1,b-3,-2,1,b-3,f.wood);
            f.put(-2,2,b-3,switch(plot.use()){
                case BAKE->CAKE;
                case WEAVE->LOOM;
                default->BARREL;
            });
            f.put(x,1,b-1,HouseRooms.barrel(f));
            f.put(x,1,b-2,plot.use()==Use.BAKE?HAY_BLOCK:plot.use()==Use.WEAVE?Civic.colour(f.tradition):f.wood);
        }else{
            f.fill(-2,1,b-3,-2,1,b-2,f.wood);
            f.put(-3,1,b-2,stair(f.stairs,f.edge(-1),false));
            f.candle(-2,2,b-2,2);
            f.put(x,1,b-1,HouseRooms.barrel(f));
        }
        for(int y=shop?5:0;y<top;y+=5){
            int u=y==0?half-2:x+1;
            var bed=poor?BROWN_BED:switch(f.tradition){
                case RED,MAPLE->RED_BED;
                case FIR,RIVER->CYAN_BED;
                case BAY,FROST->BLUE_BED;
                case SAND,GRAIN->YELLOW_BED;
                case IRON->GRAY_BED;
            };
            if(y==0&&top>5)continue;
            // On a one-storey plan the bed is across from the kitchen. In a
            // shop without a loft the same recess remains available.
            f.bed(u,y+1,back+1,bed);
            f.put(u+1,y+1,back+1,f.wood);
            f.candle(u+1,y+2,back+1,1);
            if(y==0)continue;
            f.fill(x,y+1,b-4,x,y+2,b-3,BOOKSHELF);
            HouseRooms.chest(f,x,y+1,b-2);
            f.put(x,y+1,b-1,y==5?CRAFTING_TABLE:LOOM);
            if(!poor)f.fill(-1,y+1,b-5,0,y+1,b-3,y==5?LIGHT_GRAY_CARPET:RED_CARPET);
        }
        if(top==5&&shop)f.bed(half-2,1,back+1,BROWN_BED);
    }
}

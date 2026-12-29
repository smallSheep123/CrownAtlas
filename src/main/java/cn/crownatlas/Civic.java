package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static java.lang.Math.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Three civic courts. The fourth quadrant belongs to the raised palace.
 * (-15,+15) in a court's frame is always the corner nearest the crossroads.
 * Small approaches follow the ground, but each roof has one world datum. */
final class Civic {
    private Civic(){}
    static final int[] SIDES={-1,1};

    static void paint(Painter p,Routes.Town t){
        for(var c:SettlementPlan.get(t.id()).streets.courts)court(p,t,c);
    }
    private static void court(Painter p,Routes.Town town,CityStreets.Court c){
        int x=town.x()+c.x(),z=town.z()+c.z();
        if(!p.intersects(x-17,z-17,x+17,z+17))return;
        RelicSite s=new RelicSite(p,x,z,c.turn(),town.id());
        plaza(s,c.kind());
        switch(c.kind()){
            case 1 -> CivicYards.stables(s);
            case 2 -> CivicMarket.paint(s);
            case 3 -> CivicYards.smithy(s);
        }
        CourtEdge.paint(p,town,c,s);
        CourtBoundary.build(s,c.kind());
    }
    static Block colour(RelicSite s){return colour(s.tradition());}
    static Block colour(Tradition type){
        return switch(type){
            case RED -> RED_WOOL;
            case RIVER -> CYAN_WOOL;
            case FIR -> GREEN_WOOL;
            case IRON -> PURPLE_WOOL;
            case FROST -> LIGHT_BLUE_WOOL;
            case BAY -> BLUE_WOOL;
            case SAND -> ORANGE_WOOL;
            case MAPLE -> BROWN_WOOL;
            case GRAIN -> YELLOW_WOOL;
        };
    }
    static Block dressed(RelicSite s,int u,int h,int v){
        int k=s.roll(u,h,v,37);
        if(k<2)return h<3?MOSSY_STONE_BRICKS:CRACKED_STONE_BRICKS;
        if(k<6)return ANDESITE;
        if(k<10)return TUFF;
        return STONE_BRICKS;
    }
    static void stone(RelicSite s,int x,int z,int from,int to){
        if(!s.owns(x,z))return;
        for(int j=from;j<=to;j++)s.put(x,j,z,dressed(s,x,j,z));
    }
    static void pavement(RelicSite s,int u,int v,int x,int z,int level,boolean yard){
        for(int i=max(u,s.x1);i<=min(x,s.x2);i++)for(int j=max(v,s.z1);j<=min(z,s.z2);j++){
            int r=s.roll(i,0,j,17);
            Block b=yard?(r==0?COBBLESTONE:r<6?COARSE_DIRT:PACKED_MUD):
                (r<2?TUFF:r<6?ANDESITE:r==6?STONE_BRICKS:COBBLESTONE);
            s.floor(i,level,j,b);
        }
    }
    // One immutable survey per city court. No chunk or painter is retained.
    private static final java.util.concurrent.ConcurrentHashMap<Integer,CourtLanding> entries=new java.util.concurrent.ConcurrentHashMap<>();
    private static void plaza(RelicSite s,int kind){
        if(s.x1>CourtLanding.RIGHT||s.z2<CourtLanding.TOP||s.z1>CourtLanding.FOOT)return;
        var style=s.tradition();
        var apron=entries.computeIfAbsent(4*s.variant+kind,key->new CourtLanding(s::pavedHalf,s::pavingCut));
        for(int x=max(CourtLanding.LEFT,s.x1);x<=min(CourtLanding.RIGHT,s.x2);x++){
            for(int z=max(CourtLanding.TOP,s.z1);z<=min(CourtLanding.FOOT,s.z2);z++){
                int h=apron.course(x,z),mask=apron.cut(x,z);
                if(mask==80){h--;mask=0;}
                int y=floorDiv(h,2);
                Block body=CourtEdge.entry(style,kind,x,z,s.roll(x,kind,z,19));
                s.floor(x,y,z,body);
                if(z==CourtLanding.TOP&&apron.wall(x)){
                    int cap=max(0,y+(h&1));
                    Block trim=StreetPaving.trim(style);
                    s.column(x,z,min(0,y),cap,trim);
                    boolean pier=abs(x)==13||!apron.wall(x-1)||!apron.wall(x+1);
                    s.put(x,cap+1,z,pier?trim:StreetPaving.half(trim));
                }else if(z==14&&(x==-8||x==9)){
                    // Carry the post into a full footing. Keep its base at
                    // most a half-course higher than the surrounding lane.
                    int base=y+(h&1);
                    if(base>y)s.put(x,base,z,body);
                    s.lamp(x,z,base,CHISELED_STONE_BRICKS);
                }else if(mask!=0){
                    s.put(x,y+(h&1),z,SlopingStreet.apron(body,h,mask,s.turn()));
                }else if((h&1)==1)s.put(x,y+1,z,StreetPaving.half(body));
            }
        }
    }
    static void colours(RelicSite s,int x,int z,int bottom,int top){
        Block wool=colour(s);
        for(int u=-1;u<=1;u++){
            for(int h=bottom+abs(u);h<top;h++)
                s.put(x+u,h,z,h==top-2||u==0&&h>bottom+1?YELLOW_WOOL:wool);
            s.put(x+u,top,z,s.aligned(STRIPPED_DARK_OAK_LOG,true));
        }
    }
    /** Timber rafters spanning X, with stair noses on the outside. */
    static void roof(RelicSite s,int cx,int z1,int z2,int r,int h,Block tile,boolean shallow){
        for(int i=-r;i<=r;i++){
            int x=cx+i;
            if(x<s.x1||x>s.x2)continue;
            int d=r-abs(i),y=h+(shallow?d/2:d);
            s.box(x,y-1,z1,x,y-1,z2,s.aligned(STRIPPED_SPRUCE_LOG,false));
            if(i==0)s.box(x,y,z1,x,y,z2,s.aligned(STRIPPED_DARK_OAK_LOG,false));
            else s.box(x,y,z1,x,y,z2,s.tile(tile,i<0?EAST:WEST,
                    !shallow?RoofTile.Profile.PITCH:(d&1)==1?RoofTile.Profile.HIGH:RoofTile.Profile.LOW));
        }
    }
    /** Octagonal needle with a deep helmet and a narrow upper spire. */
    static int helm(RelicSite s,int cx,int cz,int y,int r,boolean copper){
        for(int x=-r;x<=r;x++)for(int z=-r;z<=r;z++){
            if(!s.owns(cx+x,cz+z)||!RelicSite.oct(x,z,r))continue;
            int ring=max(max(abs(x),abs(z)),(2*(abs(x)+abs(z))+2)/3);
            int d=r-ring,top=y+d+max(0,d-2);
            Block b=copper?WAXED_WEATHERED_CUT_COPPER:DEEPSLATE_TILES;
            if(d==0||d==2)b=copper?WAXED_OXIDIZED_CUT_COPPER:DEEPSLATE_BRICKS;
            s.column(cx+x,cz+z,top-(d>2?2:1),top,b);
            if(ring==0)s.put(cx+x,top,cz+z,WAXED_CUT_COPPER);
            else if(d==0||d==1)s.stair(cx+x,top,cz+z,
                copper?WAXED_WEATHERED_CUT_COPPER_STAIRS:DEEPSLATE_TILE_STAIRS,
                abs(x)>abs(z)?(x<0?EAST:WEST):(z<0?SOUTH:NORTH));
        }
        return y+r+r-2;
    }
}

package cn.crownatlas;

import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import static cn.crownatlas.Routes.*;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Small roadside clues. The travel line and the full entrance spur are
 * kept clear, even where a side path meets a road at an oblique angle.
 * Only the toll frame has a member above a route. Its crosshead is built
 * from the highest actual pavement block below it. */
final class SpurSigns {
    private SpurSigns(){}
    static void paint(Painter p,Place place){
        if(!p.intersects(place.footX()-33,place.footZ()-33,place.footX()+33,place.footZ()+33))return;
        var sign=SpurSurvey.of(place);
        if(sign.mark()==SpurSurvey.Mark.NONE)return;
        int d=place.turn(),x=sign.x(),z=sign.z(),span=sign.span();
        if(!p.intersects(min(x,x-DZ[d]*span)-1,min(z,z+DX[d]*span)-1,
                max(x,x-DZ[d]*span)+1,max(z,z+DX[d]*span)+1))return;
        if(sign.mark()==SpurSurvey.Mark.PIER){
            pier(p,x,z,d,sign.top());
            return;
        }
        if(sign.mark()==SpurSurvey.Mark.BRACKET){
            // Key the bracket into the outer edge of the deck. No piles in
            // the channel, no blocks inside the walkable strip.
            int h=sign.top();
            p.set(x,h,z,STRIPPED_SPRUCE_WOOD);
            p.set(x,h+1,z,DARK_OAK_FENCE);
            p.set(x,h+2,z,categoryColour(place));
            p.set(x,h+3,z,LANTERN);
            return;
        }
        var s=new RelicSite(p,x,z,d,place.variant());
        Tradition style=Tradition.region(place.x(),place.z());
        Block timber=switch(style){
            case RED,GRAIN->STRIPPED_OAK_LOG;
            case RIVER,FROST->STRIPPED_SPRUCE_LOG;
            case IRON->STRIPPED_DARK_OAK_LOG;
            case FIR->STRIPPED_BIRCH_LOG;
            case BAY,SAND->STRIPPED_ACACIA_LOG;
            case MAPLE->STRIPPED_MANGROVE_LOG;
        };
        Block stone=switch(style){
            case SAND,BAY->CUT_SANDSTONE;
            case FIR->POLISHED_DIORITE;
            case FROST,IRON->COBBLED_DEEPSLATE;
            case RED->BRICKS;
            default->STONE_BRICKS;
        };
        switch(sign.mark()){
            case TOLL -> toll(s,sign,timber,stone);
            case CRYPT -> cairn(s,stone,place.kind());
            case CAMP -> tent(s,timber);
            case RUIN -> shard(s,stone);
            case POST -> relay(s,timber,stone);
            case CHAPEL -> wayshrine(s,stone);
            case WORK -> timberyard(s,timber);
            case BEACON -> beacon(s,stone);
            case NONE,PIER,BRACKET -> {}
        }
    }
    private static Block categoryColour(Place site){
        return switch(WaysidePlan.kind(site)){
            case CRYPT,WELL,FLOOD,CAIRN -> BLUE_TERRACOTTA;
            case FORT,ARCADE,RUINS,ABBEY -> CYAN_TERRACOTTA;
            case TOLL,POST -> YELLOW_TERRACOTTA;
            default -> RED_TERRACOTTA;
        };
    }
    // A narrow bridge has no three-wide verge. Hang a lamp to either side
    // of a single pile, set just outside the travel line.
    private static void pier(Painter p,int x,int z,int d,int deck){
        if(p.intersects(x,z,x,z)){
            int bottom=p.cell(x,z).bed()+1;
            p.solid(x,bottom,deck-1,z,DARK_OAK_LOG);
            p.solid(x,deck,deck+1,z,STRIPPED_SPRUCE_LOG);
            p.set(x,deck+2,z,CUT_COPPER);
            p.solid(x,deck+3,deck+4,z,DARK_OAK_FENCE);
            p.set(x,deck+5,z,STRIPPED_SPRUCE_WOOD);
            p.set(x,deck+6,z,SPRUCE_SLAB);
        }
        for(int side:new int[]{-1,1}){
            int a=x+side*DX[d],b=z+side*DZ[d];
            p.set(a,deck+5,b,STRIPPED_SPRUCE_WOOD);
            p.set(a,deck+4,b,LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING,true));
        }
    }
    private static void post(RelicSite s,int z,int h,Block timber,Block stone){
        int y=s.ground(0,z);
        s.column(0,z,y+1,h,timber);
        s.column(0,z,y+1,y+2,stone);
        s.put(0,h+1,z,SPRUCE_SLAB);
    }
    private static void toll(RelicSite s,SpurSurvey.Sign sign,Block wood,Block stone){
        int n=sign.span(),h=sign.top();
        if(n==0){
            // Present the broad side of the cloth to both approaches.
            post(s,-1,7,wood,stone);
            for(int z=0;z<=1;z++)for(int j=4;j<=6;j++)
                s.put(0,j,z,(z+j)%2==0?BLACK_WOOL:YELLOW_WOOL);
            s.box(0,7,-1,0,7,1,s.aligned(wood,false));
            s.put(-1,5,-1,wood);s.hang(-1,4,-1);
        }else{
            for(int i:new int[]{0,n}){
                int toward=i==0?1:-1;
                post(s,i,h,wood,stone);
                for(int x:new int[]{-1,1}){
                    int y=s.ground(x,i);
                    s.column(x,i,y+1,h-5,stone);
                    s.put(x,h-4,i,wood);
                }
                for(int j=1;j<=3;j++)s.column(0,i+toward*j,h-4+j,h-3+j,wood);
                s.hang(0,h-3,i+2*toward);
            }
            s.box(0,h,0,0,h,n,s.aligned(wood,false));
            for(int z=0;z<=n;z++){
                s.put(0,h+1,z,z%3==0?stone:SPRUCE_SLAB);
                for(int side:new int[]{-1,1}){
                    s.put(side,h,z,SPRUCE_SLAB);
                    if(abs(z-n/2)<=2){
                        s.put(side,h-1,z,(z&1)==0?BLACK_WOOL:YELLOW_WOOL);
                        s.put(side,h-2,z,(z&1)==1?BLACK_WOOL:YELLOW_WOOL);
                    }
                }
            }
        }
        // The inspector's writing ledge is on the verge, facing the road.
        s.put(0,s.ground(0,1)+1,1,CARTOGRAPHY_TABLE);
        s.put(1,s.ground(1,1)+1,1,BARREL);
    }
    private static void cairn(RelicSite s,Block stone,int kind){
        int h=6+s.roll(1,4,2,2);
        s.column(0,0,1,h-1,stone);
        s.put(0,2,0,CHISELED_STONE_BRICKS);
        s.put(0,h,0,MOSSY_STONE_BRICKS);
        s.put(0,h+1,0,STONE_BRICK_SLAB);
        s.put(0,h,1,STRIPPED_DARK_OAK_WOOD);s.put(0,h-1,1,CHAIN);
        s.put(0,h-2,1,SOUL_LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING,true));
        for(int x:new int[]{-1,1}){
            int y=s.ground(x,0);
            s.column(x,0,y+1,2,kind%2==0?COBBLESTONE:MOSSY_COBBLESTONE);
            s.put(x,3,0,STONE_BRICK_SLAB);
        }
        s.put(0,h-1,-1,BLUE_WOOL);s.put(0,h-2,-1,GRAY_WOOL);
    }
    private static void tent(RelicSite s,Block wood){
        for(int x:new int[]{-1,1})s.column(x,0,s.ground(x,0)+1,4,wood);
        for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++){
            Block stripe=z==0?WHITE_WOOL:RED_WOOL;
            s.column(x,z,5,6-abs(x),stripe);
        }
        s.hang(0,4,0);
        s.put(-1,s.ground(-1,-1)+1,-1,HAY_BLOCK);
        s.put(1,s.ground(1,1)+1,1,BARREL);
    }
    private static void shard(RelicSite s,Block stone){
        int h=4+s.roll(2,4,3,3);
        s.column(0,0,1,h,stone);
        s.column(0,0,h+1,h+4,STRIPPED_SPRUCE_LOG);
        s.put(0,h+4,-1,CYAN_WOOL);s.put(0,h+3,-1,CYAN_WOOL);
        s.put(0,h+4,1,CYAN_WOOL);
        if(s.roll(5,0,-1,2)==0)s.put(0,h+2,-1,LIGHT_GRAY_WOOL);
        for(int x:new int[]{-1,1}){
            int y=s.ground(x,0);
            s.column(x,0,y+1,h-3+x,MOSSY_STONE_BRICKS);
        }
        s.put(0,h,1,CRACKED_STONE_BRICKS);
        s.put(0,h+1,1,STONE_BRICK_SLAB);
    }
    private static void relay(RelicSite s,Block timber,Block stone){
        post(s,0,7,timber,stone);
        s.box(-1,6,0,1,6,0,s.aligned(timber,true));
        for(int x:new int[]{-1,1}){
            s.put(x,5,0,CHAIN);s.hang(x,4,0);
            int y=s.ground(x,-1);
            s.column(x,-1,y+1,y+2,timber);
        }
        s.box(-1,3,-1,1,3,-1,s.aligned(timber,true));
        s.put(0,7,1,YELLOW_WOOL);s.put(0,6,1,ORANGE_WOOL);s.put(0,5,1,YELLOW_WOOL);
    }
    private static void wayshrine(RelicSite s,Block stone){
        for(int x:new int[]{-1,1}){
            s.column(x,0,s.ground(x,0)+1,5,stone);
            s.put(x,6,0,WAXED_WEATHERED_CUT_COPPER);
        }
        s.column(0,0,5,7,WAXED_WEATHERED_CUT_COPPER);
        s.column(0,-1,4,7,WHITE_WOOL);
        s.put(0,4,0,CHAIN);s.hang(0,3,0);
        s.put(0,1,0,CHISELED_STONE_BRICKS);
        s.put(0,2,0,FLOWER_POT);
    }
    private static void timberyard(RelicSite s,Block timber){
        int h=5+s.roll(5,5,5,2);
        s.column(0,0,1,h+1,timber);
        s.box(0,h,-1,0,h,1,s.aligned(timber,false));
        s.hang(0,h-1,1);
        s.put(0,h-1,-1,GREEN_WOOL);
        s.put(0,h-2,-1,GREEN_WOOL);
        s.put(0,h-3,-1,WHITE_WOOL);
        for(int x:new int[]{-1,1}){
            int y=max(s.ground(x,0),max(s.ground(x,-1),s.ground(x,1)))+1;
            for(int z=-1;z<=1;z++)s.column(x,z,s.ground(x,z)+1,y-1,COBBLESTONE);
            s.box(x,y,-1,x,y,1,s.aligned(timber,false));
        }
    }
    private static void beacon(RelicSite s,Block stone){
        // Signal towers and the astronomers' hill are still staffed.
        // Their sheltered watchlight is intact, unlike the torn ruin flags.
        int h=5+s.roll(-1,1,0,2);
        s.column(0,0,1,h-1,stone);
        for(int i:new int[]{-1,1}){
            s.column(i,0,s.ground(i,0)+1,2,stone);
            s.put(i,3,0,STONE_BRICK_SLAB);
            s.put(0,h-2,i,RED_WOOL);
            s.put(0,h-3,i,ORANGE_WOOL);
        }
        s.put(0,h,0,WAXED_CUT_COPPER);
        s.put(0,h+1,0,SHROOMLIGHT);
        s.box(-1,h+2,-1,1,h+2,1,WAXED_CUT_COPPER_SLAB);
        s.put(0,h+2,0,WAXED_CUT_COPPER);s.put(0,h+3,0,STONE_BRICK_SLAB);
    }
}

/** Pure planning API for the offline index and the chunk painter. No
 * Minecraft classes here. A skipped, wet or obstructed shoulder carries
 * no sign in either output. */
final class SpurSurvey {
    private SpurSurvey(){}
    enum Mark {
        NONE(""), TOLL("黄黑格旗"), CRYPT("叠石蓝灯"), CAMP("红白小篷"),
        RUIN("青绿断旗"), POST("赭黄双灯"), CHAPEL("石龛白幡"), WORK("木架绿幌"), BEACON("铜檐哨灯"), PIER("桥头双灯"), BRACKET("栈桥挑灯");
        final String cue;
        Mark(String cue){this.cue=cue;}
    }
    record Sign(Mark mark,int x,int z,int span,int top){}
    private static final Sign EMPTY=new Sign(Mark.NONE,0,0,0,0);
    private static final ConcurrentHashMap<Place,Sign> signs=new ConcurrentHashMap<>();
    static Sign of(Place p){return signs.computeIfAbsent(p,SpurSurvey::plan);}
    static String hint(Place p){
        var s=of(p);
        return s.span()>0?"黄黑格旗验货架":s.mark().cue;
    }
    private static Mark category(Place p){
        return switch(WaysidePlan.kind(p)){
            case TOLL -> Mark.TOLL;
            case CAMP -> Mark.CAMP;
            case CRYPT,CAIRN,FLOOD,WELL -> Mark.CRYPT;
            case POST -> Mark.POST;
            case SAWMILL -> Mark.WORK;
            case CHAPEL -> Mark.CHAPEL;
            case RUINS,ARCADE,ABBEY,FORT -> Mark.RUIN;
            case ORIGINAL -> switch(p.kind()){
                case 0,12,13 -> Mark.BEACON;
                case 1,2,7,8 -> Mark.RUIN;
                case 3,4,11 -> Mark.POST;
                case 5 -> Mark.CAMP;
                default -> Mark.WORK;
            };
        };
    }
    private static Sign plan(Place p){
        int x=p.footX(),z=p.footZ();
        var cross=Atlas.at(x,z);
        if(!cross.road()||cross.quay())return EMPTY;
        Mark mark=category(p);
        double vx=p.x()-x,vz=p.z()-z,len=hypot(vx,vz);
        if(len<30)return EMPTY;
        vx/=len;vz/=len;
        int skew=(p.variant()&1)==0?1:-1;
        if(cross.span()||cross.water())return bracket(x,z,vx,vz,skew,cross.y());
        // A broad, nearly perpendicular crossing admits freight. Keep a
        // narrow path and a badly skewed bend open to the sky.
        boolean frame=mark==Mark.TOLL&&cross.route()<=CART&&
                abs(vz*DX[p.turn()]-vx*DZ[p.turn()])>=.87;
        Sign fallback=EMPTY;
        // Project onto the actual verge first, then align the frame to the
        // nearest block axis. Do not fill the inside of the turning curve.
        for(int step=0;step<18;step++){
            int offset=(6+step/2)*(step%2==0?skew:-skew);
            for(int depth=6;depth<=7;depth++){
                int u=x+(int)round(vx*depth-vz*offset);
                int v=z+(int)round(vz*depth+vx*offset);
                int floor=shoulder(u,v);
                if(floor==Integer.MIN_VALUE||abs(floor-cross.y())>3)continue;
                if(!frame)return new Sign(mark,u,v,0,0);
                if(fallback==EMPTY)fallback=new Sign(mark,u,v,0,0);
                int dx=-DZ[p.turn()],dz=DX[p.turn()];
                for(int n=10;n<=19;n++){
                    int opposite=shoulder(u+dx*n,v+dz*n);
                    if(opposite==Integer.MIN_VALUE||abs(opposite-floor)>2)continue;
                    int h=ceiling(p,u,v,n);
                    if(h>0)return new Sign(mark,u,v,n,h-floor);
                }
            }
        }
        if(fallback!=EMPTY)return fallback;
        // A high junction may now be a trestle across a gully. Look for
        // a neighbour of the elevated path instead of flattening a verge.
        for(int depth=6;depth<=16;depth++)for(int side:new int[]{skew,-skew})
            for(int offset=2;offset<=4;offset++){
                int a=x+(int)round(vx*depth-vz*offset*side);
                int b=z+(int)round(vz*depth+vx*offset*side);
                var shore=Atlas.at(a,b);
                if(shore.spur()||shore.water()||shore.road()||shore.span()||
                        shore.quay()||shore.dist()<4.6||crowded(a,b))continue;
                for(int i=0;i<4;i++){
                    var path=Atlas.at(a+DX[i],b+DZ[i]);
                    if(path.spur()&&!path.road()&&path.span()&&path.y()>=shore.bed()
                            &&path.y()-shore.bed()<=25&&abs(path.y()-cross.y())<5)
                        return new Sign(Mark.PIER,a,b,0,path.y());
                }
            }
        return bracket(x,z,vx,vz,skew,cross.y());
    }
    private static Sign bracket(int x,int z,double vx,double vz,int skew,int y){
        for(int along=5;along<=17;along++)for(int side:new int[]{skew,-skew})
            for(int off=2;off<=4;off++){
                int a=x+(int)round(vx*along-vz*off*side);
                int b=z+(int)round(vz*along+vx*off*side);
                var base=Atlas.at(a,b);
                if(base.road()||base.spur()||base.span()||base.quay()||base.dist()<4.2||crowded(a,b,23))continue;
                for(int i=0;i<4;i++){
                    var path=Atlas.at(a+DX[i],b+DZ[i]);
                    if(path.spur()&&!path.road()&&(!path.water()||path.span())&&
                            path.y()+1>=base.bed()&&abs(path.y()-y)<=5)
                        return new Sign(Mark.BRACKET,a,b,0,max(path.y(),base.bed()));
                }
            }
        return EMPTY;
    }
    private static boolean crowded(int x,int z){
        return crowded(x,z,25);
    }
    private static boolean crowded(int x,int z,int radius){
        if(x>=160&&x<=325&&abs(z)<=20)return true;
        var tile=Atlas.tile(x,z);
        for(var m:tile.markers)
            if(abs(x-m.x())<=6&&abs(z-m.z())<=6)return true;
        for(var b:tile.lights)
            if(abs(x-b.x())<=8&&abs(z-b.z())<=8)return true;
        for(var s:tile.places)
            if(abs(x-s.x())<=radius&&abs(z-s.z())<=radius)return true;
        for(var t:tile.towns)
            if(abs(x-t.x())<=t.edge()+10&&abs(z-t.z())<=t.edge()+10)return true;
        return false;
    }
    private static int shoulder(int x,int z){
        if(crowded(x,z))return Integer.MIN_VALUE;
        var mid=Atlas.at(x,z);
        if(mid.route()<0||mid.dist()>7.65)return Integer.MIN_VALUE;
        int y=mid.y();
        for(int a=x-1;a<=x+1;a++)for(int b=z-1;b<=z+1;b++){
            var c=a==x&&b==z?mid:Atlas.at(a,b);
            if(c.reserved()||c.road()||c.spur()||c.quay()||c.water()||c.span()||
               c.dist()>=8.2||abs(c.y()-y)>1)return Integer.MIN_VALUE;
        }
        return y;
    }
    private static int ceiling(Place p,int x,int z,int length){
        int a=DX[p.turn()],b=DZ[p.turn()];
        int high=0,first=-1,last=-1;
        for(int i=0;i<=length;i++){
            int u=x-b*i,v=z+a*i;
            if(crowded(u,v))return 0;
            for(int d=-1;d<=1;d++){
                var c=Atlas.at(u+d*a,v+d*b);
                if(c.water()||c.span()||c.spur()||c.quay()||c.reserved())return 0;
                if(c.road()){
                    if(first<0)first=i;
                    last=i;
                }
                high=max(high,c.y());
            }
        }
        // Both verges outside the carriageway and at least five clear
        // columns under the head timbers even across narrower tracks.
        if(first<2||last>length-2||last<first+1)return 0;
        return high+10;
    }
}

package cn.crownatlas;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.PERSISTENT;
import static java.lang.Math.*;
import static cn.crownatlas.Relief.*;

/**
 * Unbuilt slopes of the palace quarter. Same +u, +v as RoyalApproach and
 * Palace. The mound, steps and working yards still own their entire columns.
 * No earth moving here. Changes of planting cross the contours, and trees,
 * outcrops and open shelters each meet the original grade at their feet.
 */
final class EstateGrounds {
    private static final int LEFT=-66,RIGHT=63,FRONT=6,BACK=135,SIZE=130;
    private static final byte OPEN=0, LOW=1, KEEP=2, TAKEN=3, WALK=4;
    private static final ConcurrentHashMap<CityPlan,EstateGrounds> plans=new ConcurrentHashMap<>();
    private final byte[] use=new byte[SIZE*SIZE];
    private final CityPlan city;
    private final Tradition style;
    private final int x,z,seed;
    private final List<Clump> clumps=new ArrayList<>();
    private record Clump(int u,int v,int r,int key,Shape shape){}
    private enum Shape { GROVE, STONE, BOWER }

    static void paint(Painter local,CityPlan city){
        int x=city.t.x()+72,z=city.t.z();
        if(!local.intersects(x+LEFT,z-BACK,x+RIGHT,z-FRONT))return;
        plans.computeIfAbsent(city,EstateGrounds::new).draw(local);
    }
    private EstateGrounds(CityPlan c){
        city=c;style=c.style;x=c.t.x()+72;z=c.t.z();
        seed=hash(809,c.t.x(),c.t.z());
        RoyalPlan royal=c.capital()?RoyalPlan.of(c):null;
        PalacePlan seat=royal==null?PalacePlan.of(c):null;
        for(int v=FRONT;v<=BACK;v++)for(int u=LEFT;u<=RIGHT;u++){
            int dx=c.rx(72+u,-v),dz=c.rz(72+u,-v);
            boolean bank=royal!=null?royal.bank(u,v)>=0:bank(seat,u,v);
            if(bank||c.estate.inside(u,v)||c.wall(dx,dz)>-14||c.streets.cross(dx,dz)<=5||
               c.streets.street(dx,dz)!=0||u==LEFT||v==FRONT||u>61||v>133)
                use[index(u,v)]=KEEP;
            else if(u<-62||v<10||u>58||v>130)use[index(u,v)]=LOW;
        }
        // Clearance is measured to the outside of the rail, at every bend.
        var q=c.estate;
        for(int i=1;i<q.approach.length;i++){
            var a=q.approach[i-1];var b=q.approach[i];
            int d=q.landing();
            rect(min(a.u(),b.u())-d-5,min(a.v(),b.v())-d-5,
                max(a.u(),b.u())+d+5,max(a.v(),b.v())+d+5,LOW);
            rect(min(a.u(),b.u())-d-1,min(a.v(),b.v())-d-1,
                max(a.u(),b.u())+d+1,max(a.v(),b.v())+d+1,KEEP);
        }
        if(royal!=null)royalYards(royal);else localYards(seat);
        place(new Random(seed));
    }
    private static int index(int u,int v){return (v-FRONT)*SIZE+u-LEFT;}
    static boolean verge(CityPlan c,int dx,int dz){
        int u=c.ux(dx,dz)-72,v=-c.uz(dx,dz);
        if(u<LEFT||u>RIGHT||v<FRONT||v>BACK)return false;
        byte zone=plans.computeIfAbsent(c,EstateGrounds::new).use[index(u,v)];
        return zone==OPEN||zone==LOW;
    }
    private static boolean bank(PalacePlan q,int u,int v){
        int dx=max(0,max(q.left-u,u-q.right)),dv=max(0,max(q.front-v,v-q.back));
        // Protect the raised apron's buttresses as well as its main body.
        int reach=switch(q){
            case GARRISON,ASSAY -> 4+max(0,7-min(abs(q.left-u),abs(q.right-u))-abs(v-q.front));
            case STARS,LIBRARY -> 4+max(0,8-abs(u+11)/3);
            case ABBEY,REFUGE -> 3+max(0,8-abs(v-92)/3);
            case CLOTH,SHIP -> 2;
            default -> 3;
        };
        return dx+dv<=reach;
    }
    private void rect(int a,int b,int c,int d,byte kind){
        for(int v=max(b,FRONT);v<=min(d,BACK);v++)
            for(int u=max(a,LEFT);u<=min(c,RIGHT);u++){
                int i=index(u,v);
                if(use[i]<kind)use[i]=kind;
            }
    }
    private void keep(int u,int v,int w,int r){rect(u-w,v-r,u+w,v+r,KEEP);}
    // These are setbacks, not object generators. Include projecting roofs,
    // horizontal crane jibs, counterweights, gate banners and below-grade pools.
    private void royalYards(RoyalPlan q){
        switch(q){
            case RED -> {
                keep(23,15,14,3);keep(-41,29,8,8);keep(45,35,7,7);
                for(int u=-33;u<=0;u+=11)keep(u+2,12,3,1);
            }
            case FROST -> {
                keep(0,46,59,2);keep(23,46,12,3);
                keep(-42,53,7,7);keep(45,53,8,8);
                for(int i=0;i<5;i++)keep(-12+i*12,13,5,5);
            }
            case IRON -> {
                keep(-47,15,8,8);keep(44,35,10,10);keep(-8,48,13,3);
                for(int i=0;i<3;i++)keep(10+11*i,24,5,5);
            }
            case FIR -> {
                for(int s=-1;s<=1;s+=2)for(int i=0;i<5;i++){
                    keep(5+s*(19+(i%2)*5),12+7*i,5,5);
                    keep(5+s*(39+(i%2)*6),10+8*i,5,5);
                }
                for(int i=0;i<3;i++)keep(5,13+i*12,13,3);
            }
            case RIVER -> keep(0,30,57,21);
            case BAY -> {
                keep(-41,22,12,3);keep(30,43,13,3);
                for(int i=0;i<4;i++)keep(-2+i*14,16,6,5);
            }
            case SAND -> {
                keep(0,12,14,3);keep(0,37,13,3);
                for(int s=-1;s<=1;s+=2){keep(s*25,24,13,13);keep(s*45,25,5,16);}
            }
            case MAPLE -> {
                for(int v=9;v<=51;v++)for(int u=-62;u<=61;u++)
                    if(abs(u)+max(0,abs(v-32)-8)<=54+round(4*sin(.18*v)+3*sin(.26*u)))
                        use[index(u,v)]=KEEP;
                keep(-32,35,10,3);
                for(int i=0;i<5;i++)keep(-12+i*14,22+i%2*12,6,6);
            }
            case GRAIN -> {keep(-29,26,26,16);keep(37,26,7,17);}
        }
    }
    private void localYards(PalacePlan q){
        switch(q){
            case SALT -> {
                keep(36,25,19,14);keep(-7,15,12,7);
                for(int i=0;i<3;i++)keep(-47,14+11*i,3,3);
            }
            case SHIP -> {
                keep(-16,46,29,11);keep(52,48,7,4);
                for(int u=-46;u<=24;u+=14)keep(u+1,11,6,3);
            }
            case AMBER -> {
                keep(-19,20,6,3);keep(21,20,6,3);
                keep(38,18,7,4);keep(38,37,7,4);
            }
            case REFUGE -> {
                keep(-42,24,6,18);keep(41,29,6,17);keep(7,43,15,6);
            }
            case ASSAY -> {keep(-48,32,9,9);keep(14,26,11,11);keep(39,26,11,11);}
            case ABBEY -> {keep(32,25,19,6);keep(-32,12,20,6);}
            case CLOTH -> {keep(39,21,16,6);keep(-15,32,7,4);keep(-43,34,13,8);}
            case SHEAF -> keep(-24,26,28,19);
            case LIBRARY -> {keep(-36,23,6,18);keep(-2,23,6,18);}
            case GARRISON -> {
                keep(-43,27,10,10);
                for(int i=0;i<4;i++)keep(8+i*11,44,4,4);
            }
            case CARAVAN -> {
                keep(-29,16,8,8);keep(39,29,7,23);
                for(int i=0;i<3;i++)keep(-40+i*13,46,3,3);
            }
            case APIARY -> {keep(-27,25,20,19);keep(33,25,6,19);}
            case EXCHANGE -> {keep(-25,26,27,7);keep(43,22,6,3);}
            case STARS -> {
                for(int i=0;i<3;i++)keep(-47+i*25,17,8+i,8+i);
                keep(-38,46,11,7);keep(19,49,20,3);
            }
            case SIGNAL -> {keep(24,21,24,3);keep(33,45,9,9);keep(-41,42,16,6);}
        }
    }
    private boolean room(int u,int v,int w,int r){
        if(u-w<LEFT||v-r<FRONT||u+w>RIGHT||v+r>BACK)return false;
        for(int j=v-r;j<=v+r;j++)
            for(int i=u-w;i<=u+w;i++)if(use[index(i,j)]!=OPEN)return false;
        return true;
    }
    private int ground(int u,int v){
        return (int)floor(city.height(city.rx(72+u,-v),city.rz(72+u,-v)));
    }
    private void place(Random random){
        int area=0;
        for(byte k:use)if(k==OPEN)area++;
        // Seek a street-facing stopping place, not a regular ring of gazebos.
        // Nothing is graded to accommodate one. Posts take up the small fall.
        if(style!=Tradition.IRON&&style!=Tradition.FROST)for(int i=0;i<96;i++){
            boolean side=random.nextBoolean();
            int depth=13+random.nextInt(6),at=17+random.nextInt(45);
            int u=(side?depth:at)-72,v=side?at:depth;
            int w=side?3:6,r=side?6:3;
            if(!room(u,v,w,r))continue;
            int lo=999,hi=0;
            for(int a=u-w;a<=u+w;a++)for(int b=v-r;b<=v+r;b++){
                int y=ground(a,b);lo=min(lo,y);hi=max(hi,y);
            }
            if(hi-lo>2)continue;
            boolean clear=true;
            for(int a=7;a<depth;a++)for(int b=at-2;b<=at+2;b++)
                if(use[index((side?a:b)-72,side?b:a)]==KEEP)clear=false;
            if(!clear)continue;
            rect(u-w,v-r,u+w,v+r,TAKEN);
            for(int a=7;a<=depth+2;a++)for(int b=at-2;b<=at+2;b++)
                use[index((side?a:b)-72,side?b:a)]=WALK;
            clumps.add(new Clump(u,v,6,side?1:0,Shape.BOWER));
            break;
        }
        // Group trees at the edges of open glades, with successive satellites
        // of different heights. The strongest rock exposure is on steep land.
        int trees=area/switch(style){
            case FIR,MAPLE,GRAIN -> 218;
            case FROST,RIVER -> 262;
            case BAY,RED -> 340;
            case SAND,IRON -> 485;
        };
        int rocks=area/switch(style){
            case IRON,RED,FROST -> 171;
            case SAND,FIR,BAY -> 244;
            default -> 366;
        };
        // The lock occupies almost the entire forecourt. Its narrow strip
        // of dry bank barely fits a willow and is easy to miss by sampling.
        if(city.capital()&&style==Tradition.RIVER){
            for(int v:new int[]{43,56,63,87,103,111}){
                int u=-60+hash(seed,7,v)%4;
                if(!room(u,v,2,2))continue;
                clumps.add(new Clump(u,v,2,hash(seed,u,v),Shape.GROVE));
                rect(u-2,v-2,u+2,v+2,TAKEN);
                trees--;
            }
        }
        for(int k=0;k<300&&trees>0;k++){
            int u=LEFT+random.nextInt(SIZE),v=FRONT+random.nextInt(SIZE);
            if(!room(u,v,3,3))continue;
            for(int j=0;j<4&&trees>0;j++){
                int a=u+(j==0?0:random.nextInt(21)-10),b=v+(j==0?0:random.nextInt(21)-10);
                int radius=j==0?3:2;
                if(!room(a,b,radius,radius))continue;
                clumps.add(new Clump(a,b,radius,hash(seed,a,b),Shape.GROVE));
                rect(a-radius,b-radius,a+radius,b+radius,TAKEN);
                trees--;
            }
        }
        for(int i=0;i<540&&rocks>0;i++){
            int u=LEFT+random.nextInt(SIZE),v=FRONT+random.nextInt(SIZE),r=2+random.nextInt(2);
            if(!room(u,v,r,r))continue;
            int slope=abs(ground(u-r,v)-ground(u+r,v))+abs(ground(u,v-r)-ground(u,v+r));
            if(slope==0&&i<270)continue;
            clumps.add(new Clump(u,v,r,hash(seed,u,v),Shape.STONE));
            rect(u-r,v-r,u+r,v+r,TAKEN);
            rocks--;
        }
    }
    private void draw(Painter p){
        for(int v=max(FRONT,z-p.z0-15);v<=min(BACK,z-p.z0);v++)
            for(int u=max(LEFT,p.x0-x);u<=min(RIGHT,p.x0+15-x);u++){
                byte k=use[index(u,v)];
                if(k==KEEP)continue;
                int a=x+u,b=z-v;
                var cell=p.cell(a,b);
                if(cell.water()||cell.quay()||cell.road()||cell.span()||cell.spur())continue;
                meadow(p,a,b,cell,k);
            }
        for(Clump c:clumps){
            int a=x+c.u,b=z-c.v,r=c.r;
            if(!p.intersects(a-r,b-r,a+r,b+r))continue;
            switch(c.shape){
                case GROVE -> tree(p,a,b,r,c.key);
                case STONE -> rock(p,a,b,r,c.key);
                case BOWER -> bower(p,a,b,c.key!=0);
            }
        }
    }
    private void meadow(Painter p,int a,int b,Atlas.Cell cell,byte kind){
        int y=cell.y(),h=hash(seed,a,b);
        if(kind==WALK){
            p.set(a,y,b,h%6==0?stone(h):style==Tradition.SAND||style==Tradition.BAY?SANDSTONE:PACKED_MUD);
            return;
        }
        // Soil, understorey and flower patches have separate, overlapping
        // scales. Tilt the long drifts across the surveyed contours.
        double soil=noise(seed,a+.63*b,b-.35*a,15)+.44*noise(seed+2,a,b,5);
        double patch=noise(seed+5,a-.58*b,b+.23*a,8)+.32*noise(seed+6,a,b,3);
        double mix=soil+.29*patch;
        boolean rise=cell.grade()<.16||cell.grade()>.84;
        boolean dry=style==Tradition.SAND,cold=style==Tradition.FROST;
        boolean scree=mix<(style==Tradition.IRON?-.24:dry||cold?-.42:-.72);
        if(scree){
            p.set(a,y,b,stone(h));
            if(kind==OPEN&&rise&&patch>.05&&h%4==0)p.set(a,y+1,b,chip());
            return;
        }
        if(dry&&soil<.64){
            p.set(a,y,b,soil<.04?SANDSTONE:h%5==0?TERRACOTTA:RED_SANDSTONE);
            if(h%11==0&&patch>.1){p.set(a,y,b,COARSE_DIRT);p.set(a,y+1,b,DEAD_BUSH);}
            return;
        }
        if(cold&&mix<.04){
            p.set(a,y,b,SNOW_BLOCK);
            if(h%7==0&&patch>0)p.set(a,y+1,b,SNOW);
            return;
        }
        if(soil<-.28&&patch<.35){
            p.set(a,y,b,style==Tradition.FIR||cold?PODZOL:
                style==Tradition.RIVER?CLAY:h%6==0?ROOTED_DIRT:COARSE_DIRT);
            if(patch<-.34&&h%3!=0)return;
        }
        boolean moss=mix>.42||style==Tradition.RIVER&&patch>.02;
        boolean bloom=!cold&&style!=Tradition.IRON&&patch>.43&&soil>-.26;
        if(kind==OPEN&&patch<-.47&&soil>.06&&h%5!=0){
            p.set(a,y,b,ROOTED_DIRT);
            p.set(a,y+1,b,leaves(h,1));
            return;
        }
        if(moss)p.set(a,y,b,MOSS_BLOCK);
        int chance=rise?66:36;
        if(bloom||h%100<chance){
            if(!moss)p.set(a,y,b,GRASS_BLOCK);
            Block cover=bloom&&h%2==0?flower(h):
                moss&&h%5==0?MOSS_CARPET:style==Tradition.FIR||style==Tradition.RIVER||
                    style==Tradition.IRON||cold?FERN:GRASS;
            p.set(a,y+1,b,cover);
        }
    }
    private Block flower(int h){
        return switch(style){
            case RED -> h%7==0?OXEYE_DAISY:POPPY;
            case FIR -> h%4==0?AZURE_BLUET:LILY_OF_THE_VALLEY;
            case GRAIN -> h%4==0?CORNFLOWER:DANDELION;
            case BAY -> h%5==0?WHITE_TULIP:CORNFLOWER;
            case RIVER -> h%4==0?ALLIUM:BLUE_ORCHID;
            case MAPLE -> h%4==0?WHITE_TULIP:PINK_TULIP;
            case SAND -> ORANGE_TULIP;
            default -> FERN;
        };
    }
    private Block stone(int h){
        return switch(style){
            case RED -> h%5==1?ANDESITE:GRANITE;
            case FIR -> h%6==1?CALCITE:DIORITE;
            case IRON -> h%3==0?TUFF:COBBLED_DEEPSLATE;
            case FROST -> h%4==1?TUFF:ANDESITE;
            case RIVER,MAPLE -> h%3==0?MOSSY_COBBLESTONE:TUFF;
            case GRAIN -> h%5==0?MOSSY_COBBLESTONE:ANDESITE;
            case SAND -> h%5==2?TERRACOTTA:RED_SANDSTONE;
            case BAY -> h%4==0?CALCITE:SANDSTONE;
        };
    }
    private Block chip(){
        return switch(style){
            case RED -> GRANITE_SLAB;
            case FIR -> DIORITE_SLAB;
            case IRON -> COBBLED_DEEPSLATE_SLAB;
            case FROST,GRAIN -> ANDESITE_SLAB;
            case RIVER,MAPLE -> MOSSY_COBBLESTONE_SLAB;
            case SAND -> RED_SANDSTONE_SLAB;
            case BAY -> SANDSTONE_SLAB;
        };
    }
    private void rock(Painter p,int a,int b,int r,int key){
        int y=p.ground(a,b);
        for(int i=max(a-r,p.x0);i<=min(a+r,p.x0+15);i++)
            for(int j=max(b-r,p.z0);j<=min(b+r,p.z0+15);j++){
                int u=i-a,v=j-b,h=hash(key,i,j),g=p.ground(i,j);
                // Jagged ridge, a lower shoulder and scattered chips. The top
                // comes from one fixed anchor, so rock seams cross chunk edges.
                int across=(key&1)==0?u:v,along=(key&1)==0?v:u;
                double d=hypot(across+((key&2)==0?.47:-.47)*along,.72*along);
                double k=(r-.42)-d+.21*(h%5-2);
                if(k<-.35)continue;
                int top=max(g,y+(int)floor(k));
                p.box(i,g,j,i,top,j,stone(h));
                if(k>.18&&style==Tradition.FROST)p.set(i,top+1,j,SNOW);
                else if(k>0&&h%3!=1)p.set(i,top+1,j,chip());
                else if(top==g)p.set(i,top+1,j,AIR);
            }
    }
    private BlockState leaves(int key,int radius){
        Block leaf=switch(style){
            case FIR -> radius==2&&key%2==0?BIRCH_LEAVES:SPRUCE_LEAVES;
            case FROST,IRON -> SPRUCE_LEAVES;
            case BAY,RED -> DARK_OAK_LEAVES;
            case SAND -> ACACIA_LEAVES;
            case RIVER -> MANGROVE_LEAVES;
            case GRAIN -> key%3==0?FLOWERING_AZALEA_LEAVES:OAK_LEAVES;
            case MAPLE -> radius==1?AZALEA_LEAVES:CHERRY_LEAVES;
        };
        return leaf.defaultBlockState().setValue(PERSISTENT,true);
    }
    private void tree(Painter p,int a,int b,int r,int key){
        int base=p.ground(a,b);
        var foliage=leaves(key,r);
        boolean spruce=style==Tradition.FROST||style==Tradition.IRON||
                        style==Tradition.FIR&&!(r==2&&key%2==0);
        boolean cypress=style==Tradition.BAY||style==Tradition.RED&&key%2==0;
        boolean palm=style==Tradition.SAND;
        Block trunk=spruce?SPRUCE_LOG:cypress?DARK_OAK_LOG:palm?ACACIA_LOG:switch(style){
            case RIVER -> MANGROVE_LOG;
            case FIR -> BIRCH_LOG;
            case MAPLE -> CHERRY_LOG;
            default -> OAK_LOG;
        };
        int h=r+key%3+(spruce?7:cypress?6:palm?5:3);
        p.box(a,base+1,b,a,base+h,b,trunk);
        for(int i=max(p.x0,a-r);i<=min(a+r,p.x0+15);i++)
            for(int j=max(p.z0,b-r);j<=min(b+r,p.z0+15);j++){
                int u=i-a,v=j-b,d=u*u+v*v,k=hash(key,i,j);
                if(d==0){
                    p.set(i,base+h+1,j,foliage);
                    if(spruce||cypress)p.set(i,base+h+2,j,foliage);
                    continue;
                }
                if(palm){
                    // A narrow elbow joins successive diagonal leaflets.
                    int bend=abs(u)-abs(v);
                    if(u!=0&&v!=0&&bend!=0&&bend!=(u*v>0?1:-1))continue;
                    int radius=max(abs(u),abs(v));
                    int t=base+h+1-radius/2;
                    p.box(i,t-1,j,i,t,j,foliage);
                }else if(spruce||cypress){
                    for(int k0=3;k0<=h;k0++){
                        int w=cypress?(k0==h?1:min(2,r-1)):min(r,(h-k0)/2+1);
                        if(spruce&&(k0+key)%3==0&&w>1)w--;
                        if(d<=w*w+1)p.set(i,base+k0,j,foliage);
                    }
                }else if(d<=r*r+k%3){
                    // Rounded orchard crowns and low pendulous waterside boughs.
                    int tip=d<=2?h+1:d<r*r?h:h-1;
                    int low=h-2-(k%3==0?1:0);
                    if(style==Tradition.RIVER&&d>=r*r-1)low-=2;
                    p.box(i,base+max(3,low),j,i,base+tip,j,foliage);
                }
            }
    }
    private void bower(Painter p,int a,int b,boolean side){
        // Open on both street and garden sides. The roof has a common ridge,
        // but the walk and every post follow the untouched hillside.
        int y=0;
        for(int i=-5;i<=5;i+=5)for(int d=-2;d<=2;d+=2)
            y=max(y,p.ground(a+(side?d:i),b+(side?i:-d)));
        int top=y+6;
        boolean cloth=style==Tradition.SAND||style==Tradition.BAY;
        boolean trellis=style==Tradition.GRAIN||style==Tradition.MAPLE||style==Tradition.RIVER;
        Block post=style==Tradition.FIR?STRIPPED_BIRCH_LOG:cloth?STRIPPED_ACACIA_LOG:STRIPPED_SPRUCE_LOG;
        Block trim=style==Tradition.FIR?WAXED_OXIDIZED_CUT_COPPER_SLAB:
            style==Tradition.RED?BRICK_SLAB:SPRUCE_SLAB;
        for(int i=-5;i<=5;i++)for(int d=-2;d<=2;d++){
            int u=a+(side?d:i),v=b+(side?i:-d);
            if(!p.intersects(u,v,u,v))continue;
            int ground=p.ground(u,v);
            boolean support=abs(i)==4&&abs(d)==2;
            if(support){
                p.set(u,ground+1,v,stone(seed));
                p.box(u,ground+2,v,u,top-1,v,post);
            }else if(d==2&&abs(i)<=3&&abs(i)>=1){
                p.set(u,ground+1,v,SPRUCE_SLAB);
            }else if(abs(i)>2){
                p.set(u,ground,v,style==Tradition.SAND?SANDSTONE:COARSE_DIRT);
                p.set(u,ground+1,v,AIR);
            }
            if(abs(d)==2||abs(i)==4)p.set(u,top,v,DARK_OAK_PLANKS);
            if(d==0&&abs(i)==4)
                p.set(u,top-1,v,LANTERN.defaultBlockState().setValue(
                    net.minecraft.world.level.block.state.properties.BlockStateProperties.HANGING,true));
            if(trellis){
                if(i%2==0)p.set(u,top+1,v,SPRUCE_SLAB);
                else if((i+d)%3!=0)p.set(u,top+1,v,leaves(hash(seed,u,v),1));
            }else if(cloth){
                p.set(u,top+1,v,i%2==0?WHITE_WOOL:style==Tradition.BAY?LIGHT_BLUE_WOOL:YELLOW_WOOL);
            }else{
                p.set(u,top+1,v,trim);
                if(d==0)p.set(u,top+1,v,SPRUCE_PLANKS);
            }
        }
    }
}

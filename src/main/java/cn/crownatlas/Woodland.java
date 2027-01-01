package cn.crownatlas;

import static cn.crownatlas.Relief.*;
import static net.minecraft.world.level.block.Blocks.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/** A tree is built by every chunk intersecting its crown, always in world
 * order. No population writes or random tick growth in neighbouring chunks. */
final class Woodland {
    // Keep the sightline from an actual spur junction to its entrance
    // clear of new trees, not an arbitrary square around the whole lot.
    private static boolean landmarkView(int x,int z){
        var tile=Atlas.tile(x,z);
        // A gate needs a field of fire on both sides of its approach.
        // A tapered verge, measured from the actual offset gate sill.
        for(var t:tile.towns){
            if(t.kind()!=4)continue;
            var c=CityPlan.of(t);
            int dx=x-t.x(),dz=z-t.z();
            int d=Math.abs(dx)>Math.abs(dz)?(dx>=0?0:2):(dz>=0?1:3);
            int depth=dx*Routes.DX[d]+dz*Routes.DZ[d]-c.radius[d];
            if(depth<0||depth>64||!c.hasGate(d))continue;
            int across=dz*Routes.DX[d]-dx*Routes.DZ[d]-c.gateShift(d);
            if(Math.abs(across)<27-depth/4+noise(872,x,z,12)*4)return true;
        }
        for(var s:tile.places){
            int dx=x-s.x(),dz=z-s.z();
            if(Math.abs(dx)>65||Math.abs(dz)>65)continue;
            int u=dx*Routes.DX[s.turn()]+dz*Routes.DZ[s.turn()];
            int v=dz*Routes.DX[s.turn()]-dx*Routes.DZ[s.turn()];
            if(v<13)continue;
            int fx=s.footX()-s.x(),fz=s.footZ()-s.z();
            int end=fz*Routes.DX[s.turn()]-fx*Routes.DZ[s.turn()];
            if(v>end+4)continue;
            double aim=(fx*Routes.DX[s.turn()]+fz*Routes.DZ[s.turn()])*v/(double)Math.max(1,end);
            if(Math.abs(u-aim)<8+9*fade((end-v)/24.))return true;
        }
        return false;
    }
    static void paint(Painter p){
        var gaps=Atlas.tile(p.x0,p.z0).clearings;
        for(int n=0;n<256;n++) {
            int x=p.x0+(n&15),z=p.z0+(n>>4);
            var c=p.cells[n];
            if(c.reserved()||c.road()||c.spur()||c.dist()<5)continue;
            int r=hash(88,x,z)%120,y=c.y()+1;
            if(c.water()){
                if(c.district()==5 && r<9 && y>60&&!CreekLanding.waterway(x,z))p.set(x,64,z,LILY_PAD);
                continue;
            }
            Block s=p.localState(x,c.bed(),z).getBlock();
            if(s==SNOW_BLOCK){
                if(r<35)p.set(x,y,z,SNOW);
                continue;
            }
            if(s==MUD || s==SAND && c.y()==64){
                if(r<8 && s==MUD)p.set(x,y,z,MANGROVE_ROOTS);
                else if(r<32 && s==MUD)p.set(x,y,z,FERN);
                if(r<35 && c.y()==64 && noise(99,x,z,12)>.05 &&
                   (p.cell(x+1,z).water()||p.cell(x-1,z).water()||p.cell(x,z+1).water()||p.cell(x,z-1).water()))
                    p.box(x,y,z,x,y+r%3,z,SUGAR_CANE);
            }
            if(s!=GRASS_BLOCK&&s!=PODZOL)continue;
            int area=c.district();
            boolean shade=area==1||area==2||area==9;
            double patch=noise(36,x,z,9);
            if(r<4 && patch>.08)p.set(x,y,z,shade?LILY_OF_THE_VALLEY:patch>.55?POPPY:CORNFLOWER);
            else if (r<10 && patch<-.35)p.set(x,y,z,shade?RED_MUSHROOM:OXEYE_DAISY);
            else if (r<37+patch*22)p.set(x,y,z,shade&&r%3!=0?FERN:GRASS);
        }
        for(int i=Math.floorDiv(p.x0-6,5);i<=Math.floorDiv(p.x0+21,5);i++)
            for(int j=Math.floorDiv(p.z0-6,5);j<=Math.floorDiv(p.z0+21,5);j++){
                int v=hash(123,i,j);
                int x=i*5+v%4,z=j*5+(v>>7)%4;
                if(!p.intersects(x-6,z-6,x+6,z+6))continue;
                var c=p.cell(x,z);
                if(ReedBeacon.leaveOpen(x,z)||RidgeRefuge.leaveOpen(x,z)||FerryTrail.leaveOpen(x,z)||CreekLanding.leaveOpen(x,z)||IsleWatch.leaveOpen(x,z)||
                        SouthLanding.leaveOpen(x,z)||SpindleLanding.leaveOpen(x,z)||DeltaLanding.leaveOpen(x,z)||
                        ShoalTrail.leaveOpen(x,z))continue;
                if((!gaps.isEmpty()&&ForestOpening.leaveOpen(gaps,x,z))||c.reserved()||c.spur()||c.dist()<8.2||c.water()||c.y()>253||
                   c.y()>218&&!Windbreak.possible(c)||landmarkView(x,z))continue;
                int y=c.y(),d=c.district();
                boolean pine=d==2||d==6||d==3;
                double local=noise(717,x,z,53);
                double density=switch(d){
                    case 0 -> .11+local*.31;
                    case 1,9 -> .47+local*.32;
                    case 2 -> .56+local*.4;
                    case 5 -> .27+local*.18;
                    case 3,6 -> .061+local*.17;
                    case 7,8,10 -> .0;
                    default -> .07;
                };
                boolean timber=y<=218&&hash(512,i,j)%1000<density*1000;
                boolean scrub=Windbreak.possible(c);
                if(!timber&&!scrub){
                    if((v/67)%19==0)rock(p,x,y,z,v);
                    continue;
                }
                // A pocket of soil or a low ledge must actually hold the
                // root. All chunks which draw this crown evaluate the same
                // survey, never a partially populated neighbouring chunk.
                double grade=rootGrade(p,x,z,c);
                if(timber&&grade<=(pine?1.19:.86)){
                    if(pine)fir(p,x,y,z,v,d==3,grade);
                    else crown(p,x,y,z,v,d==1,d==5);
                    continue;
                }
                switch(scrub?Windbreak.cover(c,x,z,grade):Windbreak.Kind.OPEN){
                    case PINE -> windPine(p,x,y,z,v);
                    case JUNIPER -> thicket(p,x,y,z,v,false);
                    case SCREE -> thicket(p,x,y,z,v,true);
                    case HEATH -> heath(p,x,y,z,v);
                    case OPEN -> {if(!timber&&y<=218&&(v/67)%19==0)rock(p,x,y,z,v);}
                }
            }
        if(!gaps.isEmpty())ForestOpening.paint(p,gaps);
    }
    // Low conifers on patches of shallow soil, drawn from the trunk
    // outwards. No branches suspended above the drop on the lee side.
    private static void windPine(Painter p,int x,int y,int z,int v){
        int h=6+(v>>4)%5;
        var leaf=leaves(SPRUCE_LEAVES);
        for(int i=-2;i<=2;i++)for(int j=-2;j<=2;j++){
            int u=x+i,w=z+j,rr=i*i+j*j;
            if(rr>5||!p.intersects(u,w,u,w))continue;
            var c=p.cell(u,w);
            if(c.reserved()||c.spur()||c.dist()<6||c.water()||c.span()||c.quay())continue;
            int g=c.y();
            if(rr==0){
                p.set(u,g,w,ROOTED_DIRT);
                p.box(u,y+1,w,u,y+h-1,w,SPRUCE_LOG);
                p.set(u,y+h,w,leaf);
                p.set(u,y+h+1,w,leaf);
                continue;
            }
            int seed=hash(v,i,j);
            if(rr<3&&Math.abs(g-y)<=1&&seed%5<3&&p.localState(u,g+1,w).isAir())
                p.set(u,g,w,seed%3==0?PODZOL:MOSS_BLOCK);
            for(int k=Math.max(2+(v>>12)%2,g-y+1);k<h;k++){
                int head=h-k;
                int width=head==1?1:head<4?2:head%3==0?2:5;
                if(rr>width||rr>1&&hash(v+k,i,j)%8==0)continue;
                if(p.localState(u,y+k,w).isAir())p.set(u,y+k,w,leaf);
            }
        }
    }
    // The juniper hugs the rock face. A loose stone on a neighbouring
    // ledge must stand on its own bed, never on the root elevation.
    private static void thicket(Painter p,int x,int y,int z,int v,boolean dry){
        for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++){
            int u=x+i,w=z+j,q=hash(v+53,i,j);
            if(i*i+j*j>0&&q%10>=(i*j==0?6:2)||!p.intersects(u,w,u,w))continue;
            var c=p.cell(u,w);
            int g=c.y();
            if(Math.abs(g-y)>1||c.reserved()||c.spur()||c.dist()<6||c.water()||c.span()||c.quay())continue;
            if(!p.localState(u,g+1,w).isAir())continue;
            if(dry){
                boolean red=c.district()==7;
                Block stone=red?RED_SANDSTONE:ANDESITE;
                p.set(u,g,w,stone);
                p.set(u,g+1,w,(i==0&&j==0&&q%3==0)?stone:red?RED_SANDSTONE_SLAB:
                        q%4==0?COBBLESTONE_SLAB:ANDESITE_SLAB);
            }else{
                p.set(u,g,w,q%3==0?PODZOL:MOSS_BLOCK);
                p.set(u,g+1,w,leaves(SPRUCE_LEAVES));
                if(i==0&&j==0&&q%2==0&&p.localState(u,g+2,w).isAir())
                    p.set(u,g+2,w,leaves(SPRUCE_LEAVES));
            }
        }
    }
    // An irregular mat growing across, and a little way down, a rock
    // face. Each leaf column has its own footing. In particular a chunk
    // which only sees the fringe never has to read a neighbouring chunk.
    private static void heath(Painter p,int x,int y,int z,int v){
        boolean cold=y>160;
        var conifer=leaves(SPRUCE_LEAVES);
        var broad=leaves(cold?SPRUCE_LEAVES:OAK_LEAVES);
        for(int dx=-2;dx<=2;dx++)for(int dz=-2;dz<=2;dz++){
            int d=dx*dx+dz*dz;
            if(d>5||!p.intersects(x+dx,z+dz,x+dx,z+dz))continue;
            int i=x+dx,j=z+dz,seed=hash(3527+v,dx,dz);
            var local=p.cell(i,j);
            if(local.reserved()||local.road()||local.water()||local.spur()||local.quay()||
                    local.span()||local.dist()<7||local.district()==7)continue;
            int h=local.y(),offset=h-y;
            if(offset< -3||offset>2||d>1&&seed%10<d||
                    !p.localState(i,h+1,j).isAir())continue;
            var old=p.localState(i,h,j).getBlock();
            if(old!=STONE&&old!=ANDESITE&&old!=TUFF&&old!=COBBLED_DEEPSLATE&&
                    old!=GRASS_BLOCK&&old!=PODZOL&&old!=MOSS_BLOCK)continue;
            boolean crown=d==0||d<=2&&offset<=0&&seed%3==0;
            if(seed%3!=0)p.set(i,h,j,MOSS_BLOCK);
            p.set(i,h+1,j,cold||(seed>>9)%3!=0?conifer:broad);
            if(crown&&p.localState(i,h+2,j).isAir())p.set(i,h+2,j,(v&1)==0?conifer:broad);
        }
    }
    private static double rootGrade(Painter p,int x,int z,Atlas.Cell c){
        double h=c.y()+c.grade();
        var n=p.cell(x,z-1);var s=p.cell(x,z+1);
        var e=p.cell(x+1,z);var w=p.cell(x-1,z);
        double a=n.y()+n.grade(),b=s.y()+s.grade(),u=e.y()+e.grade(),v=w.y()+w.grade();
        double swing=Math.max(Math.max(Math.abs(a-h),Math.abs(b-h)),
                              Math.max(Math.abs(u-h),Math.abs(v-h)));
        return Math.max(swing*.75,Math.sqrt((u-v)*(u-v)+(a-b)*(a-b))*.5);
    }
    private static void rock(Painter p,int x,int y,int z,int v) {
        int w=1+v%3,h=1+(v>>4)%3;
        for(int i=-w;i<=w;i++)for(int j=-w;j<=w;j++){
            int top=(int)(h-Math.sqrt(i*i+j*j)*.8);
            if(top<=0||!p.intersects(x+i,z+j,x+i,z+j))continue;
            var foot=p.cell(x+i,z+j);
            if(foot.reserved()||foot.spur()||foot.dist()<6||foot.water()||foot.span()||foot.quay())continue;
            int base=foot.y(),cap=Math.min(base+4,y+top);
            if(cap<=base)continue;
            Block b=foot.district()==7?(hash(v,i,j)%5<2?TERRACOTTA:RED_SANDSTONE):
                    hash(v,i,j)%5<2?TUFF:ANDESITE;
            p.box(x+i,base,z+j,x+i,cap,z+j,b);
        }
    }
    static BlockState leaves(Block b) {
        return b.defaultBlockState().setValue(LeavesBlock.PERSISTENT,true);
    }
    private static void fir(Painter p,int x,int y,int z,int v,boolean snow,double grade){
        int h=13+v%12-(int)(grade*4);
        var foliage=leaves(SPRUCE_LEAVES);
        for(int k=3+(v>>6)%4;k<=h+1;k++){
            int width=Math.max(0,(int)((h+1-k)*.17+1.04)-((h-k)%3==1?1:0));
            for(int i=-width;i<=width;i++)for(int j=-width;j<=width;j++){
                if(i*i+j*j>width*width+.6||hash(v+k,i,j)%16==0&&i*i+j*j>1)continue;
                if(!p.intersects(x+i,z+j,x+i,z+j)||y+k<=p.ground(x+i,z+j))continue;
                p.set(x+i,y+k,z+j,foliage);
                if(snow&&k>h-6&&hash(751+v,i+k,j-k)%9<4&&
                    p.localState(x+i,y+k+1,z+j).isAir())p.set(x+i,y+k+1,z+j,SNOW);
            }
        }
        p.box(x,y,z,x,y+h-1,z,SPRUCE_LOG);
    }
    private static void crown(Painter p,int x,int y,int z,int v,boolean birch,boolean willow){
        boolean white=birch && (v>>5)%4!=0;
        int h=6+v%6+(white?2:0), r=white?2:3;
        var trunk=white?BIRCH_LOG:willow?DARK_OAK_LOG:OAK_LOG;
        var foliage=leaves(white?BIRCH_LEAVES:willow?MANGROVE_LEAVES:OAK_LEAVES);
        for(int k=0;k<(white?3:5);k++){
            int a=x+(k==0?0:hash(v,k,51)%5-2),b=z+(k==0?0:hash(v,12,k)%5-2);
            int top=y+h-(k==0?0:1+k%3);
            for(int dx=-r;dx<=r;dx++)for(int dz=-r;dz<=r;dz++){
                int dist=dx*dx+dz*dz;
                if(dist>r*r)continue;
                int tail=willow && dist>=r*r-2?hash(v,dx,dz)%5:0;
                int w=dist<r*r-2?2:1;
                if(!p.intersects(a+dx,b+dz,a+dx,b+dz))continue;
                int low=Math.max(top-w-tail,p.ground(a+dx,b+dz)+1);
                if(low<=top+w)p.box(a+dx,low,b+dz,a+dx,top+w,b+dz,foliage);
            }
            p.box(Math.min(a,x),top-1,Math.min(b,z),Math.max(a,x),top-1,Math.max(b,z),trunk);
        }
        p.box(x,y,z,x,y+h-1,z,trunk);
    }
}

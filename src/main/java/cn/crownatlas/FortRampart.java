package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;
import static java.lang.Math.*;

/** Retaining structure, walk and parapet. The walked strip is independent
 * of the outer skin. Its side at v=-4 is pierced only at stair landings. */
final class FortRampart {
    // A broken apron of local rock follows the terrain one column at a
    // time. Keep the road shoulders clear even at a very oblique approach.
    private static void apron(Painter p,FortMasonry m,int x,int z,double depth){
        double length=9.2+3.8*Relief.noise(4911,x,z,13)+1.3*Relief.noise(8211,x,z,4);
        if(depth>length)return;
        Atlas.Cell c=p.cell(x,z);
        if(c.water()||c.span()||c.quay()||c.spur()||c.route()>=0&&c.dist()<=Routes.WIDTH[c.route()]+3)return;
        int g=c.y(),rise=min(4,(int)((length-depth)*.56));
        int n=Relief.hash(991,x,z);
        Block stone=switch(m){
            case SAND,BAY -> n%3==0?RED_SANDSTONE:SANDSTONE;
            case IRON -> n%3==0?TUFF:COBBLED_DEEPSLATE;
            case FROST,RIVER -> n%3==0?MOSSY_COBBLESTONE:TUFF;
            default -> n%3==0?COBBLESTONE:ANDESITE;
        };
        if(rise>0)p.box(x,g+1,z,x,g+rise,z,stone);
        else if(n%3==0)p.set(x,g,z,stone);
    }
    static void curtain(Fortifications f,int u,int v,int h){
        var m=f.m;
        int bay=floorMod(u+f.seed,m.rhythm());
        boolean pier=bay<=1;
        if(v< -4)return;
        int g=f.ground(u,v);
        if(v>4){
            if(v>=6&&(!f.open||abs(u)>f.m.portal()+2))apron(f.p,m,f.x(u,v),f.z(u,v),v);
            int k=v-5;
            int reach=switch(m){
                case IRON -> 6;
                case RED,SAND,FIR -> 5;
                case BAY,GRAIN -> 4;
                default -> 3;
            };
            if(k>reach)return;
            switch(m){
                case RED -> {
                    if(pier){
                        int top=h-2-4*k;
                        f.facing(u,v,g,top);f.b(u,top+1,v,f.inverted);
                    }else if(k==0){
                        f.post(u,v,g+1,g+4,m.field);
                        int y=h-2-min(abs(bay-7),3);
                        f.post(u,v,y,h-1,m.trim);
                        if(bay>=5&&bay<=9)for(int j=0;j<10-abs(bay-7);j++)f.b(u,h-7-j,v,f.device(bay-7,j));
                    }
                }
                case RIVER -> {
                    if(k==0)f.post(u,v,g+1,h-6,pier?m.post:m.stone);
                    if(k<=1){
                        if(pier)f.post(u,v,g+1,h+2,m.post);
                        f.b(u,h-6,v,f.beam);f.b(u,h-2,v,f.beam);
                    }
                    if(pier)f.b(u,h-1,v,f.rafter);
                    if(k==2&&bay==0)f.light(u,v,h-5,h-2);
                }
                case FIR -> {
                    int rise=k==0?min(7,abs(bay-6)):0;
                    if(pier){
                        int end=h+4-5*k;
                        f.post(u,v,g+1,end,k<=1?m.trim:m.stone);
                        f.post(u,v,end+1,end+2,m.tile);
                    }else if(k==0){
                        f.post(u,v,h-3-rise,h-2,m.trim);
                        if(bay==6)f.b(u,h-5,v,m.thread);
                    }
                }
                case IRON -> {
                    int limit=pier?h-2-k*3:bay==2||bay==9?h-5-k*4:g+9-k*2;
                    if(limit>g){
                        f.post(u,v,g+1,limit,pier?POLISHED_BLACKSTONE_BRICKS:m.field);
                        f.b(u,limit+1,v,m.trim);
                    }
                    if(k==0){
                        f.post(u,v,h-2,h,m.stone);
                        f.b(u,h-2,v,WAXED_CUT_COPPER);
                        if(bay==5||bay==6){
                            f.post(u,v,h-15,h-6,IRON_BARS);
                            f.b(u,h-5,v,m.trim);
                        }
                    }
                }
                case FROST -> {
                    int end=h-(pier?3:7);
                    if(k==0){
                        f.post(u,v,g+1,end,((u&1)==0)?m.post:m.boards);
                        f.b(u,h-8,v,f.beam);
                        f.b(u,end+1,v,f.inverted);
                    }
                    if(k==1&&pier)f.post(u,v,g+1,h-2,m.post);
                    if(k>=1&&pier)f.b(u,h-2,v,f.rafter);
                }
                case BAY -> {
                    int end=h-5-k*4;
                    if(pier)f.post(u,v,g+1,end,m.trim);
                    if(k==0){
                        int drop=(int)(pow(bay-6,2)/6);
                        f.post(u,v,h-5-drop,h-4,m.trim);
                        f.b(u,h-6-drop,v,m.tile);
                        if(bay==6)f.light(u,v,h-10,h-7-drop);
                    }
                }
                case SAND -> {
                    int y=h-2-5*k+(pier?4:0);
                    if(k<=2||bay>=3&&bay<=5||pier){
                        f.post(u,v,g+1,y,pier?m.trim:m.stone);
                        f.b(u,y+1,v,m.field);
                    }
                }
                case MAPLE -> {
                    if(k==0){
                        f.post(u,v,g+1,h-12,m.field);
                        f.b(u,h-11,v,m.trim);
                        f.b(u,h-1,v,f.beam);
                    }
                    if(pier&&k<=2){
                        f.post(u,v,h-8+3*k,h-1,m.post);f.b(u,h,v,f.rafter);
                    }
                    if(bay==4&&k==0)f.light(u,v,h-6,h-2);
                }
                case GRAIN -> {
                    if(k==0||pier){
                        int end=pier?h-4-5*k:g+4;
                        f.facing(u,v,g,end);f.b(u,end+1,v,m.trim);
                    }
                    if(k==0)f.b(u,h-2,v,f.beam);
                    if(k<=1&&bay%5==1)f.b(u,h-2,v,f.rafter);
                }
            }
            return;
        }
        if(abs(v)<4){
            f.post(u,v,g+1,h,m.stone);
            if(f.deck(u+1)>h)f.b(u,h+1,v,f.up);
            else if(f.deck(u-1)>h)f.b(u,h+1,v,f.down);
        }else{
            f.facing(u,v,g,h-1);
            f.b(u,h-15,v,m.trim);f.b(u,h-4,v,m.trim);f.b(u,h,v,m.trim);
            f.b(u,h+1,v,m.gallery()?m.boards:m.stone);
            if(m.gallery()){
                if(pier){
                    f.post(u,v,h+2,h+6,m.post);
                    if(v<0&&bay==0)f.b(u,h+4,v,LANTERN);
                }
                f.b(u,h+6,v,f.beam);
            }else if(v==4){
                if(m==FortMasonry.SAND){
                    f.b(u,h+2,v,m.trim);
                    if(bay%4!=0)f.b(u,h+3,v,m.stone);
                    if(bay%4==2)f.b(u,h+4,v,m.field);
                }else if(m==FortMasonry.IRON&&bay<=5){
                    f.post(u,v,h+2,h+4,bay==3?IRON_BARS:m.stone);f.b(u,h+5,v,m.trim);
                }else if((bay&3)<2||pier){
                    f.b(u,h+2,v,m.stone);f.b(u,h+3,v,m.trim);
                    if(m==FortMasonry.FIR&&pier)f.b(u,h+4,v,m.tile);
                }
            }else if(bay==0){
                f.b(u,h+2,v,m.carving);f.b(u,h+3,v,LANTERN);
            }
        }
        if(m.gallery()){
            int y=h+7+(4-abs(v))/(m==FortMasonry.FROST?1:2);
            f.b(u,y-1,v,m.boards);
            f.b(u,y,v,Fortifications.stair(m.eave,v<0?f.out:f.out.getOpposite(),false));
            if(m==FortMasonry.MAPLE&&v==0)f.b(u,y+1,v,f.beam);
        }
    }
    private static boolean bastionShape(FortMasonry m,int x,int z,int r){
        int a=max(x,z),sum=x+z;
        if(a>r)return false;
        return switch(m){
            case IRON -> sum<=r+r/3;
            case SAND,GRAIN -> x*x+z*z<=r*r;
            case BAY,RIVER -> sum<=2*r-1;
            case MAPLE,FROST -> sum<=2*r-3;
            default -> sum<=r+r/2;
        };
    }
    static void bends(Painter p,CityPlan c,FortMasonry m){
        int x=c.t.x(),z=c.t.z(),height=m.height(c.rank);
        int radius=c.capital()?12:c.rank==CityPlan.Rank.CITY?10:9;
        for(int i=p.x0;i<p.x0+16;i++)for(int k=p.z0;k<p.z0+16;k++){
            int dx=i-x,dz=k-z;
            if(min(abs(dx),abs(dz))<=77)continue;
            double depth=c.wall(dx,dz);
            if(depth< -14||depth>14)continue;
            int q=CityPlan.quadrant(dx,dz);
            int a=abs(dx-c.bx[q]),b=abs(dz-c.bz[q]);
            boolean watch=bastionShape(m,a,b,radius);
            if(!watch&&depth< -5)continue;
            if(!watch&&depth>5.8){
                apron(p,m,i,k,depth);
                if(depth>8)continue;
            }
            int ground=p.ground(i,k);
            double y=c.height(dx,dz),peak=c.height(c.bx[q],c.bz[q]);
            double strength=Relief.fade((25-max(a,b))/12.);
            y=Relief.mix(y,peak,strength);
            int half=(int)floor(y*2)+2*height;
            if(min(abs(dx),abs(dz))<82){
                boolean ew=abs(dx)>abs(dz);
                int edge=c.radius[ew?(dx>0?0:2):(dz>0?1:3)];
                int u=ew?edge:77,v=ew?77:edge;
                int join=height+(int)floor(c.height(u*Integer.signum(dx),v*Integer.signum(dz)));
                int d=min(abs(dx),abs(dz))-78;
                half=2*join+(int)round((half-2*join)*d/4.);
            }
            int h=half/2;
            int bay=floorMod(abs(dx)-abs(dz),m.rhythm());
            if(watch){
                watch(p,m,i,k,a,b,depth,ground,(int)floor(peak)+height,radius);
            }else if(depth>=-4.4&&depth<=4.4){
                p.box(i,ground+1,k,i,h-1,k,m.stone);p.set(i,h,k,m.trim);
                if(abs(depth)<3.4){
                    if(half%2!=0)p.set(i,h+1,k,STONE_BRICK_SLAB);
                }else{
                    p.set(i,h+1,k,m.gallery()?m.boards:m.field);
                    if(depth>0&&bay%4<2){
                        p.set(i,h+2,k,m.stone);p.set(i,h+3,k,m.trim);
                        if(m==FortMasonry.IRON||m==FortMasonry.SAND)p.set(i,h+4,k,m.field);
                    }
                    if(depth<0&&bay==6)p.set(i,h+2,k,LANTERN);
                }
            }else if(depth>4.4){
                int end=depth<=5.8?h-2:bay<=2?h-6:ground+max(1,8-(int)depth);
                if(m==FortMasonry.SAND||m==FortMasonry.IRON)end=max(end,h-4-5*((int)depth-5));
                p.box(i,ground+1,k,i,end,k,m.field);
                p.set(i,end+1,k,m.trim);
                if(depth<6&&bay==6)p.box(i,h-16,k,i,h-5,k,m.cloth);
                if(m.gallery()&&bay%2==0)p.box(i,ground+2,k,i,end,k,m.post);
            }
        }
    }
    private static void watch(Painter p,FortMasonry m,int x,int z,int a,int b,double depth,int g,int h,int r){
        boolean rim=!bastionShape(m,a,b,r-1),strip=abs(depth)<3.4;
        p.box(x,g+1,z,x,h,z,rim?m.field:m.stone);
        int high=h+switch(m){
            case IRON -> 8;case SAND -> 9;case RIVER,MAPLE -> 10;case BAY -> 16;case FIR -> 21;
            default -> 12;
        };
        if(rim){
            p.set(x,h-12,z,m.trim);p.set(x,h-3,z,m.trim);
            if(!strip){
                p.box(x,h+1,z,x,high-1,z,m.gallery()?m.post:m.stone);
                if((a+b)%4==0)p.box(x,h+4,z,x,h+7,z,IRON_BARS);
            }else p.box(x,h+6,z,x,high-1,z,m.field);
        }
        p.set(x,high,z,m.trim);
        if(m==FortMasonry.IRON||m==FortMasonry.SAND){
            if(rim)p.box(x,high+1,z,x,high+((a+b)%4<2?3:1),z,m.stone);
        }else{
            int run=max(0,r-max(a,b));
            int top=high+1+switch(m){
                case FIR -> run*2;
                case FROST,RED -> r-a;
                case GRAIN -> run+run/2;
                default -> run*2/3;
            };
            int low=rim?high+1:max(high+1,top-2);
            p.box(x,low,z,x,top,z,m.tile);
            if(a+b==0)p.box(x,top+1,z,x,top+4,z,m.post);
        }
        if(a==1&&b==1)p.set(x,high-1,z,LANTERN.defaultBlockState().setValue(HANGING,true));
    }
}

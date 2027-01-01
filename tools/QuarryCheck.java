package cn.crownatlas;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import static cn.crownatlas.QuarryPit.*;
import static cn.crownatlas.QuarryPit.Part.*;
import static java.lang.Math.*;

/** Uses the actual carving and shove plan without loading client/Minecraft registries. */
public final class QuarryCheck {
    private static final Map<BlockPos,Part> grid=new HashMap<>();
    private static int checks;
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
        checks++;
    }
    private static void place(int u,int h,int v,Part part){
        var at=new BlockPos(X+u,h,Z+v);
        check(contains(at),"outside protected chunk "+at);
        grid.put(at,part);
    }
    private static Part cell(int x,int h,int z){
        var p=new BlockPos(x,h,z);
        if(p.equals(CASK)||p.equals(CASK.above())||p.equals(PLATE))return WALL;
        var got=grid.get(p);
        return got!=null?got:h<=Atlas.at(x,z).y()?STONE:AIR;
    }
    private static double floorAt(int x,int z){
        int rise=z==Z+8?max(0,x-X-9):x==X+3||x==X+4?max(0,6-(z-Z)):0;
        int base=Y+rise/2;
        check(cell(x,base-1,z)==STONE||cell(x,base-1,z)==TREAD||cell(x,base-1,z)==BED,"floor "+x+" "+z);
        check(cell(x,base,z)==((rise&1)==0?AIR:HALF),"slab "+x+" "+z);
        return base+(rise%2)*.5;
    }
    private static void walk(int u,int v,int dx,int dz,int length){
        double last=-1;
        for(int i=0;i<=16*length;i++){
            double x=X+u+.5+i*dx/16.,z=Z+v+.5+i*dz/16.;
            double feet=0;
            for(int a=(int)(x-.3);a<=(int)(x+.3);a++)for(int b=(int)(z-.3);b<=(int)(z+.3);b++)
                feet=max(feet,floorAt(a,b));
            check(last<0||abs(feet-last)<=.5,"jump at "+x+" "+z);
            for(int a=(int)(x-.3);a<=(int)(x+.3);a++)for(int b=(int)(z-.3);b<=(int)(z+.3);b++)
                for(int h=(int)feet;h<feet+1.8;h++)
                    check(cell(a,h,b)==AIR||cell(a,h,b)==HALF&&feet>=h+.5,"blocked "+a+" "+h+" "+b);
            last=feet;
        }
    }
    public static void main(String... args){
        for(int x=X;x<X+16;x++)for(int z=Z;z<Z+16;z++){
            var c=Atlas.at(x,z);
            check(!c.road()&&!c.reserved()&&!c.span()&&!c.water()&&!c.spur()&&!c.quay(),"road overlap "+x+" "+z);
            check(c.y()>=81&&c.y()<=84,"slope drift");
        }
        for(int x=X+16;x<X+22;x++)check(Atlas.at(x,Z+8).y()==82,"east lip "+x);
        check(Atlas.at(X+3,Z-1).y()==82&&Atlas.at(X+25,Z+8).road(),"lost road");
        check(!contains(CART.above(10))&&!contains(CART.below(3))&&!contains(new BlockPos(X-1,Y,Z)),"overreach");
        paint(QuarryCheck::place);
        check(grid.get(CASK)==AIR&&grid.get(CASK.above())==AIR&&grid.get(PLATE)==AIR,"buried sign/barrel");
        check(grid.get(CASK.above().north())==WALL&&grid.get(PLATE.south())==TIMBER,"unsupported signs");
        for(int i=0;i<=LAST;i++){
            var restored=Map.copyOf(grid);
            check(stage(restored::get)==i,"bad checkpoint "+i);
            for(int u=2;u<=4;u++)for(int h=Y;h<Y+3;h++){
                var at=new BlockPos(X+u,h,Z+6);
                check(gate(at)&&grid.get(at)==(i<LAST?GATE:AIR),"gate "+at);
                check(stage(p->p.equals(at)?null:grid.get(p))==-1,"partial gate");
            }
            for(int x=X+1;x<=X+7;x++){
                var at=new BlockPos(x,Y,TRACK);
                check(stage(p->p.equals(at)?STONE:grid.get(p))==-1,"blocked track");
                check(stage(p->p.equals(at.above())?STONE:grid.get(p))==-1,"blocked load");
            }
            check(truck(cart(i))&&truck(cart(i).above())&&!truck(cart(i).east())&&!truck(cart(i).above(2)),"aim");
            walk(15,8,-1,0,13);walk(2,8,1,0,13);
            if(i==LAST)break;
            double x=cart(i).getX()+2.5,z=TRACK+.5;
            check(behind(i,x,Y,z)&&!behind(i,x,Y+1,z)&&!behind(i,x,Y,z+1.5)
                    &&!behind(i,x-3,Y,z)&&!behind(i,x+3,Y,z)&&!behind(i+1,x,Y,z),"push reach");
            var extra=cart(i+1);
            check(stage(p->p.equals(extra)?COPPER:p.equals(extra.above())?LOAD:grid.get(p))==-1,"second cart");
            advance(QuarryCheck::place,i);
        }
        for(int u=3;u<=4;u++){walk(u,10,0,-1,10);walk(u,0,0,1,10);}
        check(grid.get(CASK)==AIR&&stage(grid::get)==LAST,"clobbered inventory");
        try{advance(QuarryCheck::place,LAST);throw new AssertionError("repeated");}catch(IllegalArgumentException expected){}
        System.out.println("QuarryCheck "+checks+" checks, 4 checkpoints, east return + north exit");
    }
}

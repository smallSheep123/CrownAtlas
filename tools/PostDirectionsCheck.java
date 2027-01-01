package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.PostDirections.Place.*;
import static cn.crownatlas.PostDirections.Reply.*;

/** Local desk bearings. No player, world, discovered pages or server needed. */
public final class PostDirectionsCheck {
    private static int checks,angles;
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
        checks++;
    }
    private static void destination(PostDirections.Place place,String key,int x,int y,int z){
        check(place.key().equals(key)&&place.pos().equals(new BlockPos(x,y,z)),"public point "+key);
        var feet=new Vec3(x+.5,y,z+.5);
        var far=feet.add(1200,0,0);
        var guide=new PostDirections();
        check(guide.choose(place,far)==POINT&&guide.current()==place&&place.metres(far)==1200,"last valid metre");
        check(guide.tick(far,false)==null&&guide.current()==place,"radius inclusive");
        check(guide.tick(far.add(.001,0,0),false)==null&&guide.current()==null,"outside region");
        check(guide.choose(place,far.add(.001,0,0))==IGNORE&&guide.current()==null,"too remote");
        check(guide.choose(place,feet.add(0,6.01,0))==POINT&&guide.current()==place,"different floor");
        check(guide.tick(feet.add(6.01,0,0),false)==null&&guide.current()==place,"outside arrival radius");
        check(guide.tick(feet.add(0,6,0),false)==place&&guide.current()==null&&
                guide.tick(feet,false)==null,"arrival once");
        check(guide.choose(place,feet.add(6,0,0))==ARRIVE&&guide.current()==null,"asked nearby");
        check(guide.choose(place,far)==POINT&&guide.choose(place,far)==CANCEL&&guide.current()==null,"toggle");
        check(guide.choose(place,far)==POINT&&guide.tick(feet,true)==null&&guide.current()==null,
                "transport or death wins over arrival");
        check(guide.choose(place,far)==POINT&&guide.tick(null,false)==null&&guide.current()==null,"world exit");
        check(guide.choose(place,new Vec3(Double.NaN,y,z))==IGNORE&&guide.current()==null,"bad coordinates");
    }
    private static void edge(){
        check(PostDirections.edge(64,0,0)==null&&PostDirections.edge(64,Double.NaN,0)==null,"undefined bearing");
        for(int width:new int[]{64,80,96,114,132})for(int angle=0;angle<360;angle++){
            double a=Math.toRadians(angle),x=Math.sin(a),z=-Math.cos(a);
            var e=PostDirections.edge(width,x,z);
            check(e!=null&&Math.abs(e.x())<=width/2-6&&Math.abs(e.y())<=width/2-6,"kept inside");
            check(Math.abs(e.x())>=13||e.y()>=16-width/2,"clear of north");
            check(e.x()*x+e.y()*z>width/2.-17&&Math.abs(e.x()*z-e.y()*x)<.72,"correct edge bearing");
            check(e.equals(PostDirections.edge(width,1200*x,1200*z)),"bearing does not reveal range on paper");
            angles++;
        }
    }
    public static void main(String... args){
        check(PostDirections.Place.values().length==10,"destinations are a closed list");
        for(var k:MarchDelivery.Kind.values()){
            if(MarchDelivery.Kind.coach(k.stall)){
                check(k==MarchDelivery.Kind.CANVAS&&Waystation.id(158,3).equals(k.stall)&&
                        Waystation.Board.at(158,3).here()!=null,"canvas at White Sail coach");
                continue;
            }
            var seller=CounterFolk.member(k.stall);
            var stand=CounterRoute.at(seller).stops()[seller.counter()];
            destination(k==MarchDelivery.Kind.SEED?SEED:PAD,k.key,stand.x(),stand.y(),stand.z());
        }
        destination(GRAIN,"grain",4,83,45);
        destination(INN,"inn",-23,82,17);
        destination(STABLE,"stable",3,79,-115);
        destination(POST,"post",133,84,-3);
        destination(SMITH,"smith",-109,114,-783);
        destination(ALLEY,"alley",739,70,96);
        destination(REEDINN,"reedinn",818,69,29);
        var inn=new HouseholdPlan(3);
        check(REEDINN.pos().equals(new BlockPos(inn.lot.doorX(),inn.floor,inn.lot.doorZ())),"real Reed front door");
        destination(HOME,"home",-13,83,47);
        var guide=new PostDirections();
        var green=new Vec3(.5,83,45.5);
        check(guide.choose(STABLE,green)==POINT&&guide.choose(SMITH,green)==POINT&&guide.current()==SMITH,"one choice");
        check(guide.choose(null,green)==IGNORE&&guide.current()==SMITH,"invalid choice");
        check(guide.choose(ALLEY,new Vec3(-500,70,96))==IGNORE&&guide.current()==SMITH,"preserve earlier bearing");
        guide.clear();
        check(guide.current()==null&&guide.tick(green,false)==null,"manual pin or coach stand");
        edge();
        System.out.println("POST_DIRECTIONS_OK checks="+checks+" destinations=10 angles="+angles);
    }
}

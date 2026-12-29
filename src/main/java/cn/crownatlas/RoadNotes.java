package cn.crownatlas;

import java.util.*;
import static java.lang.Math.*;
import static cn.crownatlas.Routes.*;

/**
 * Gate-to-gate chainage, in blocks along the existing rounded road plan.
 * No game classes. Record candidates while tracing the original survey.
 * Do not ask the atlas about a roadside foundation until the graph is built.
 */
final class RoadNotes {
    private final Map<Marker,Slot> index=new HashMap<>();

    record Destination(Town town,int distance){
        String title(){
            if(!town.name().isBlank())return town.name();
            return switch(town.kind()){
                case 0 -> SettlementPlan.Scale.VILLAGE.label;
                case 1 -> SettlementPlan.Scale.BOROUGH.label;
                case 2 -> SettlementPlan.Scale.MARKET.label;
                case 3 -> SettlementPlan.Scale.PORT.label;
                default -> CityPlan.rank(town.id()).label;
            };
        }
        String coords(){return town.name().isBlank()?town.x()+","+town.z():"";}
        String line(boolean left){return left?"← "+title():title()+" →";}
        String length(){return distance+"格";}
    }

    record Board(Marker marker,Leg tangent,double station,double length,Destination left,Destination right){
        int x(int u,int v){return marker.x()+DZ[marker.dir()]*u+DX[marker.dir()]*v;}
        int z(int u,int v){return marker.z()-DX[marker.dir()]*u+DZ[marker.dir()]*v;}
        // Atlas.along and the placement slots retain their original origin
        // at the edge of the exterior road. Displayed distances begin at the sill.
        double roadOffset(){return tangent.offset()+tangent.len();}
        int ground(){return Atlas.at(marker.x(),marker.z()).y();}
        int reader(){return marker.type()==KING?4:3;}

        boolean safe(){
            var m=marker;
            var tile=Atlas.tile(m.x(),m.z());
            // Relic yards stop at 23 blocks and junction signs at 33.
            // Keep the board and both sight lines outside their bounds.
            for(var plot:tile.banks){
                if(max(abs(plot.x()-m.x()),abs(plot.z()-m.z()))<=52||
                   max(abs(plot.footX()-m.x()),abs(plot.footZ()-m.z()))<=37)return false;
            }
            for(var t:tile.towns)
                if(max(abs(t.x()-m.x()),abs(t.z()-m.z()))<=t.edge()+28)return false;
            for(var other:tile.markers)
                if(other!=m&&max(abs(other.x()-m.x()),abs(other.z()-m.z()))<12)return false;
            int h=ground();
            var middle=Atlas.at((int)round(tangent.b().x()),(int)round(tangent.b().z()));
            if(!middle.road()||middle.route()!=m.type()||middle.water()||middle.span()||middle.quay()||
               middle.spur()||middle.reserved()||abs(middle.along()-roadOffset())>4)return false;
            for(int v=-1;v<=0;v++)for(int u=-2;u<=2;u++){
                var c=Atlas.at(x(u,v),z(u,v));
                if(c.route()!=m.type()||c.road()||c.dist()<WIDTH[m.type()]+.25||c.dist()>=8.15||
                   c.water()||c.reserved()||c.spur()||c.span()||c.quay()||abs(c.y()-h)>1)return false;
                if(v==0&&abs(u)<=1&&c.y()>h)return false;
            }
            for(int v=1;v<=reader();v++){
                var c=Atlas.at(x(0,v),z(0,v));
                if(c.water()||c.span()||c.spur()||c.quay()||c.reserved()||abs(c.y()-h)>1||
                   v==reader()&&(!c.road()||c.route()!=m.type()))return false;
            }
            return true;
        }
    }

    // One slot chooses one existing post. The winner is shared with all
    // neighbouring chunks so even the two halves of a corner agree.
    private static final class Slot {
        final List<Board> options=new ArrayList<>(4);
        private volatile boolean ready;
        private Board chosen;
        Board choice(){
            if(!ready)synchronized(this){
                if(!ready){
                    for(var board:options)if(board.safe()){
                        chosen=board;break;
                    }
                    ready=true;
                }
            }
            return chosen;
        }
    }

    final class Road {
        private final Town from,to;
        private final int depart,arrive;
        private final double total,first,gap,reach;
        private final Slot[] slots;

        Road(Town a,int ad,Town b,int bd,double length){
            depart=a.approach(ad);arrive=b.approach(bd);
            from=a;to=b;total=length;
            int count=length<1200?1:1+(int)round((length-340)/860);
            first=count==1?length*.5:170;
            gap=count==1?length:(length-first*2)/(count-1);
            // A short link has one sign slot; any sound post away from
            // the endpoints is useful, even if a shelter occupies the centre.
            reach=count==1?length:min(328,(gap-245)*.5);
            slots=new Slot[count];
        }

        void offer(Marker m,Leg leg,double station){
            // Retain each full stone shelter and keep a margin at the gate.
            if(m.type()==KING&&m.variant()%3==0||station<90||total-station<90)return;
            int i=(int)round((station-first)/gap);
            if(i<0||i>=slots.length)return;
            double target=first+i*gap,delta=abs(station-target);
            if(delta>reach)return;
            // While looking at the board the reader faces -normal. The
            // right-hand direction in world X,Z is (normal.z,-normal.x).
            boolean forwardRight=leg.dx()*DZ[m.dir()]-leg.dz()*DX[m.dir()]>0;
            // Split the sub-block rounding remainder evenly, then round one
            // side and take the complement. Worst error per side is 0.75.
            int span=(int)round(total),backBlocks=(int)round(station+(span-total)*.5);
            var back=new Destination(from,backBlocks+depart);
            var next=new Destination(to,span-backBlocks+arrive);
            var b=new Board(m,leg,station+depart,total+depart+arrive,forwardRight?back:next,forwardRight?next:back);
            var slot=slots[i];
            if(slot==null)slots[i]=slot=new Slot();
            int at=0;
            while(at<slot.options.size()&&abs(slot.options.get(at).roadOffset()-target)<=delta)at++;
            slot.options.add(at,b);
            index.put(m,slot);
        }
    }

    Road start(int type,Town a,int ad,Town b,int bd,double length){
        return (type==KING||type==CART)&&length>=280?new Road(a,ad,b,bd,length):null;
    }
    Board at(Marker marker){
        var slot=index.get(marker);
        var result=slot==null?null:slot.choice();
        return result!=null&&result.marker.equals(marker)?result:null;
    }
}

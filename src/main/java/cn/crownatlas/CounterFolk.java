package cn.crownatlas;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import static cn.crownatlas.CityForum.Stall.*;

/** The seller's identity follows the city and the actual stand. The number
 * is a portrait key, never an entity id or a save slot. All data is shared
 * by the simulation and renderer; no client code is loaded here. */
final class CounterFolk {
    private CounterFolk(){}
    enum Craft { SCALE, FORGE, FINE, CLERK, CLOTH, COLD, GARDEN }
    record Member(String id,String stem,int number,int town,int index,CityForum.Stall trade,
                  int side,int start,int end,int work,int rain){
        Member(int number,int town,int index,CityForum.Stall trade,int side,int start,int end,int work,int rain){
            this("stall/"+town+"/"+index,"stall."+town+"."+index,number,town,index,trade,side,start,end,work,rain);
        }
        Craft craft(){
            return switch(trade){
                case SALT,SPICES,AMBER,BALANCE -> Craft.SCALE;
                case TOOLS,TIMBER,ORE -> Craft.FORGE;
                case FLETCHER,CANDLES -> Craft.FINE;
                case BOOKS,SCRIBE,NAVIGATOR -> Craft.CLERK;
                case DYER,LOOM,FLAGS,FELT -> Craft.CLOTH;
                case FISH,ICE -> Craft.COLD;
                case GRAIN,HERBS,PRODUCE,HONEY -> Craft.GARDEN;
            };
        }
        Item hand(Wayfarer.Activity mode){
            if(mode!=Wayfarer.Activity.WORK)return Items.AIR;
            // Small hand pieces. No full workbench, loose weapon, wearable
            // or emitters, and nothing left raised in the conversation view.
            return switch(trade){
                case BALANCE -> Items.GOLD_NUGGET;
                case SALT -> Items.SUGAR;
                case AMBER -> Items.HONEYCOMB;
                case SPICES -> Items.COCOA_BEANS;
                case TOOLS -> Items.AIR; // Hammer fitted to the wrist by CounterTools.
                case TIMBER -> Items.STICK;
                case ORE -> Items.RAW_IRON;
                case FLETCHER -> Items.FEATHER;
                case CANDLES -> Items.CANDLE;
                case BOOKS -> Items.PAPER;
                case SCRIBE -> Items.FEATHER;
                case NAVIGATOR -> Items.COMPASS;
                case DYER -> Items.PURPLE_DYE;
                case LOOM -> Items.STRING;
                case FLAGS -> Items.RED_DYE;
                case FELT -> Items.WHITE_WOOL;
                case FISH -> Items.COD;
                case ICE -> Items.ICE;
                case GRAIN -> Items.WHEAT;
                case HERBS -> Items.FERN;
                case PRODUCE -> Items.CARROT;
                case HONEY -> Items.HONEY_BOTTLE;
            };
        }
        int far(){return end-start;}
        int counter(){return work-start;}
        boolean roof(){return rain!=9;}
        int wet(){return roof()?far()+1:counter();}
        int slot(){return Math.floorMod(number*7,20);}
        boolean closed(long tick){
            int morning=switch(trade){
                case FISH,ICE,GRAIN,PRODUCE -> 0;
                case BOOKS,SCRIBE,AMBER,NAVIGATOR -> 1020;
                default -> 340;
            };
            int evening=switch(trade){
                case CANDLES,HONEY,FLAGS -> 12550;
                case FISH,ICE,TIMBER -> 10300;
                default -> 11500;
            };
            return tick<morning+(number*113)%335||tick>=evening-(number*71)%395;
        }
        int next(int node){
            if(node==far())return 0;
            if(node==counter())return far();
            return counter();
        }
        int pause(int node){
            if(node==counter())return 148+(number*131)%142;
            return node==0?68+number*37%71:43+number*13%64;
        }
        Wayfarer.Activity at(int node){
            return node==counter()?Wayfarer.Activity.WORK:Wayfarer.Activity.IDLE;
        }
    }
    // Surveyed local U follows the street out of the square. The two
    // walkable flanks are V = +2 and -2. Only 11 aisles admit a step into
    // a real roof at V = +/-1. Nine means no recess, never an extra column.
    static final List<Member> ALL=List.of(
        new Member(1,2,0,FLETCHER,2,-3,2,1,9),
        new Member(2,2,1,TOOLS,2,-2,2,1,9),
        new Member(3,2,2,BALANCE,2,-3,3,2,9),
        new Member(4,19,0,BALANCE,-2,-2,2,2,9),
        new Member(5,19,1,SALT,2,-3,3,0,9),
        new Member(6,37,0,SCRIBE,2,-2,3,-1,-1),
        new Member(7,37,1,DYER,2,-3,3,0,1),
        new Member(8,37,2,LOOM,2,-3,3,0,9),
        new Member(9,39,0,TOOLS,2,-2,2,1,9),
        new Member(10,39,1,PRODUCE,2,-2,3,-2,9),
        new Member(11,39,2,GRAIN,2,-2,2,1,9),
        new Member(12,40,0,ICE,2,-3,2,0,9),
        new Member(13,40,1,FISH,2,-3,2,2,-2),
        new Member(14,50,0,AMBER,2,-3,3,0,9),
        new Member(15,53,0,HERBS,-2,-3,2,1,9),
        new Member(16,76,0,BALANCE,-2,-3,3,2,9),
        new Member(17,76,1,ORE,-2,-3,3,-1,9),
        new Member(18,76,2,TOOLS,-2,-3,3,1,0),
        new Member(19,77,0,ORE,-2,-3,3,-1,9),
        new Member(20,77,1,BALANCE,-2,-3,2,2,9),
        new Member(21,86,0,BOOKS,2,-3,2,2,9),
        new Member(22,86,1,CANDLES,-2,-2,3,1,9),
        new Member(23,86,2,HERBS,-2,-2,3,1,9),
        new Member(24,94,0,TIMBER,2,-3,3,2,9),
        new Member(25,94,1,FISH,2,-3,3,2,-2),
        new Member(26,94,2,FELT,2,-3,3,1,9),
        new Member(27,104,0,HONEY,-2,-3,2,1,9),
        new Member(28,104,1,CANDLES,-2,-3,3,1,9),
        new Member(29,105,0,SALT,2,-3,3,0,9),
        new Member(30,105,1,ICE,2,-3,3,0,9),
        new Member(31,105,2,FISH,2,-3,3,2,-2),
        new Member(32,107,0,LOOM,2,-3,3,0,9),
        new Member(33,107,1,DYER,-2,-3,3,0,9),
        new Member(34,115,0,GRAIN,2,-3,3,1,9),
        new Member(35,129,0,SCRIBE,2,-3,3,-1,-1),
        new Member(36,129,1,BOOKS,2,-2,3,2,9),
        new Member(37,130,0,FLETCHER,2,-3,3,1,9),
        new Member(38,135,0,FELT,2,-3,3,1,9),
        new Member(39,139,0,HONEY,-2,-3,3,1,9),
        new Member(40,142,0,SCRIBE,2,-2,3,-1,-1),
        new Member(41,142,1,BALANCE,-2,-3,3,2,9),
        new Member(42,144,0,BOOKS,2,-2,2,2,9),
        new Member(43,144,1,NAVIGATOR,-2,-2,2,-1,9),
        new Member(44,153,0,FLAGS,-2,-3,2,0,-1),
        new Member(45,163,0,NAVIGATOR,-2,-3,3,-1,9),
        new Member(46,163,1,LOOM,2,-3,2,0,9),
        new Member(47,163,2,FLAGS,-2,-3,3,0,0),
        new Member(48,164,0,AMBER,2,-3,2,0,9),
        new Member(49,164,1,FELT,2,-3,3,1,9),
        new Member(50,164,2,SPICES,-2,-3,3,1,-1));
    private static final Map<String,Member> identities=index();
    private static Map<String,Member> index(){
        var byId=new HashMap<String,Member>();
        for(var m:ALL)if(byId.put(m.id,m)!=null)throw new IllegalStateException(m.id);
        return Map.copyOf(byId);
    }
    static Member member(String identity){
        return identity.startsWith("stall/")?identities.get(identity):null;
    }
}

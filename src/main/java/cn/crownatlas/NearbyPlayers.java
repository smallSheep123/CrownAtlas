package cn.crownatlas;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.List;
import java.util.function.ToDoubleFunction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** Broad phase only, valid during the current level's population/crew update.
 * Every caller still checks live coordinates, sight, role and spectator rules.
 * Never use this for accepting orders, paying a player or changing ownership. */
final class NearbyPlayers<P> implements AutoCloseable {
    static final int FIRST=8;
    private static final ThreadLocal<NearbyPlayers<ServerPlayer>> LOCAL=
            ThreadLocal.withInitial(NearbyPlayers::new);
    private final Long2ObjectOpenHashMap<Cell> cells=new Long2ObjectOpenHashMap<>();
    private final ArrayList<Cell> pool=new ArrayList<>();
    private long[] coordinates=new long[0];
    private List<P> current;
    private int used,count;
    private ServerLevel owner;

    static NearbyPlayers<ServerPlayer> open(ServerLevel level){
        var all=level.players();
        if(all.size()<FIRST)return null;
        var view=LOCAL.get();
        if(view.owner!=null)return null;
        view.owner=level;
        try{
            view.bind(all,ServerPlayer::getX,ServerPlayer::getZ);
            return view;
        }catch(RuntimeException|Error error){view.count=-1;view.close();throw error;}
    }
    static List<ServerPlayer> around(ServerLevel level,double x,double z){
        var all=level.players();
        if(all.size()<FIRST)return all;
        var view=LOCAL.get();
        if(view.owner!=level||view.current!=all||view.count!=all.size())return all;
        return view.at(x,z);
    }

    // A 256 m cell can be reached from any point up to 128 m past its
    // boundary. This covers 117 m admission, a 6 m pack train and 5 m of
    // same-tick movement. Direct queries read one list, in world order.
    private static long key(int x,int z){return (long)x<<32|(z&0xffffffffL);}
    // Only cell numbers and positions in the current player list survive.
    // A reconnect or dimension change never reuses an entity reference.
    private final class Cell extends AbstractList<P> {
        final IntArrayList ids=new IntArrayList(2);
        @Override public int size(){return current==null?0:ids.size();}
        @Override public P get(int i){return current.get(ids.getInt(i));}
    }
    boolean bind(List<P> players,ToDoubleFunction<P> x,ToDoubleFunction<P> z){
        current=players;
        int size=players.size();
        boolean changed=count!=size;
        if(coordinates.length<size)coordinates=new long[size*2];
        for(int i=0;i<size;i++){
            var p=players.get(i);
            long k=key(((int)Math.floor(x.applyAsDouble(p))-128)>>8,
                    ((int)Math.floor(z.applyAsDouble(p))-128)>>8);
            if(coordinates[i]!=k){coordinates[i]=k;changed=true;}
        }
        if(!changed)return false;
        count=size;
        for(int i=0;i<used;i++)pool.get(i).ids.clear();
        cells.clear();
        used=0;
        for(int i=0;i<count;i++)add(i,(int)(coordinates[i]>>32),(int)coordinates[i]);
        return true;
    }
    private void add(int slot,int a,int b){
        for(int i=a;i<=a+1;i++)for(int j=b;j<=b+1;j++){
            long key=key(i,j);
            var bucket=cells.get(key);
            if(bucket==null){
                if(used==pool.size())pool.add(new Cell());
                bucket=pool.get(used++);
                cells.put(key,bucket);
            }
            bucket.ids.add(slot);
        }
    }
    List<P> at(double x,double z){
        if(current==null)return List.of();
        var found=cells.get(key((int)Math.floor(x)>>8,(int)Math.floor(z)>>8));
        return found==null?List.of():found;
    }
    @Override public void close(){
        owner=null;current=null;
    }
}

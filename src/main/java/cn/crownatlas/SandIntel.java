package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.util.List;
import java.util.Locale;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

/** A single dated observation on a personal chart. No live link to the
 * battlefield, no target coordinates, troop counts or entitlement to a fare. */
record SandIntel(Source source,News news,long heard,int west,int south){
    enum Source { COACH, FLAG, GLASS }
    enum News { MARCH, MUSTER, BATTLE, WHEAT, COPPER, DRAW, PACT }
    static final String KEY="journey.crownatlas.sand.intel.";

    SandIntel {
        if(source==null||news==null||heard<0||
                news==News.MARCH&&source!=Source.COACH||
                source==Source.GLASS&&news!=News.MUSTER&&news!=News.BATTLE)
            throw new IllegalArgumentException("bad field note");
        boolean priced=source==Source.COACH&&(news==News.WHEAT||news==News.COPPER||news==News.DRAW||news==News.PACT);
        if(priced?(west<=0||south<=0):(west!=0||south!=0))
            throw new IllegalArgumentException("unheard fare");
    }
    static SandIntel coach(Phase phase,int winner,long at,int west,int south){
        return phase==Phase.TRUCE?new SandIntel(Source.COACH,result(winner),at,west,south):
                new SandIntel(Source.COACH,stage(phase),at,0,0);
    }
    static SandIntel flag(Phase phase,int winner,long at){
        return new SandIntel(Source.FLAG,phase==Phase.TRUCE?result(winner):stage(phase),at,0,0);
    }
    static SandIntel glass(Phase phase,long at){
        return new SandIntel(Source.GLASS,stage(phase),at,0,0);
    }
    private static News stage(Phase phase){
        return switch(phase){
            case PEACE->News.MARCH;
            case STANDOFF->News.MUSTER;
            case WAR->News.BATTLE;
            case TRUCE->throw new IllegalArgumentException("missing result");
        };
    }
    private static News result(int winner){
        return switch(winner){
            case 1->News.WHEAT;
            case 2->News.COPPER;
            case 0->News.DRAW;
            default->throw new IllegalArgumentException("invalid banner");
        };
    }
    long minutes(long now){return now<=heard?0:(now-heard)/1200;}
    List<Component> lines(long now){
        long age=minutes(now);
        var time=age==0?Component.translatable(KEY+"now"):Component.translatable(KEY+"ago",age);
        var header=Component.translatable(KEY+source.name().toLowerCase(Locale.ROOT),time);
        var line=Component.translatable(KEY+news.name().toLowerCase(Locale.ROOT));
        if(west>0)line.append("  ").append(Component.translatable(KEY+"fare",west,south));
        return List.of(header,line);
    }
    CompoundTag save(){
        var t=new CompoundTag();
        t.putInt("v",1);
        t.putString("source",source.name());t.putString("news",news.name());t.putLong("heard",heard);
        t.putInt("west",west);t.putInt("south",south);
        return t;
    }
    static SandIntel read(Tag raw){
        if(!(raw instanceof CompoundTag t)||t.size()!=6||!t.contains("v",Tag.TAG_INT)||t.getInt("v")!=1||
                !t.contains("source",Tag.TAG_STRING)||!t.contains("news",Tag.TAG_STRING)||
                !t.contains("heard",Tag.TAG_LONG)||!t.contains("west",Tag.TAG_INT)||!t.contains("south",Tag.TAG_INT))
            return null;
        try{
            return new SandIntel(Source.valueOf(t.getString("source")),News.valueOf(t.getString("news")),
                    t.getLong("heard"),t.getInt("west"),t.getInt("south"));
        }catch(IllegalArgumentException corrupt){return null;}
    }
}

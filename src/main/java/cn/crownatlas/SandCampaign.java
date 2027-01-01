package cn.crownatlas;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import static cn.crownatlas.SandFront.*;

/** One contested road. Keep only the unbroken victories which can actually
 * bring a relief column. A negotiated peace, draw or relief battle ends it. */
record SandCampaign(Result last,Result prior){
    record Result(UUID field,long began,long ended,int winner){
        Result {
            if(!Freight.carrier(field)||began<0||began>=Long.MAX_VALUE-MUSTER-BATTLE-REST||
                    ended<began+MUSTER||ended>began+MUSTER+BATTLE||winner<1||winner>2)
                throw new IllegalArgumentException("invalid Sandford result");
        }
        CompoundTag write(){
            var t=new CompoundTag();
            t.putUUID("field",field);t.putLong("began",began);
            t.putLong("ended",ended);t.putInt("winner",winner);
            return t;
        }
        static Result read(CompoundTag t){
            return new Result(t.getUUID("field"),t.getLong("began"),t.getLong("ended"),t.getInt("winner"));
        }
        boolean permits(UUID next,long at){return !field.equals(next)&&at>=ended+REST;}
    }

    SandCampaign {
        if(last==null||prior!=null&&(prior.winner!=last.winner||!prior.permits(last.field,last.began)))
            throw new IllegalArgumentException("unrelated Sandford victories");
    }
    boolean permits(UUID next,long at){
        return last.permits(next,at)&&(prior==null||prior.permits(next,at));
    }
    boolean doubled(){return prior!=null;}

    static SandCampaign after(SandCampaign old,UUID field,long began,long ended,int winner){
        if(winner==0||old!=null&&old.doubled())return null;
        return new SandCampaign(new Result(field,began,ended,winner),
                old!=null&&old.last.winner==winner?old.last:null);
    }
    CompoundTag write(){
        var t=new CompoundTag();
        t.put("latest",last.write());
        if(prior!=null)t.put("prior",prior.write());
        return t;
    }
    static SandCampaign read(CompoundTag t){
        return new SandCampaign(Result.read(t.getCompound("latest")),
                t.contains("prior")?Result.read(t.getCompound("prior")):null);
    }
}

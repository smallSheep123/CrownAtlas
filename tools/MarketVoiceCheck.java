package cn.crownatlas;

import static cn.crownatlas.MarketLife.Job.*;

/** Independent timing and distance checks. The live route verifies real
 * work sites, the client's sound request and the smith conversation. */
public final class MarketVoiceCheck {
    private static void require(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    public static void main(String[] args){
        int hits=0,sites=0;
        for(var r:MarketLife.workers()){
            var j=MarketLife.job(r.id());
            int last=-1000,count=0;
            for(int t=-1;t<j.counter;t++){
                boolean cue=MarketVoice.beat(j,t);
                if(j==SMITH)require(cue==(t>=0&&t%35==27),"smith downstroke "+t);
                if(!cue)continue;
                require(t-last>=26&&t>12,"overlap "+j);
                switch(j){
                    case TAILOR -> require(Math.sin((t+2)*.32)>.98,"shears");
                    case FLETCHER -> require(Math.sin(t*.21)<-.98,"feather");
                    case SCRIBE -> require(Math.sin((t+6)*.12)>.98,"paper");
                    default -> require(j==SMITH,"unexpected job");
                }
                last=t;count++;
            }
            if(j==WATCH||j==PORTER){
                require(count==0&&MarketVoice.gain(j,1)==0,"silent actor");continue;
            }
            require(count>0&&count<=4,"cadence "+j+" "+count);
            float v=MarketVoice.gain(j,0);
            require(v>0&&v<=.32f,"level");
            for(int i=1;i<=160;i++){
                double d=i*.1;
                float next=MarketVoice.gain(j,d*d);
                require(next>=0&&next<=v,"attenuation");
                v=next;
            }
            require(v==0&&MarketVoice.gain(j,Double.NaN)==0,"out of range");
            System.out.println("VOICE_JOB role="+j+" hits="+count+" pause="+j.counter+" last="+last);
            hits+=count;sites++;
        }
        require(sites==4,"not all work sites");
        System.out.println("VOICE_CHECK sites="+sites+" impacts="+hits+" silent=2");
    }
}

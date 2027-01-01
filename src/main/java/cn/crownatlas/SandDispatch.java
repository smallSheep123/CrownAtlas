package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import static cn.crownatlas.Waystation.msg;

/** The local coachman reports the shared road at the time of the question.
 * No quote reserves a seat or a fare, or asks the battlefield to load. */
final class SandDispatch {
    private SandDispatch(){}
    static boolean serves(int from,int to){
        return switch(from){
            case 115->to==107||to==123;
            case 123->to==115||to==134;
            case 134->to==123||to==135;
            case 135->to==134||to==136;
            default->false;
        };
    }
    private static final String KEY="sand.news.";
    record Report(Component news,int west,int south){
        Component fares(){return msg(KEY+"fare",west,south);}
    }
    private static long seconds(long ticks){return 1+(ticks-1)/20;}
    static Report report(SandFront f,long now){
        if(f==null||f.locked()||now<0||now<f.tick())return null;
        // A question can precede end-of-tick settlement. Don't repeat an
        // expired discount or attribute casualties to a future round.
        if(f.phase()==Phase.PEACE?now>=f.musterAt():f.remaining(now)==0)return null;
        if(f.phase()==Phase.WAR&&!f.signalWindow(now))return null;
        Component news=switch(f.phase()){
            case PEACE->msg(KEY+"march",seconds(f.musterAt()-now));
            case STANDOFF->msg(KEY+"muster",seconds(f.remaining(now)));
            case WAR->msg(KEY+"battle",f.alive(1),f.alive(2));
            case TRUCE->f.agreed()?SandColors.msg("pact.news"):msg(KEY+(f.owner()==1?"wheat":f.owner()==2?"copper":"draw"));
        };
        return new Report(news,Waystation.sandQuote(134,123,f,now),Waystation.sandQuote(134,135,f,now));
    }
    static void answer(ServerPlayer p){
        var l=p.serverLevel();
        var f=RoadCamp.single(l)&&l.players().get(0)==p?SandFront.get(l):null;
        long now=l.getGameTime();
        var r=report(f,now);
        p.displayClientMessage(r==null?msg(KEY+"unknown"):r.news(),false);
        if(r!=null){
            p.displayClientMessage(r.fares(),false);
            SandWagon.brief(p,f);
            SandColors.describeRelief(p,f);
            if(r.west()>0&&r.south()>0)SurveyWalk.learn(p,f.agreed()?
                    new SandIntel(SandIntel.Source.COACH,SandIntel.News.PACT,now,r.west(),r.south()):
                    SandIntel.coach(f.phase(),f.owner(),now,r.west(),r.south()));
        }
    }
}

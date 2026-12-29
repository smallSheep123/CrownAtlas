package cn.crownatlas;

import java.util.UUID;
import static cn.crownatlas.ShoreShift.Step.*;

/** Deterministic presentation checks. No dependency on the ledger or game. */
public final class ShoreShiftCheck {
    private static final UUID HULL=new UUID(402,202);
    private static int runs;
    private static void check(boolean test){if(!test)throw new AssertionError("shore shift "+runs);}
    private static void journey(int n,boolean unload,boolean together,boolean release){
        var s=new ShoreShift();
        int registered=0,crossings=0,rail=0;
        for(int i=0;i<1500;i++){
            if(!unload){
                if(together)registered=n;
                else if(registered<n&&i%95==40)registered++;
                s.see(HULL,10,false,registered,0);
            }else{
                if(i>40&&s.step==AT_RAIL&&registered<n&&i%80==45)registered=together?n:registered+1;
                s.see(HULL,10,true,n-registered,registered);
            }
            if(s.carrying){
                check(registered>0&&(unload?registered>=crossings:registered>=rail));
                check(s.rail()!=unload);
            }
            if(s.step==BACK)crossings++;
            if(s.step==OUT)rail++;
            s.stood();
            if(unload&&release&&registered==n){
                for(int k=0;k<700;k++){
                    s.gone();
                    if(s.step==BACK)crossings++;
                    if(s.step==OUT)rail++;
                    s.stood();
                }
                break;
            }
        }
        check(!s.carrying&&!s.active()&&rail==n&&crossings==n);
        runs++;
    }
    public static void main(String[] args){
        for(int start=0;start<6;start++)for(int n=start+1;n<=6;n++){
            var s=new ShoreShift();
            // The worker is talking or has not spawned. No observed arrival
            // before unloading and settling. Earlier deliveries predate reload.
            for(int i=start+1;i<=n;i++){
                s.received(HULL,5,i);
                s.received(HULL,5,i);
            }
            int trips=0;
            for(int i=0;i<600;i++){
                s.gone();
                if(s.step==BACK&&s.carrying)trips++;
                s.stood();
            }
            check(!s.active()&&!s.carrying&&trips==n-start);
            s.received(HULL,5,n);
            check(!s.active());
            var fresh=new ShoreShift();
            fresh.see(HULL,5,true,0,n);
            check(!fresh.active());
            runs++;
        }
        for(int n=1;n<=6;n++)for(boolean batch:new boolean[]{false,true}){
            journey(n,false,batch,false);journey(n,true,batch,false);journey(n,true,batch,true);
        }
        for(int cut=0;cut<100;cut++){
            var s=new ShoreShift();
            for(int k=0;k<cut;k++){s.see(HULL,1,false,4,0);s.stood();}
            for(int k=0;k<80;k++){s.gone();check(!s.rail());s.stood();}
            check(!s.active()&&!s.carrying);
            s.see(HULL,2,false,0,0);
            check(!s.active());
            s.see(HULL,2,false,1,0);
            check(s.active());
            runs++;
        }
        System.out.println("ShoreShiftCheck pass cases="+runs);
    }
}

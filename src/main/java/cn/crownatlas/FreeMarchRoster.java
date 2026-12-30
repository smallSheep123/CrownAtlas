package cn.crownatlas;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import static cn.crownatlas.EscortLedger.*;

/** A view of existing hires, never another purse, contract or save.
 * The issue number prevents the previous occupant of a slot from hurting
 * the new recruit if a death, a purchase and a late callback share a tick. */
final class FreeMarchRoster {
    record Hire(UUID owner,int slot,int issue) {
        Hire {
            if(owner==null||slot<0||slot>=GUARDS||issue<1||issue>MAX_ISSUE)
                throw new IllegalArgumentException("invalid hire");
        }
        UUID walkId(){
            return UUID.nameUUIDFromBytes(("crownatlas/free/"+owner+"/"+slot+"/"+issue)
                    .getBytes(StandardCharsets.UTF_8));
        }
    }
    enum Change { NONE, WOUNDED, DEAD }

    private final VoyageBook book;
    final Company company;
    private FreeMarchRoster(VoyageBook book,Company c){this.book=book;company=c;}

    private static boolean idle(VoyageBook book,Company c){
        return !book.locked()&&c!=null&&book.escorts.live(c.owner)==c&&
                !c.active()&&c.run==null&&book.contract(c.owner)==null&&!c.owner.equals(book.packWork.helper());
    }
    static FreeMarchRoster start(VoyageBook book,UUID owner,long revision){
        var c=book.escorts.live(owner);
        return idle(book,c)&&c.count()>0&&c.revision==revision&&revision<=MAX_REVISION-GUARDS?
                new FreeMarchRoster(book,c):null;
    }
    boolean canWalk(){
        return idle(book,company)&&company.count()>0&&company.revision<=MAX_REVISION-GUARDS;
    }
    Hire hire(int slot){
        if(slot<0||slot>=GUARDS||company.hp[slot]<=0||!canWalk())return null;
        return new Hire(company.owner,slot,company.issue[slot]);
    }
    boolean current(Hire hire){
        return hire!=null&&company.owner.equals(hire.owner())&&company.issue[hire.slot()]==hire.issue()&&
                company.hp[hire.slot()]>0&&idle(book,company);
    }
    int rank(int slot){
        int rank=0;
        for(int i=0;i<slot;i++)if(company.hp[i]>0)rank++;
        return rank;
    }
    Change damage(Hire hire,float health){
        if(!current(hire)||!Float.isFinite(health)||health<0||health>=company.hp[hire.slot()]||
                company.revision>=MAX_REVISION)return Change.NONE;
        // drop must see the original positive HP to remove armour and record
        // exactly one casualty. No trips, morale, market or payment changes.
        if(health==0)company.drop(hire.slot());
        else{
            company.hp[hire.slot()]=health;
            // As in EscortMarch, reserve room for the remaining deaths.
            if(company.revision<MAX_REVISION-GUARDS)company.change();
        }
        book.setDirty();
        return health==0?Change.DEAD:Change.WOUNDED;
    }
}

package cn.crownatlas;

import static cn.crownatlas.SurveySheet.*;
import static java.lang.Math.*;

/** Test data, never a copy of a saved chart. Sail the actual 6 -> 7 centre
 * line in memory and add a narrow strip on each side. Keep the new world's
 * real first-visit samples. No terrain queries, chart packets or chunk loads. */
final class AtlasSmokeHistorySamples {
    static final int PAGES=276;
    private AtlasSmokeHistorySamples(){}
    static int fill(SurveyMap map){
        if(map.locked()||!map.wake.empty()||map.pin()!=null||map.sheet.pages.size()>9)
            throw new IllegalStateException("requires a new chart");
        var lane=SailingLane.between(6,7);
        var sheet=map.sheet;
        for(double s=0;s<lane.length();s+=.5){
            var p=lane.at(s);
            int x=(int)floor(p.x()),z=(int)floor(p.z());
            if(map.wake.note(x,z))paint(sheet,x,z);
        }
        // Extend both sides in equal-width passes. A page cap is stable
        // across different local spawn survey speeds and visible chunks.
        for(int radius=4;radius<=128&&(radius<=76||sheet.pages.size()<PAGES);radius+=2){
            for(double s=0;s<lane.length();s+=2){
                var p=lane.at(s);
                double a=toRadians(p.yaw());
                int dx=(int)round(radius*cos(a)),dz=(int)round(radius*sin(a));
                int x=(int)floor(p.x()),z=(int)floor(p.z());
                paint(sheet,x+dx,z+dz);
                paint(sheet,x-dx,z-dz);
            }
        }
        if(sheet.pages.size()!=PAGES)throw new IllegalStateException("short mock history "+sheet.pages.size());
        map.setDirty();
        int samples=0;
        for(var page:sheet.pages.values())for(int cell:page.cells)if(cell!=0)samples++;
        return samples;
    }
    private static void paint(SurveySheet sheet,int x,int z){
        if(sheet.pages.size()==PAGES&&!sheet.pages.containsKey(pageOf(x,z)))return;
        int value=SurveyTint.shade(SurveyTint.SEA,floorMod((x>>5)+(z>>6),3)-1);
        sheet.record(x,z,0x01010101*value);
    }
}

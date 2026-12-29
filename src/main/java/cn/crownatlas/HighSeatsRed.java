package cn.crownatlas;

import static java.lang.Math.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;

/** The petitioners' gate points towards the clerk's queue. A visitor turns
 * twice to see the judge. The family lives above the east side of the court. */
final class HighSeatsRed extends HighSeatsTower {
    HighSeatsRed(Painter p,int x,int y,int z){super(p,x,y,z,Tradition.RED);}
    void build(){
        floor(-31,69,42,86,0,ANDESITE);
        for(int i=-30;i<=41;i+=7)floor(i,69,i,85,0,stone);
        floor(-22,57,-16,80,0,bright);
        floor(-19,78,31,82,0,bright);
        floor(-11,80,-5,85,0,bright);
        entrance();
        wing(true);wing(false);
        // Tall southern window gallery of the guardhouse.
        if(hit(-31,84,15,125))tribunal();
        if(hit(12,85,46,125))residence();
    }

    private void entrance(){
        if(!hit(-34,57,-4,71))return;
        for(int i=-7;i<=7;i++){
            int lo=abs(i)>=6?1:14-abs(i);
            box(-19+i,61,lo,-19+i,67,21,wall);
            box(-19+i,60,lo,-19+i,61,lo+1,bright);
            post(-19+i,60,lo+2,21,abs(i)%3==0?beam:BRICKS);
            if(i%3!=0)post(-19+i,60,16,19,glass);
        }
        for(int j=-4;j<=4;j++){
            int k=22+4-abs(j);
            box(-28,64+j,k,-10,64+j,k+1,BRICKS);
            if(abs(j)<3)box(-27,64+j,22,-11,64+j,k-1,beam);
        }
        for(int s:SIGNS){
            turret(-19+s*10,64,4,s>0?22:28,12);
            hang(-19+s*4,62,6,10);
        }
        crown(-19,64,28,1);
    }

    private void wing(boolean west){
        int l=west?-47:8,r=west?-34:43,f=west?69:61,b=west?96:77,h=west?14:18;
        if(!hit(l-1,f-1,r+1,b+1))return;
        floor(l,f,r,b,1,planks);
        for(int a=l;a<=r;a++)for(int v:new int[]{f,b}){
            boolean rib=(a-l)%5==0;
            post(a,v,2,h,rib?beam:wall);
            if(!rib&&a<r)post(a,v,5,h-3,(a-l)%5==3?bright:glass);
        }
        for(int v=f;v<=b;v++)for(int a:new int[]{l,r}){
            boolean rib=(v-f)%5==0;
            post(a,v,2,h,rib?beam:wall);
            if(!rib&&v!=b)post(a,v,4,h-3,(v-f)%5==3?bright:glass);
        }
        for(int a:new int[]{l,r})floor(a,f,a,b,3,stone);
        for(int v:new int[]{f,b})floor(l,v,r,v,3,stone);
        if(west){
            box(r,77,2,r,81,9,AIR);climb(r+1,79,0,-1,0,1,2);
            box(l+1,71,2,l+1,94,9,BOOKSHELF);
            for(int v:new int[]{75,84,91}){
                table(-44,v,7,1,true);
                floor(l,v,r,v,h,beam);
                hang(-40,v,9,h);
            }
            set(-37,72,2,CARTOGRAPHY_TABLE);
        }else{
            box(18,b,2,22,b,9,AIR);climb(20,b+1,0,0,-1,1,2);
            for(int i=11;i<=40;i+=3){
                bed(i,63,2);
                set(i+1,64,2,planks);set(i+1,64,3,LANTERN);
                floor(i,f,i,b,h,beam);hang(i,70,9,h);
            }
            table(13,69,6,1,false);table(25,70,9,1,false);
            for(int j=66;j<75;j+=2)set(41,j,2,BARREL);
            set(37,67,2,SMITHING_TABLE);set(37,69,2,ANVIL);
        }
        for(int k=-1;k<=(west?r-l:b-f)+1;k++){
            int d=min(k+1,(west?r-l:b-f)-k+1),y=h+d;
            if(west){
                box(l+k,f-1,y,l+k,b+1,y+1,BRICKS);
                for(int v:new int[]{f,b})post(l+k,v,h,y-1,k%3==0?beam:wall);
            }else{
                box(l-1,f+k,y,r+1,f+k,y+1,BRICKS);
                for(int a:new int[]{l,r})post(a,f+k,h,y-1,k%3==0?beam:wall);
            }
        }
        if(!west)for(int m:new int[]{11,39}){
            box(m-1,67,2,m+1,69,31,BRICKS);
            floor(m-1,67,m+1,69,32,stone);
            set(m,67,2,SMOKER);
        }
    }

    private void tribunal(){
        box(-28,88,1,12,123,3,stone);
        floor(-27,89,11,122,3,planks);
        floor(-11,88,-5,114,3,cloth);
        for(int i=-20;i<=20;i++){
            int u=-8+i,top=35+((21-abs(i))/3)*3;
            box(u,88,4,u,89,top,wall);
            post(u,123,4,top,wall);
            if(abs(i)%5==0){
                post(u,87,1,top,beam);
                post(u,87,1,5,stone);
            }else{
                post(u,88,16,29-abs(i)%5,glass);
                post(u,89,16,29-abs(i)%5,glass);
                post(u,123,9,28,glass);
            }
            post(u,87,top,top+2,bright);
            set(u,87,top+3,RED_NETHER_BRICKS);
        }
        for(int i=-21;i<=21;i++){
            int h=34+21-abs(i);
            box(i-8,88,h,i-8,124,h+2,abs(i)==21||i==0?RED_NETHER_BRICKS:BRICKS);
        }
        for(int i=-6;i<=6;i++){
            int k=18-abs(i);
            box(i-8,86,4,i-8,89,k,AIR);
            box(i-8,86,k+1,i-8,88,k+2,bright);
        }
        climb(-8,85,0,0,1,3,5);
        for(int i=-5;i<=5;i++)for(int j=-5;j<=5;j++){
            int d=i*i+j*j;
            if(d<=26)set(i-8,86,j+27,d>17?beam:i==0||j==0?metal:cloth);
            if(d<=26)set(i-8,87,j+27,bright);
        }
        for(int s:SIGNS){
            int side=-8+s*20;
            box(side,90,4,side,122,34,wall);
            for(int v=91;v<=122;v+=6){
                int col=-8+s*12;
                post(col,v,4,34,beam);
                box(col-1,v-1,4,col+1,v+1,6,stone);
                box(col-1,v-1,27,col+1,v+1,29,bright);
                box(side,v,1,side+s*2,v+1,26,BRICKS);
                box(side,v,27,side+s*2,v+1,28,bright);
                for(int j=2;j<=4&&v+j<=122;j++)post(side,v+j,7,25-abs(j-3),glass);
                for(int k=0;k<12;k++)post(col-s*k,v,24+k/2,25+k/2,beam);
            }
            for(int v=95;v<=107;v+=4)table(s<0?-19:-3,v,7,3,true);
            for(int v:new int[]{95,106,116})floor(-28,v,12,v,34,beam);
            // Stand behind the balustrade to watch the court in session.
            for(int v=91;v<=110;v++){
                int a=-8+s*4;
                post(a,v,4,4,SPRUCE_FENCE);
                set(a,v,5,DARK_OAK_SLAB);
            }
            post(s<0?-15:-1,86,1,18,beam);
            set(s<0?-15:-1,86,19,LANTERN);
        }
        for(int v:new int[]{95,106,116}){
            post(-8,v,15,33,CHAIN);
            floor(-12,v,-4,v,15,beam);
            for(int s:SIGNS)hang(-8+4*s,v,13,15);
        }
        seat(-8,119,3,3);
        crown(-8,108,58,1);
    }

    private void residence(){
        keep(30,13,89,121,6,1,95);
        for(int s:SIGNS)for(int v:new int[]{89,121})turret(30+13*s,v,2,80+(v==89?0:6),12);
        box(27,87,4,33,90,14,AIR);
        climb(30,86,0,0,1,3,3);
        // Link the hearing room to the count's library by a private passage.
        box(12,100,1,17,104,3,stone);
        box(12,100,4,17,104,10,AIR);
        floor(12,100,17,104,11,beam);
        for(int v:new int[]{99,105})box(12,v,1,17,v,11,wall);
        box(18,107,4,18,118,9,BOOKSHELF);
        table(21,111,6,3,true);
        for(int u=26;u<=34;u+=4){
            bed(u,116,4);
            set(u+1,117,4,planks);set(u+1,117,5,LANTERN);
        }
        box(21,114,4,22,118,8,BRICKS);
        set(22,114,4,SMOKER);
        // Steep four-sided roof, raised lantern and the house banner.
        for(int i=0;i<=12;i++){
            int h=82+i;
            for(int s:SIGNS){
                int u=30+(13-i)*s,v=105+(15-i)*s;
                box(u,90+i,h,u,120-i,h+1,BRICKS);
                box(17+i,v,h,43-i,v,h+1,RED_NETHER_BRICKS);
            }
        }
        for(int s:SIGNS)for(int w:SIGNS)post(30+11*s,105+13*w,76,84,beam);
        floor(17,90,43,120,82,beam);
        box(29,102,95,31,108,100,glass);
        floor(28,102,32,108,101,RED_NETHER_BRICKS);
        crown(30,105,102,1);
    }
}

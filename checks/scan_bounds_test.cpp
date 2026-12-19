#include "../engine-pdf/src/main/cpp/scan_bounds.h"
extern "C" int verifyBounds(){
    ScanBounds inset{40,70,560,730};
    if(!inset.accepts(70,40,600,800,true)||inset.accepts(70,40,600,800,false))return 1;
    if(inset.accepts(71,40,600,800,true)||inset.accepts(70,45,600,800,true))return 2;
    ScanBounds full{0,0,600,800};
    if(!full.accepts(0,0,600,800,false))return 3;
    int a,b,c,d;
    float outside[]={15,50,70,90};
    if(inset.pixels(outside,1040,1320,a,b,c,d))return 4;
    for(int x=40;x<=550;x+=5)for(int y=70;y<=720;y+=5){
        float patch[]={float(x),float(y),float(x+10),float(y+10)};
        if(!inset.pixels(patch,1040,1320,a,b,c,d))return 5;
        if(a!=2*(x-40)||b!=2*(y-70)||c!=a+20||d!=b+20)return 6;
    }
    return 0;
}
int main(){return verifyBounds();}

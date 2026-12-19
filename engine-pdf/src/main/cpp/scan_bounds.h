// SPDX-License-Identifier: GPL-3.0-or-later
#pragma once
#include <cmath>
#include <algorithm>

// Coordinates here are in displayed page points. Only touch upright images.
struct ScanBounds {
    double left, top, right, bottom;
    bool accepts(double topRightY, double bottomLeftX, double w, double h, bool wordEdit) const {
        if (!(right > left && bottom > top && std::abs(left-bottomLeftX)<.15 &&
              std::abs(top-topRightY)<.15 && left>-.15 && top>-.15 &&
              right<w+.15 && bottom<h+.15)) return false;
        if (!wordEdit) return left<.15 && top<.15 && right>w-.15 && bottom>h-.15;
        // Avoid treating an icon or small embedded photo as a page scan.
        return right-left>=w*.5 && bottom-top>=h*.5;
    }
    bool pixels(const float* region, int iw, int ih, int& x0,int& y0,int& x1,int& y1) const {
        if (!(region[0]>=left-.15 && region[1]>=top-.15 &&
              region[2]<=right+.15 && region[3]<=bottom+.15)) return false;
        auto scale=[](double value,double origin,double end,int size){
            return int(std::lround(size*std::clamp((value-origin)/(end-origin),0.,1.)));
        };
        x0=scale(region[0],left,right,iw); x1=scale(region[2],left,right,iw);
        y0=scale(region[1],top,bottom,ih); y1=scale(region[3],top,bottom,ih);
        return x1>x0 && y1>y0;
    }
};

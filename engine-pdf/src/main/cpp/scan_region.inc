// SPDX-License-Identifier: GPL-3.0-or-later
// A scan edit changes the selected pixels in a single page-sized scan. Keep the
// original image resolution, page boxes, PDF text, drawings and annotations.
namespace {
struct ScanBitmap {
    FPDF_BITMAP value;
    ~ScanBitmap() { if (value) FPDFBitmap_Destroy(value); }
};
FPDF_PAGEOBJECT ScanSource(FPDF_PAGE page, bool allowText) {
    if (!page) return nullptr;
    auto m = DisplayToUser(page);
    FPDF_PAGEOBJECT image = nullptr;
    for (int i=0,n=FPDFPage_CountObjects(page);i<n;i++) {
        auto o=FPDFPage_GetObject(page,i);
        if (allowText && FPDFPageObj_GetType(o)==FPDF_PAGEOBJ_TEXT) continue;
        if (image || FPDFPageObj_GetType(o)!=FPDF_PAGEOBJ_IMAGE) return nullptr;
        FS_MATRIX a{};
        if (!FPDFPageObj_GetMatrix(o,&a)) return nullptr;
        double x0,y0,x1,y1,x2,y2;
        m.Unmap(a.e+a.c,a.f+a.d,&x0,&y0);
        m.Unmap(a.e+a.c+a.a,a.f+a.d+a.b,&x1,&y1);
        m.Unmap(a.e,a.f,&x2,&y2);
        if (!(fabs(x0)<0.15 && fabs(y0)<0.15 && fabs(x2)<0.15 && fabs(y1)<0.15 &&
              fabs(x1-FPDF_GetPageWidthF(page))<0.15 && fabs(y2-FPDF_GetPageHeightF(page))<0.15))
            return nullptr;
        image=o;
    }
    return image;
}

// Camera PDFs store one invisible OCR object per word. Remove matches under the
// corrected patch, keeping adjacent words and larger text runs from other PDFs.
bool RemoveScanWords(FPDF_PAGE page, const float* patch) {
    const auto m=DisplayToUser(page);
    for(int i=FPDFPage_CountObjects(page)-1;i>=0;--i) {
        auto obj=FPDFPage_GetObject(page,i);
        float l,b,r,t,rect[4];
        if (FPDFPageObj_GetType(obj)!=FPDF_PAGEOBJ_TEXT ||
            FPDFTextObj_GetTextRenderMode(obj)!=FPDF_TEXTRENDERMODE_INVISIBLE ||
            !FPDFPageObj_GetBounds(obj,&l,&b,&r,&t)) continue;
        RectToDisplay(m,l,b,r,t,rect);
        const float w=rect[2]-rect[0], h=rect[3]-rect[1];
        const float dx=std::min(rect[2],patch[2])-std::max(rect[0],patch[0]);
        const float dy=std::min(rect[3],patch[3])-std::max(rect[1],patch[1]);
        if (w>0 && h>0 && dx>w*0.6f && dy>h*0.6f && !RemoveRange(page,i,i+1)) return false;
    }
    return true;
}

bool EditScanRegion(Document* d,FPDF_PAGE page,FPDF_BITMAP patch,const float* box,
                    uint32_t ink,const std::u16string& value) {
    auto img=ScanSource(page,true);
    if(!img || !patch || value.size()>2048) return false;
    const float w=FPDF_GetPageWidthF(page),h=FPDF_GetPageHeightF(page);
    for(int i=0;i<9;i++) if(!std::isfinite(box[i])) return false;
    if(!(box[0]>=0 && box[1]>=0 && box[2]<=w+.01f && box[3]<=h+.01f &&
         box[0]<box[2] && box[1]<box[3] && box[4]>=0 && box[4]<=15 &&
         box[5]>=0 && box[6]>=0 && box[7]<=w+.01f && box[8]<=h+.01f &&
         box[5]<box[7] && box[6]<box[8])) return false;
    unsigned iw=0,ih=0;
    if(!FPDFImageObj_GetImagePixelSize(img,&iw,&ih) || !iw || !ih ||
       uint64_t(iw)*ih>20000000ULL) return false;
    ScanBitmap original{FPDFImageObj_GetBitmap(img)};
    if (!original.value || FPDFBitmap_GetWidth(original.value)!=int(iw) ||
        FPDFBitmap_GetHeight(original.value)!=int(ih)) return false;
    const int format=FPDFBitmap_GetFormat(original.value);
    if (format<1 || format>4) return false;
    const int bytes=format==1?1:format==2?3:4;
    const int stride=FPDFBitmap_GetStride(original.value);
    auto source=static_cast<const uint8_t*>(FPDFBitmap_GetBuffer(original.value));
    ScanBitmap replacement{FPDFBitmap_Create(iw,ih,0)};
    if(!replacement.value || !source) return false;
    auto dest=static_cast<uint8_t*>(FPDFBitmap_GetBuffer(replacement.value));
    auto sample=static_cast<uint8_t*>(FPDFBitmap_GetBuffer(patch));
    const int pw=FPDFBitmap_GetWidth(patch),ph=FPDFBitmap_GetHeight(patch);
    if (!dest || !sample || pw<=0 || ph<=0) return false;
    const int pitch=FPDFBitmap_GetStride(replacement.value), row=FPDFBitmap_GetStride(patch);
    const int x0=std::lround(iw*box[5]/w),x1=std::lround(iw*box[7]/w);
    const int y0=std::lround(ih*box[6]/h),y1=std::lround(ih*box[8]/h);
    if(x1<=x0 || y1<=y0) return false;
    for(int y=0;y<int(ih);y++){
        for(int x=0;x<int(iw);x++){
            auto s=source+y*stride+x*bytes;
            auto pixel=dest+y*pitch+4*x;
            if (format==4 && s[3]!=255) return false;
            if(x>=x0 && x<x1 && y>=y0 && y<y1) {
                auto q=sample+((y-y0)*ph/(y1-y0))*row+4*((x-x0)*pw/(x1-x0));
                pixel[0]=q[0];pixel[1]=q[1];pixel[2]=q[2];
            }else{
                pixel[0]=s[0];pixel[1]=s[bytes==1?0:1];pixel[2]=s[bytes==1?0:2];
            }
            pixel[3]=255;
        }
    }
    if(d->textPage){ FPDFText_ClosePage(d->textPage); d->textPage=nullptr; d->textOwner=nullptr; }
    // Never commit a substitution with missing characters.
    ScanFonts fonts;
    if (!value.empty()) {
        int style=int(box[4]);
        auto font=std::any_of(value.begin(),value.end(),[](char16_t c){return c>126;})?fonts.get(d->doc,style):nullptr;
        auto obj=font?FPDFPageObj_CreateTextObj(d->doc,font,100):FPDFPageObj_NewTextObj(d->doc,ScanFace(style),100);
        if(!obj) return false;
        if(!FitScanText(obj,value,box,ink,DisplayToUser(page))) {FPDFPageObj_Destroy(obj);return false;}
        FPDFPage_InsertObject(page,obj);
        auto text=FPDFText_LoadPage(page);
        if(!text) return false;
        bool ok=ObjectText(obj,text)==value;
        FPDFText_ClosePage(text);
        if (!ok) return false;
    }
    FS_MATRIX matrix{};
    return RemoveScanWords(page,box+5) && FPDFPageObj_GetMatrix(img,&matrix) &&
        FPDFImageObj_SetBitmap(&page,1,img,replacement.value) &&
        FPDFPageObj_SetMatrix(img,&matrix) && FPDFPage_GenerateContent(page);
}
}
extern "C" JNIEXPORT jboolean JNICALL
Java_dev_offlineoffice_pdf_PdfiumNative_scanSource(JNIEnv*,jclass,jlong handle,jint index,jboolean allowText){
    std::lock_guard<std::mutex> guard(g_lock);
    return ScanSource(GetPage(FromHandle(handle),index),allowText)!=nullptr;
}
extern "C" JNIEXPORT jboolean JNICALL
Java_dev_offlineoffice_pdf_PdfiumNative_editScanRegion(JNIEnv* env,jclass,jlong handle,jint index,
    jobject bitmap,jfloatArray layout,jint ink,jstring value){
    if(!layout || env->GetArrayLength(layout)!=9 || !bitmap || !value) return JNI_FALSE;
    float rect[9];
    env->GetFloatArrayRegion(layout,0,9,rect);
    auto s=JavaToWide(env,value);
    if(env->ExceptionCheck()) return JNI_FALSE;
    std::lock_guard<std::mutex> guard(g_lock);
    auto d=FromHandle(handle);
    auto page=GetPage(d,index);
    if(!page) return JNI_FALSE;
    ScanBitmap patch{CopyBitmap(env,bitmap)};
    const bool ok=EditScanRegion(d,page,patch.value,rect,ink,s);
    EvictPage(d,index);
    return ok;
}

// SPDX-License-Identifier: GPL-3.0-or-later
// Included from pdf_jni.cpp to share the document cache and PDFium lock.
namespace {
bool EditableText(FPDF_PAGEOBJECT obj) {
    if (!obj || FPDFPageObj_GetType(obj) != FPDF_PAGEOBJ_TEXT) return false;
    const auto mode = FPDFTextObj_GetTextRenderMode(obj);
    FPDF_BOOL active = false;
    return mode >= FPDF_TEXTRENDERMODE_FILL && mode <= FPDF_TEXTRENDERMODE_FILL_STROKE &&
           FPDFPageObj_GetIsActive(obj, &active) && active && FPDFTextObj_GetFont(obj);
}

std::u16string ObjectText(FPDF_PAGEOBJECT obj, FPDF_TEXTPAGE text) {
    return ReadWide([&](FPDF_WCHAR* buf, unsigned long bytes) {
        return FPDFTextObj_GetText(obj, text, buf, bytes);
    });
}
// PDFium may append or prepend layout whitespace for the gap to an
// adjacent object. Never ignore lost characters, interior differences or
// missing whitespace in the requested text itself.
bool MatchesEdit(FPDF_PAGEOBJECT obj, FPDF_TEXTPAGE text,const std::u16string& expected) {
    auto actual=ObjectText(obj,text);
    if(actual==expected)return true;
    if(expected.empty() || actual.size()<=expected.size())return false;
    const auto extra=actual.size()-expected.size();
    if(extra>4)return false;
    for(size_t start=0;start<=extra;++start){
        if(actual.compare(start,expected.size(),expected)==0 &&
           actual.find_first_not_of(u" \r\n",start+expected.size())==std::u16string::npos)
            return true;
        if(actual[start]!=u' ' && actual[start]!=u'\r' && actual[start]!=u'\n')break;
    }
    return false;
}
// Some generators place each letter in its own object. Only join adjoining
// glyphs of a single style on the same baseline, never across table columns.
struct NativeRun {
    int end;
    float left,bottom,right,top;
    std::u16string value;
};
bool ReadRun(FPDF_PAGE page, FPDF_TEXTPAGE text, int first, NativeRun& run) {
    auto obj=FPDFPage_GetObject(page,first);
    if (!EditableText(obj) ||
        !FPDFPageObj_GetBounds(obj,&run.left,&run.bottom,&run.right,&run.top) ||
        !(run.right>run.left && run.top>run.bottom)) return false;
    run.end=first+1;
    run.value=ObjectText(obj,text);
    if (run.value.empty() || run.value.find_first_of(u"\r\n")!=std::u16string::npos) return false;
    FS_MATRIX m{};
    float size;
    unsigned r,g,b,a;
    // An isolated undecodable glyph must not make the entire run untappable.
    // Do not merge it with its neighbours or allow writing U+FFFD back.
    if (run.value.size()>128 || run.value.find(u'\uFFFD')!=std::u16string::npos || !FPDFPageObj_GetMatrix(obj,&m) || m.a<=0 || m.b!=0 ||
        !FPDFTextObj_GetFontSize(obj,&size) || !FPDFPageObj_GetFillColor(obj,&r,&g,&b,&a)) return true;
    auto font=FPDFTextObj_GetFont(obj);
    float em=m.a*size, prev=m.e;
    int count=FPDFPage_CountObjects(page);
    bool space=false;
    for(int i=first+1;i<count && i-first<1024;i++){
        auto next=FPDFPage_GetObject(page,i);
        float l,bot,right,t,pt;
        unsigned red,green,blue,alpha;
        FS_MATRIX n{};
        if (!EditableText(next) || FPDFTextObj_GetFont(next)!=font ||
            !FPDFPageObj_GetMatrix(next,&n) || m.a!=n.a || m.b!=n.b || m.c!=n.c || m.d!=n.d ||
            std::abs(m.f-n.f)>0.01f*em || n.e<=prev || n.e>run.right+0.65f*em ||
            !FPDFTextObj_GetFontSize(next,&pt) || size!=pt ||
            !FPDFPageObj_GetFillColor(next,&red,&green,&blue,&alpha) ||
            r!=red || g!=green || b!=blue || a!=alpha ||
            FPDFTextObj_GetTextRenderMode(obj)!=FPDFTextObj_GetTextRenderMode(next) ||
            !FPDFPageObj_GetBounds(next,&l,&bot,&right,&t)) break;
        prev=n.e;
        auto part=ObjectText(next,text);
        if (l==right && bot==t && (part.empty() || part==u" ")) {space=true;continue;}
        if (part.empty() || part.size()>128 || part.find_first_of(u"\r\n\uFFFD")!=std::u16string::npos) break;
        // Generators may split words into arbitrarily sized chunks for kerning.
        // Keep separate words/columns independent even if both happen to be short.
        const float gap=l-run.right;
        if (!space &&
            (gap>0.22f*em || gap< -0.30f*em)) break;
        if (space && run.value.back()!=u' ' && part.front()!=u' ') run.value+=u' ';
        space=false;
        run.value+=part;
        run.end=i+1;
        run.left=std::min(run.left,l); run.right=std::max(run.right,right);
        run.bottom=std::min(run.bottom,bot); run.top=std::max(run.top,t);
    }
    if(run.end>first+1) while(!run.value.empty() && run.value.back()==u' ') run.value.pop_back();
    return !run.value.empty();
}

bool RemoveRange(FPDF_PAGE page, int start, int end) {
    for(int i=end-1;i>=start;--i) {
        auto obj=FPDFPage_GetObject(page,i);
        if(!obj || !FPDFPage_RemoveObject(page,obj))return false;
        FPDFPageObj_Destroy(obj);
    }
    return true;
}

// Subsetted fonts may retain valid Unicode mappings but have blank glyphs.
// Prefer the explicit substitute-font path over a successful but invisible edit.
bool SubsetSupports(FPDF_DOCUMENT doc,int index,FPDF_PAGE page,FPDF_TEXTPAGE text,FPDF_FONT font,const std::u16string& value){
    char name[256]{};
    if(FPDFFont_GetBaseFontName(font,name,sizeof(name))<8 || name[6]!='+')return true;
    std::u16string needed=value;
    auto inspect=[&](FPDF_PAGE source, FPDF_TEXTPAGE contents) {
        const int count=FPDFPage_CountObjects(source);
        for(int i=0;i<count && !needed.empty();++i){
            auto obj=FPDFPage_GetObject(source,i);
            if(!EditableText(obj) || FPDFTextObj_GetFont(obj)!=font)continue;
            for(auto c:ObjectText(obj,contents))
                needed.erase(std::remove(needed.begin(),needed.end(),c),needed.end());
        }
    };
    inspect(page,text);
    // A subset can be shared by many pages. Only accept the exact same font
    // handle. Check nearby pages and the first/last page without scanning
    // entire books or disturbing the LRU containing the active page.
    const int pages=FPDF_GetPageCount(doc);
    auto inspectPage=[&](int other){
        if(needed.empty() || other<0 || other>=pages || other==index)return;
        auto neighbour=FPDF_LoadPage(doc,other);
        if(!neighbour)return;
        // Most pages won't share the font. Don't build a text layer for them.
        const int count=FPDFPage_CountObjects(neighbour);
        for(int i=0;i<count;++i){
            auto candidate=FPDFPage_GetObject(neighbour,i);
            if(!EditableText(candidate) || FPDFTextObj_GetFont(candidate)!=font)continue;
            auto contents=FPDFText_LoadPage(neighbour);
            if(contents){
                inspect(neighbour,contents);
                FPDFText_ClosePage(contents);
            }
            break;
        }
        FPDF_ClosePage(neighbour);
    };
    constexpr int radius=4;
    for(int distance=1;distance<=radius && !needed.empty();distance++){
        inspectPage(index-distance);
        inspectPage(index+distance);
    }
    if(index>radius)inspectPage(0);
    if(pages-1-index>radius)inspectPage(pages-1);
    return needed.empty();
}

bool FitRun(FPDF_PAGEOBJECT obj,const NativeRun& run) {
    FS_MATRIX m{};
    float l,b,r,t;
    if (!FPDFPageObj_GetMatrix(obj,&m) || !FPDFPageObj_GetBounds(obj,&l,&b,&r,&t) || !(r>l && t>b)) return false;
    // Fit along the writing axis. Quarter turns are common on shipping
    // labels and vertical table headings. Leave oblique transforms alone.
    if(m.b==0 && m.a!=0){
        const float limit=m.a>0?run.right-m.e:m.e-run.left;
        const float length=m.a>0?r-m.e:m.e-l;
        if(limit<=0 || length<=limit)return true;
        m.a*=limit/length;
        m.c*=limit/length;
    }else if(m.a==0 && m.b!=0){
        const float limit=m.b>0?run.top-m.f:m.f-run.bottom;
        const float length=m.b>0?t-m.f:m.f-b;
        if(limit<=0 || length<=limit)return true;
        m.b*=limit/length;
        m.d*=limit/length;
    }else return true;
    return FPDFPageObj_SetMatrix(obj,&m);
}

}  // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_dev_offlineoffice_pdf_PdfiumNative_editableText(JNIEnv* env, jclass, jlong handle, jint index) {
    std::lock_guard<std::mutex> guard(g_lock);
    FPDF_PAGE page = nullptr;
    auto text = GetTextPage(FromHandle(handle), index, &page);
    if (!text) return env->NewStringUTF("[]");
    auto m = DisplayToUser(page);
    Json json;
    json.Raw("[");
    bool first = true;
    const int count = FPDFPage_CountObjects(page);
    for (int i = 0; i < count; ++i) {
        auto obj = FPDFPage_GetObject(page, i);
        NativeRun run;
        if (!ReadRun(page,text,i,run)) continue;
        float box[4];
        RectToDisplay(m,run.left,run.bottom,run.right,run.top,box);
        const auto& value=run.value;
        auto font = FPDFTextObj_GetFont(obj);
        int angle = 0;
        FPDFFont_GetItalicAngle(font, &angle);
        // The PDF base fonts can omit the descriptor that provides weight
        // and italic angle. Use their PostScript names for the typing preview.
        int weight = FPDFFont_GetWeight(font);
        bool italic = angle != 0;
        char name[256] = {};
        size_t bytes = FPDFFont_GetBaseFontName(font, name, sizeof(name));
        if (bytes > 1 && bytes <= sizeof(name)) {
            std::string family(name, bytes - 1);
            for (char& c : family) if (c >= 'A' && c <= 'Z') c += 'a' - 'A';
            if (family.find("bold") != std::string::npos) weight = std::max(weight, 700);
            if (family.find("italic") != std::string::npos || family.find("oblique") != std::string::npos)
                italic = true;
        }
        if (!first) json.Raw(",");
        first = false;
        json.Raw("["); json.Int(i);
        for (float coord : box) { json.Raw(","); json.Num(coord); }
        json.Raw(","); json.Int(weight);
        json.Raw(","); json.Int(italic ? 1 : 0);
        json.Raw(","); json.Str(value);
        i=run.end-1;
        json.Raw("]");
    }
    json.Raw("]");
    return json.ToJava(env);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_dev_offlineoffice_pdf_PdfiumNative_replaceText(JNIEnv* env, jclass, jlong handle, jint index,
                                                    jint id, jstring original, jstring replacement) {
    std::lock_guard<std::mutex> guard(g_lock);
    Document* d = FromHandle(handle);
    FPDF_PAGE page = nullptr;
    auto text = GetTextPage(d, index, &page);
    if (!text || id < 0 || id >= FPDFPage_CountObjects(page)) return JNI_FALSE;
    auto obj = FPDFPage_GetObject(page, id);
    NativeRun run;
    if (!ReadRun(page,text,id,run) || run.value!=JavaToWide(env,original)) return JNI_FALSE;
    const auto value = JavaToWide(env, replacement);
    if (env->ExceptionCheck() || value.find(u'\0') != std::u16string::npos || value.find(u'\uFFFD')!=std::u16string::npos) return JNI_FALSE;
    if(!value.empty() && !SubsetSupports(d->doc,index,page,text,FPDFTextObj_GetFont(obj),value)) return JNI_FALSE;
    // Never retain a character map across a content mutation.
    FPDFText_ClosePage(d->textPage);
    d->textPage = nullptr;
    d->textOwner = nullptr;
    bool ok = false;
    if (value.empty()) {
        ok = RemoveRange(page,id,run.end);
    } else if (FPDFText_SetText(obj, Wide(value)) && FitRun(obj,run) &&
               RemoveRange(page,id+1,run.end)) {
        // Keep the existing font, matrix, paint and rendering mode. A subset
        // font can silently discard characters. Check before writing streams.
        auto updated = FPDFText_LoadPage(page);
        if (updated) {
            ok = MatchesEdit(obj,updated,value);
            FPDFText_ClosePage(updated);
        }
    }
    if (ok) ok = FPDFPage_GenerateContent(page);
    // Discard unsaved objects on failure, and reload serialized content on success.
    EvictPage(d, index);
    return ok ? JNI_TRUE : JNI_FALSE;
}

// Opt-in substitution. Build and verify the new object before removing the old one.
extern "C" JNIEXPORT jboolean JNICALL
Java_dev_offlineoffice_pdf_PdfiumNative_substituteText(JNIEnv* env, jclass, jlong handle, jint index,
                                                       jint id, jstring original, jstring replacement,
                                                       jboolean bold, jboolean italic) {
    std::lock_guard<std::mutex> guard(g_lock);
    auto d = FromHandle(handle);
    FPDF_PAGE page = nullptr;
    auto text = GetTextPage(d, index, &page);
    if (!text || id < 0 || id >= FPDFPage_CountObjects(page)) return JNI_FALSE;
    auto old = FPDFPage_GetObject(page, id);
    NativeRun run;
    if (!ReadRun(page,text,id,run) || run.value!=JavaToWide(env,original)) return JNI_FALSE;
    auto value = JavaToWide(env, replacement);
    if (env->ExceptionCheck() || value.empty() || value.find(u'\0') != std::u16string::npos || value.find(u'\uFFFD')!=std::u16string::npos) return JNI_FALSE;
    float size;
    unsigned int red, green, blue, alpha;
    FS_MATRIX m{};
    if (!FPDFTextObj_GetFontSize(old, &size) || !(size > 0) ||
        !FPDFPageObj_GetMatrix(old, &m) ||
        !FPDFPageObj_GetFillColor(old,&red,&green,&blue,&alpha)) return JNI_FALSE;
    const char* face = bold ? (italic ? "Helvetica-BoldOblique" : "Helvetica-Bold")
                            : (italic ? "Helvetica-Oblique" : "Helvetica");
    auto obj = FPDFPageObj_NewTextObj(d->doc, face, size);
    if (!obj) return JNI_FALSE;
    if (!FPDFText_SetText(obj, Wide(value)) ||
        !FPDFPageObj_SetFillColor(obj,red,green,blue,alpha) ||
        !FPDFPageObj_SetMatrix(obj,&m) || !FitRun(obj,run)) {
        FPDFPageObj_Destroy(obj);
        return JNI_FALSE;
    }
    FPDFText_ClosePage(d->textPage);
    d->textPage = nullptr;
    d->textOwner = nullptr;
    if (!RemoveRange(page,id,run.end)) {
        FPDFPageObj_Destroy(obj); EvictPage(d,index); return JNI_FALSE;
    }
    if (!FPDFPage_InsertObjectAtIndex(page,obj,id)) {
        FPDFPageObj_Destroy(obj);
        EvictPage(d,index);
        return JNI_FALSE;
    }
    auto updated = FPDFText_LoadPage(page);
    bool ok = updated && MatchesEdit(obj,updated,value);
    if (updated) FPDFText_ClosePage(updated);
    if (ok) ok = FPDFPage_GenerateContent(page);
    EvictPage(d,index);
    return ok ? JNI_TRUE : JNI_FALSE;
}

namespace {
// Width-fitting uses the real glyph bounds, not an estimate based on character count.
const char* ScanFace(int style) {
    static constexpr const char* names[][4] = {
        {"Helvetica", "Helvetica-Bold", "Helvetica-Oblique", "Helvetica-BoldOblique"},
        {"Times-Roman", "Times-Bold", "Times-Italic", "Times-BoldItalic"},
        {"Courier", "Courier-Bold", "Courier-Oblique", "Courier-BoldOblique"}
    };
    return names[(style & 8) ? 2 : (style & 4) ? 1 : 0][style & 3];
}

// For characters outside ASCII, prefer a Unicode font embedded once per face per page.
// Android versions and vendors differ in which static TrueType fonts are present.
struct ScanFonts {
    FPDF_FONT fonts[4]{};
    bool attempted[4]{};
    ~ScanFonts() { for (auto font : fonts) if (font) FPDFFont_Close(font); }
    FPDF_FONT get(FPDF_DOCUMENT doc, int style) {
        int i = style & 3;
        if (attempted[i]) return fonts[i];
        attempted[i] = true;
        const char* names[] = {"/system/fonts/Roboto-Regular.ttf", "/system/fonts/Roboto-Bold.ttf",
                               "/system/fonts/Roboto-Italic.ttf", "/system/fonts/Roboto-BoldItalic.ttf"};
        FILE* file = fopen(names[i], "rb");
        if (!file) return nullptr;
        if (fseek(file, 0, SEEK_END) == 0) {
            long len = ftell(file);
            if (len > 0 && len <= 8*1024*1024 && fseek(file, 0, SEEK_SET) == 0) {
                std::vector<uint8_t> data(static_cast<size_t>(len));
                if (fread(data.data(), 1, data.size(), file) == data.size())
                    fonts[i] = FPDFText_LoadFont(doc, data.data(), data.size(), FPDF_FONT_TRUETYPE, 1);
            }
        }
        fclose(file);
        return fonts[i];
    }
};

bool FitScanText(FPDF_PAGEOBJECT obj, const std::u16string& value, const float* rect,
                 uint32_t color, const Affine& m) {
    float l,b,r,t;
    if (!FPDFText_SetText(obj,Wide(value)) ||
        !FPDFPageObj_SetFillColor(obj,(color>>16)&255,(color>>8)&255,color&255,255) ||
        !FPDFPageObj_GetBounds(obj,&l,&b,&r,&t) || !(r>l && t>b)) return false;
    const float pointSize = 100.f*(rect[3]-rect[1])/(t-b);
    if (!(pointSize>0 && pointSize<=32768) || !FPDFTextObj_SetFontSize(obj,pointSize) ||
        !FPDFText_SetText(obj, Wide(value)) ||
        !FPDFPageObj_GetBounds(obj,&l,&b,&r,&t) || !(r>l && t>b)) return false;
    const double sx=(rect[2]-rect[0])/(r-l), sy=(rect[3]-rect[1])/(t-b);
    double ox,oy;
    m.Map(rect[0]-l*sx,rect[3]+b*sy,&ox,&oy);
    FS_MATRIX matrix{float(m.a*sx),float(m.b*sx),float(-m.c*sy),float(-m.d*sy),float(ox),float(oy)};
    return FPDFPageObj_SetMatrix(obj,&matrix);
}

// Only the cleaned, text-free image is kept. The page dictionary, boxes and
// annotations stay intact. EvictPage discards ungenerated objects on error.
bool RebuildScanPage(Document* d, FPDF_PAGE page, FPDF_BITMAP pixels,
                     const std::vector<std::u16string>& words,
                     const std::vector<jfloat>& layout, const std::vector<jint>& colors) {
    const float width=FPDF_GetPageWidthF(page), height=FPDF_GetPageHeightF(page);
    if (!(width>=1 && height>=1 && width<=100000 && height<=100000)) return false;
    auto m=DisplayToUser(page);
    for (size_t i=0; i<words.size(); ++i) {
        const float* box=&layout[5*i];
        if (!(box[0]>=-1 && box[1]>=-1 && box[2]<=width+1 && box[3]<=height+1 &&
              box[2]>box[0] && box[3]>box[1] && box[4]>=0 && box[4]<=15)) return false;
    }
    if (d->textPage) {
        FPDFText_ClosePage(d->textPage);
        d->textPage=nullptr;
        d->textOwner=nullptr;
    }
    int count=FPDFPage_CountObjects(page);
    if (count<0) return false;
    while (count>0) {
        auto obj=FPDFPage_GetObject(page,--count);
        if (!obj || !FPDFPage_RemoveObject(page,obj)) return false;
        FPDFPageObj_Destroy(obj);
    }
    auto image=FPDFPageObj_NewImageObj(d->doc);
    if (!image) return false;
    double ox,oy;
    m.Map(0,height,&ox,&oy);
    FS_MATRIX bg{float(m.a*width),float(m.b*width),float(-m.c*height),float(-m.d*height),float(ox),float(oy)};
    if (!FPDFImageObj_SetBitmap(&page,1,image,pixels) || !FPDFPageObj_SetMatrix(image,&bg)) {
        FPDFPageObj_Destroy(image);
        return false;
    }
    FPDFPage_InsertObject(page,image);
    ScanFonts fonts;
    for (size_t i=0; i<words.size(); ++i) {
        const float* box=&layout[5*i];
        int style=static_cast<int>(box[4]);
        const bool nonAscii=std::any_of(words[i].begin(),words[i].end(),[](char16_t c){return c>126;});
        auto font=nonAscii ? fonts.get(d->doc,style) : nullptr;
        auto obj=font ? FPDFPageObj_CreateTextObj(d->doc,font,100)
                      : FPDFPageObj_NewTextObj(d->doc,ScanFace(style),100);
        if (!obj) return false;
        if (!FitScanText(obj,words[i],box,colors[i],m)) {
            FPDFPageObj_Destroy(obj);
            return false;
        }
        FPDFPage_InsertObject(page,obj);
    }
    auto text=FPDFText_LoadPage(page);
    if (!text) return false;
    bool ok=FPDFPage_CountObjects(page)==static_cast<int>(words.size()+1);
    for (size_t i=0; ok && i<words.size(); ++i) {
        auto obj=FPDFPage_GetObject(page,i+1);
        ok=EditableText(obj) && MatchesEdit(obj,text,words[i]);
    }
    FPDFText_ClosePage(text);
    return ok && FPDFPage_GenerateContent(page);
}
} // namespace

extern "C" JNIEXPORT jboolean JNICALL
Java_dev_offlineoffice_pdf_PdfiumNative_rebuildScan(JNIEnv* env, jclass, jlong handle, jint index,
                                                    jobject background, jobjectArray strings,
                                                    jfloatArray layout, jintArray colors) {
    if (!handle || !strings || !layout || !colors || !background) return JNI_FALSE;
    const jsize n=env->GetArrayLength(strings);
    if (n<=0 || n>10000 || env->GetArrayLength(layout)!=n*5 || env->GetArrayLength(colors)!=n)
        return JNI_FALSE;
    std::vector<jfloat> boxes(n*5);
    std::vector<jint> rgb(n);
    env->GetFloatArrayRegion(layout,0,n*5,boxes.data());
    env->GetIntArrayRegion(colors,0,n,rgb.data());
    if (env->ExceptionCheck()) return JNI_FALSE;
    std::vector<std::u16string> words;
    size_t chars=0;
    for (jsize i=0; i<n; ++i) {
        auto s=static_cast<jstring>(env->GetObjectArrayElement(strings,i));
        if (!s) return JNI_FALSE;
        auto value=JavaToWide(env,s);
        env->DeleteLocalRef(s);
        chars+=value.size();
        if (env->ExceptionCheck() || chars>200000 || value.empty() ||
            std::any_of(value.begin(),value.end(),[](char16_t c){return c<32 || c==0xfffd;})) return JNI_FALSE;
        words.push_back(std::move(value));
    }
    std::lock_guard<std::mutex> guard(g_lock);
    auto d=FromHandle(handle);
    auto page=GetPage(d,index);
    if (!page) return JNI_FALSE;
    auto pixels=CopyBitmap(env,background);
    if (!pixels) return JNI_FALSE;
    const bool ok=RebuildScanPage(d,page,pixels,words,boxes,rgb);
    FPDFBitmap_Destroy(pixels);
    EvictPage(d,index);
    return ok ? JNI_TRUE : JNI_FALSE;
}

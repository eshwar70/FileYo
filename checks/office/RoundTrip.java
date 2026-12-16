// SPDX-License-Identifier: GPL-3.0-or-later
package app.folio.officetests;

import dev.offlineoffice.app.session.PdfSession;
import dev.offlineoffice.app.session.PdfScanKt;
import android.app.Activity;
import android.app.Application;
import android.app.Instrumentation;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.view.Display;
import android.view.SurfaceControlViewHost;
import android.webkit.WebView;
import dev.offlineoffice.office.OfficeAction;
import dev.offlineoffice.office.OfficeActionKt;
import dev.offlineoffice.office.OfficeDocument;
import dev.offlineoffice.office.SheetFunction;
import dev.offlineoffice.pdf.PdfDocument;
import dev.offlineoffice.pdf.PdfTextRun;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Enumeration;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import kotlin.ResultKt;
import kotlin.Unit;
import kotlin.coroutines.Continuation;
import kotlin.coroutines.CoroutineContext;
import kotlin.coroutines.intrinsics.IntrinsicsKt;
import kotlinx.coroutines.Dispatchers;

/**
 * Runs directly against the signed application's classes, assets and native code.
 * Android terminates the instrumented process between edit and reopen. Each
 * OfficeDocument thus has a fresh native process, just like OfficeService.
 */
public final class RoundTrip extends Instrumentation {
    private Bundle args;
    private String step = "initialize", kind, phase, token;
    private OfficeDocument doc;
    private SurfaceControlViewHost host;
    private final StringBuilder report = new StringBuilder();

    // OfficeApp.onCreate normally restores persisted tabs. Never restore them here.
    @Override public void callApplicationOnCreate(Application app) { }

    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        args = arguments;
        start();
    }

    // Redirect the engine's unpacked runtime, profile and work files to this
    // invocation. APK resources, JNI library paths and assets still belong to Folio.
    private static final class TestApp extends Application {
        final File home, cache;
        final ApplicationInfo info;
        TestApp(Context source, File dir) {
            attachBaseContext(source);
            home = dir;
            cache = new File(home, "cache");
            check(home.mkdir() && cache.mkdir(), "engine profile must be new");
            info = new ApplicationInfo(source.getApplicationInfo());
            info.dataDir = home.getAbsolutePath();
        }
        @Override public ApplicationInfo getApplicationInfo() { return info; }
        @Override public Context getApplicationContext() { return this; }
        @Override public File getDataDir() { return home; }
        @Override public File getCacheDir() { return cache; }
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    private void pass(String name) {
        report.append("PASS ").append(kind).append(" ").append(phase).append(" ").append(name).append("\n");
    }

    private <T> T main(Callable<T> callable) throws Exception {
        FutureTask<T> task = new FutureTask<>(callable);
        new Handler(Looper.getMainLooper()).post(task);
        return task.get(60, TimeUnit.SECONDS);
    }
    private interface Suspender { Object begin(Continuation<Unit> completion); }
    private void await(Suspender request) throws Exception {
        CompletableFuture<Void> done = new CompletableFuture<>();
        main(() -> {
            Object value = request.begin(new Continuation<Unit>() {
                @Override public CoroutineContext getContext() { return Dispatchers.getMain(); }
                @Override public void resumeWith(Object result) {
                    try { ResultKt.throwOnFailure(result); done.complete(null); }
                    catch (Throwable error) { done.completeExceptionally(error); }
                }
            });
            if (value != IntrinsicsKt.getCOROUTINE_SUSPENDED()) done.complete(null);
            return null;
        });
        done.get(150, TimeUnit.SECONDS);
    }

    private boolean js(String expression) throws Exception {
        CompletableFuture<String> result = new CompletableFuture<>();
        main(() -> {
            doc.getWebView().evaluateJavascript(
                "(()=>{try{return !!(" + expression + ")}catch(e){return false}})()", result::complete);
            return null;
        });
        return "true".equals(result.get(15, TimeUnit.SECONDS));
    }
    private void until(String stage, Callable<Boolean> predicate) throws Exception {
        step = stage;
        long deadline = SystemClock.elapsedRealtime() + 120000;
        while (SystemClock.elapsedRealtime() < deadline) {
            OfficeDocument.State state = doc.getState().getValue();
            if (state instanceof OfficeDocument.State.Failed)
                throw new IllegalStateException(((OfficeDocument.State.Failed) state).getMessage());
            if (predicate.call()) return;
            SystemClock.sleep(300);
        }
        throw new AssertionError("Timed out at " + stage);
    }

    private void open(File dir, File file, String type) throws Exception {
        step = "attach WebView";
        Context target = getTargetContext();
        main(() -> {
            WebView.setDataDirectorySuffix("folio-test-" + token);
            Display display = target.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
            Context visual = target.createDisplayContext(display);
            TestApp sandbox = new TestApp(visual, new File(dir, phase + "-engine"));
            doc = new OfficeDocument(sandbox, file);
            // Off-screen host, equivalent to the one used by OfficeService. No
            // device-wide touches, clipboard operations or external activities.
            host = new SurfaceControlViewHost(visual, display, (IBinder) null);
            host.setView(doc.getWebView(), 1080, 1800);
            return null;
        });
        step = "start native editor";
        await(c -> doc.open(false, false, c));
        until("ready", () -> doc.getState().getValue() instanceof OfficeDocument.State.Ready &&
            js("app.map.getDocType()==='" + type + "' && app.map._docLayer && !app.map.uiManager.isUIBlocked()"));
        pass("editor ready");
    }

    private void edit(String type, String action) throws Exception {
        until("enable editing", () -> {
            if (doc.getEditMode().getValue() && js("app.map.isEditMode()")) return true;
            js("!app.map.isEditMode() && document.getElementById('mobile-edit-button')?.click()");
            return false;
        });
        until("editor controls enabled", () -> js(OfficeActionKt.inEditor(type, "")));
        check(!doc.getModified().getValue(), "unexpected initial changes");
        step = "apply edit";
        main(() -> { doc.edit(action); return null; });
        until("document modified", () -> doc.getModified().getValue());
        pass("editor reported changes");
        step = "save";
        await(c -> doc.save(c));
        pass("save acknowledged");
    }

    private static String xml(ZipFile z, String path) throws Exception {
        ZipEntry entry = z.getEntry(path);
        check(entry != null, "missing " + path);
        try (InputStream in = z.getInputStream(entry)) {
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            for (int n; (n = in.read(chunk)) != -1;) bytes.write(chunk, 0, n);
            return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
        }
    }
    private void inspect(File file, boolean edited) throws Exception {
        step = "inspect " + file.getName();
        try (ZipFile z = new ZipFile(file)) {
            if ("docx".equals(kind)) {
                String word = xml(z, "word/document.xml");
                check(word.contains("Meeting notes"), "lost original title");
                check(word.contains("FolioReview") == edited && word.contains("Participants") != edited,
                    "unexpected text replacement");
            } else if ("xlsx".equals(kind)) {
                String sheet = xml(z, "xl/worksheets/sheet1.xml");
                check(sheet.contains("SUM(B42:B44)") == edited, "unexpected sum formula");
            } else {
                int count = 0;
                boolean title = false;
                for (Enumeration<? extends ZipEntry> entries = z.entries(); entries.hasMoreElements();) {
                    String path = entries.nextElement().getName();
                    if (path.matches("ppt/slides/slide[0-9]+\\.xml")) {
                        ++count;
                        title |= xml(z, path).contains("Project update");
                    }
                }
                check(title && count == (edited ? 5 : 4), "unexpected slide count or original title lost");
            }
        }
    }
    private void office(File dir, File file) throws Exception {
        boolean reopen = phase.equals("reopen");
        inspect(file, reopen);
        String type, action;
        switch (kind) {
            case "docx":
                type = "text";
                action = OfficeActionKt.replaceAllScript("Participants", "FolioReview");
                break;
            case "xlsx":
                type = "spreadsheet";
                action = SheetFunction.SUM.script$engine_office_release("B42:B44");
                break;
            default:
                type = "presentation";
                action = OfficeAction.DUPLICATE.script$engine_office_release();
        }
        open(dir, file, type);
        if (!reopen) {
            edit(type, action);
            inspect(file, true);
            pass("saved package contains edit");
        } else {
            // A ZIP check alone could pass even when the engine cannot reload the
            // edited content. Re-serialize the fresh editor's in-memory model.
            File exported = new File(dir, "reloaded." + kind);
            check(!exported.exists(), "output must be new");
            step = "export reopened model";
            await(c -> doc.exportFile(exported, c));
            inspect(exported, true);
            pass("fresh editor exported the expected changed content");
        }
    }
    private interface Call<T> { Object start(Continuation<T> continuation); }
    @SuppressWarnings("unchecked")
    private <T> T suspendCall(Call<T> call) throws Exception {
        CompletableFuture<T> done = new CompletableFuture<>();
        main(() -> {
            Object result=call.start(new Continuation<T>(){
                @Override public CoroutineContext getContext(){return Dispatchers.getMain();}
                @Override public void resumeWith(Object value){
                    try {ResultKt.throwOnFailure(value);done.complete((T)value);}
                    catch(Throwable t){done.completeExceptionally(t);}
                }
            });
            if(result!=IntrinsicsKt.getCOROUTINE_SUSPENDED()) done.complete((T)result);
            return null;
        });
        return done.get(150, TimeUnit.SECONDS);
    }

    private void testScan(File dir, File file) throws Exception {
        boolean targeted=kind.equals("word");
        File first=new File(dir,"converted.pdf"), second=new File(dir,"revised.pdf");
        if(phase.equals("edit")){
            android.graphics.Bitmap bmp=android.graphics.Bitmap.createBitmap(1440,960,android.graphics.Bitmap.Config.ARGB_8888);
            bmp.eraseColor(android.graphics.Color.WHITE);
            android.graphics.Canvas c=new android.graphics.Canvas(bmp);
            android.graphics.Paint pen=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            pen.setTextSize(84); pen.setColor(0xff336699); pen.setFakeBoldText(true);
            c.drawText("Quarterly report",120,240,pen);
            android.graphics.pdf.PdfDocument out=new android.graphics.pdf.PdfDocument(); try {
                android.graphics.pdf.PdfDocument.Page pg=out.startPage(new android.graphics.pdf.PdfDocument.PageInfo.Builder(480,320,1).create());
                pg.getCanvas().drawBitmap(bmp,null,new android.graphics.Rect(0,0,480,320),null);
                out.finishPage(pg);
                try(java.io.OutputStream stream=Files.newOutputStream(file.toPath(),java.nio.file.StandardOpenOption.CREATE_NEW)){out.writeTo(stream);}
            }
            finally { out.close(); }
            bmp.recycle();
            PdfSession session=new PdfSession(token);
            try{
                await(k->session.load(file,null,k));
                String initial=this.<String>suspendCall(k->session.pageText(0,k));
                check(initial.trim().isEmpty(),"fixture should have no text");
                step="run bundled OCR";
                if(targeted){
                    int rev=session.getRevision().getValue();
                    java.util.List<PdfTextRun> words=this.<java.util.List<PdfTextRun>>suspendCall(k->
                        PdfScanKt.scanWords(session,0,java.util.Collections.emptyList(),k));
                    check(session.getRevision().getValue()==rev,"recognition modified page");
                    PdfTextRun word=words.stream().filter(r->"Quarterly".equals(r.getText())).findFirst().orElseThrow();
                    check(this.<Boolean>suspendCall(k->PdfScanKt.changeWord(session,word,"Monthly",rev,k)),"word edit failed");
                }else{
                    int count=this.<Integer>suspendCall(k->PdfScanKt.convertScan(session,0,true,k));
                    check(count>0,"recognition failed");
                }
                await(k->session.writeTo(first,k));
                pass("OCR and save");
            }finally{await(session::close);}
        } else {
            step="reopen and edit text";
            try (ParcelFileDescriptor p=ParcelFileDescriptor.open(first,ParcelFileDescriptor.MODE_READ_ONLY);
                 PdfDocument doc=PdfDocument.Companion.open(p,null)){
                check(doc.pageText(0).contains(targeted?"Monthly":"Quarterly report"),"wrong recognized text");
                PdfTextRun run=doc.editableText(0).get(0);
                check(doc.replaceText(run,targeted?"Weekly":"Updated report"),"second edit rejected");
                doc.saveTo(second,false);
            }
            try (ParcelFileDescriptor p=ParcelFileDescriptor.open(second,ParcelFileDescriptor.MODE_READ_ONLY);
                 PdfDocument doc=PdfDocument.Companion.open(p,null)){
                check(doc.pageText(0).contains(targeted?"Weekly":"Updated report") && !doc.pageText(0).contains(targeted?"Monthly":"Quarterly"),"second edit lost");
                pass("recognized text edited and reopened");
            }
        }
    }

    private void pdf(File dir, File file) throws Exception {
        boolean reopen = phase.equals("reopen");
        File saved = new File(dir, "edited.pdf");
        step = "open PDF";
        try (ParcelFileDescriptor p = ParcelFileDescriptor.open(reopen ? saved : file, ParcelFileDescriptor.MODE_READ_ONLY);
             PdfDocument pdf = PdfDocument.Companion.open(p, null)) {
            check(pdf.getPageCount() == 1 && pdf.formFields(0).size() == 24, "PDF fields");
            pass("24 form fields found");
            if (reopen) {
                step = "verify PDF after reopen";
                String text = pdf.pageText(0);
                check(text.contains("Day planner") && !text.contains("Daily planner"), "incorrect changed heading");
                check("Monday".equals(pdf.formFields(0).get(0).getValue()), "date");
                check(pdf.formFields(0).get(1).getChecked(), "checkbox");
                pass("edited heading, date and checkbox survived");
            } else {
                step = "edit PDF";
                check(pdf.setText(pdf.formFields(0).get(0), "Monday"), "date");
                check(pdf.click(pdf.formFields(0).get(1)), "checkbox");
                PdfTextRun title = null;
                for (PdfTextRun run : pdf.editableText(0)) if ("Daily planner".equals(run.getText())) title = run;
                check(title != null && pdf.replaceText(title, "Day planner"), "PDF text edit");
                step = "save PDF";
                check(!saved.exists(), "output must be new");
                pdf.saveTo(saved, false);
                check(saved.length() > 0, "empty PDF");
                pass("saved changed heading and form");
            }
        }
    }

    @Override public void onStart() {
        Bundle out = new Bundle();
        int result = Activity.RESULT_CANCELED;
        try {
            token = args.getString("token", "");
            kind = args.getString("kind", "");
            phase = args.getString("phase", "");
            check(token.matches("[0-9a-f]{32}") && phase.matches("edit|reopen"), "invalid arguments");
            String asset;
            switch (kind) {
                case "docx": asset = "meeting.docx"; break;
                case "xlsx": asset = "blank.xlsx"; break;
                case "pptx": asset = "project.pptx"; break;
                case "word": case "scan": asset = null; break;
                case "pdf": asset = "planner.pdf"; break;
                default: throw new IllegalArgumentException("unknown test");
            }
            File dir = new File(getTargetContext().getCacheDir(), "folio-test-" + token + "-" + kind);
            File file = new File(dir, "working." + kind);
            if(kind.equals("scan") || kind.equals("word")){
                if(phase.equals("edit"))check(dir.mkdir(),"new scan folder");
                testScan(dir,file);
            }else{
            if (phase.equals("edit")) {
                check(dir.mkdir(), "test directory must be new");
                try (InputStream input = getTargetContext().getAssets().open("templates/" + asset)) {
                    Files.copy(input, file.toPath());
                }
                pass("new private copy of " + asset);
            }
            check(file.isFile(), "missing test copy");
            if (kind.equals("pdf")) pdf(dir, file); else office(dir, file);
            }
            report.append("OK ").append(kind).append(" ").append(phase);
            result = Activity.RESULT_OK;
        } catch (Throwable error) {
            report.append("FAILED ").append(step).append(" ").append(android.util.Log.getStackTraceString(error));
        }
        out.putString("stream", report.toString() + "\n");
        finish(result, out);
    }
}

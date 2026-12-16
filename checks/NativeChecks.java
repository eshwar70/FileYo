// SPDX-License-Identifier: GPL-3.0-or-later
package app.folio.checks;
import android.app.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.util.Log;
import java.io.*;
import java.util.*;
import dev.offlineoffice.pdf.*;

public final class NativeChecks extends Instrumentation {
    public void onCreate(Bundle args) { super.onCreate(args); start(); }

    private File copy(String name) throws Exception {
        File f = new File(getTargetContext().getCacheDir(), name);
        try (InputStream in = getTargetContext().getAssets().open("templates/" + name);
             FileOutputStream out = new FileOutputStream(f)) {
            byte[] bytes = new byte[16384];
            int n;
            while ((n = in.read(bytes)) != -1) out.write(bytes, 0, n);
        }
        return f;
    }
    private static PdfDocument read(File f) throws Exception {
        try (ParcelFileDescriptor p = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)) {
            return PdfDocument.Companion.open(p, null);
        }
    }
    private void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
        Log.i("FolioChecks", "PASS " + message);
    }
    private void routes() {
        Context c = getTargetContext();
        String prefix = "application/vnd.openxmlformats-officedocument.";
        for (String type : new String[]{"application/pdf", "application/msword","application/vnd.ms-powerpoint","application/vnd.ms-excel",
            prefix+"wordprocessingml.document", prefix+"spreadsheetml.sheet", prefix+"presentationml.presentation"}) {
            for (String action : new String[]{Intent.ACTION_VIEW,Intent.ACTION_EDIT,Intent.ACTION_SEND,Intent.ACTION_SEND_MULTIPLE}) {
                Intent i = new Intent(action).setPackage(c.getPackageName());
                if (action.equals(Intent.ACTION_VIEW) || action.equals(Intent.ACTION_EDIT))
                    i.setDataAndType(Uri.parse("content://example.documents/id/44"), type);
                else i.setType(type);
                check(i.resolveActivity(c.getPackageManager()) != null, action+" "+type);
            }
        }
    }
    private void pdf() throws Exception {
        File saved = new File(getTargetContext().getCacheDir(), "roundtrip.pdf");
        try (PdfDocument d = read(copy("planner.pdf"))) {
            check(d.getPageCount()==1,"planner opened");
            check(!d.search(0,"planner",false,false).isEmpty(),"search text");
            List<FormField> fields=d.formFields(0);
            check(fields.size()==24,"24 interactive fields");
            check(d.setText(fields.get(0),"Monday"),"fill date field");
            check(d.click(fields.get(1)),"check priority");
            d.saveTo(saved,false);
        }
        try (PdfDocument d = read(saved)) {
            check("Monday".equals(d.formFields(0).get(0).getValue()),"text saved");
            check(d.formFields(0).get(1).getChecked(),"checkbox saved");
        }
        try (PdfDocument d = read(copy("blank.pdf"))) {
            check(d.insertText(0,"Folio check",60,80,16,Color.BLACK),"insert text");
            Bitmap b=Bitmap.createBitmap(40,40,Bitmap.Config.ARGB_8888);
            b.eraseColor(Color.RED);
            check(d.insertImage(0,b,new PageRect(40,150,80,190),false),"insert picture");
            try (ParcelFileDescriptor fd=ParcelFileDescriptor.open(copy("planner.pdf"),ParcelFileDescriptor.MODE_READ_ONLY)){
                check(d.importPages(fd,1)==1,"merge PDF");
            }
            check(d.rotatePages(Collections.singletonList(1),1),"rotate page");
            d.saveTo(saved,false);
        }
        try (PdfDocument d=read(saved)) {
            check(d.getPageCount()==2,"page count after save");
            check(d.pageText(0).contains("Folio check"),"saved text");
            check(d.pageSize(1).getWidth()>d.pageSize(1).getHeight(),"rotation preserved");
            Bitmap b=Bitmap.createBitmap(595,842,Bitmap.Config.ARGB_8888);
            d.render(0,b,0,0,595,842,true);
            check(Color.red(b.getPixel(60,170))>220 && Color.green(b.getPixel(60,170))<40,"picture rendered");
            check(d.deletePages(Collections.singletonList(1)) && d.getPageCount()==1,"delete page");
        }
    }
    public void onStart() {
        Bundle out=new Bundle();
        try {
            routes();
            pdf();
            out.putString("stream","Folio routing and native PDF checks passed.");
            finish(Activity.RESULT_OK,out);
        } catch(Throwable e) {
            Log.e("FolioChecks","Failed",e);
            out.putString("stream",Log.getStackTraceString(e));
            finish(Activity.RESULT_CANCELED,out);
        }
    }
}

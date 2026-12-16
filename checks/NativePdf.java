// SPDX-License-Identifier: GPL-3.0-or-later
// Optional command line runner for a disposable Android emulator without a running activity.
package app.folio.checks;

import dev.offlineoffice.pdf.*;
import android.os.ParcelFileDescriptor;
import java.io.File;
import java.util.Collections;

public final class NativePdf {
    private static PdfDocument read(String name) throws Exception {
        try (ParcelFileDescriptor p = ParcelFileDescriptor.open(new File(name), ParcelFileDescriptor.MODE_READ_ONLY)) {
            return PdfDocument.Companion.open(p,null);
        }
    }
    private static void verify(boolean success, String name) {
        if (!success) throw new AssertionError(name);
        System.out.println("PASS "+name);
    }
    public static void main(String[] args) throws Exception {
        String dir = args[0]+"/";
        File target = new File(dir+"saved.pdf");
        try(PdfDocument d=read(dir+"planner.pdf")){
            verify(d.getPageCount()==1,"planner opened");
            verify(!d.search(0,"planner",false,false).isEmpty(),"search");
            verify(d.formFields(0).size()==24,"24 form fields");
            verify(d.setText(d.formFields(0).get(0),"Monday"),"fill date");
            verify(d.click(d.formFields(0).get(1)),"check priority");
            PdfTextRun title=null;
            for(PdfTextRun run : d.editableText(0)) if ("Daily planner".equals(run.getText())) title=run;
            verify(title!=null,"detect a styled heading");
            verify(!d.replaceText(title,"Two\nlines"),"reject multi-line content");
            verify(d.replaceText(title,"Day planner"),"edit heading");
            verify(!d.replaceText(title,"Stale title"),"reject stale edit");
            d.saveTo(target,false);
        }
        try(PdfDocument d=read(target.getPath())){
            String text=d.pageText(0);
            verify(text.contains("Day planner")&&!text.contains("Daily planner"),"replacement saved without old heading");
            verify("Monday".equals(d.formFields(0).get(0).getValue()),"field saved");
            verify(d.formFields(0).get(1).getChecked(),"check saved");
        }
        java.nio.file.Files.copy(target.toPath(),new File(dir+"styled.pdf").toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        try(PdfDocument d=read(dir+"blank.pdf")){
            verify(d.insertText(0,"Folio check",60,80,16,0xff000000),"text added");
            try (ParcelFileDescriptor p = ParcelFileDescriptor.open(new File(dir+"planner.pdf"), ParcelFileDescriptor.MODE_READ_ONLY)){
                verify(d.importPages(p,1)==1,"merge");
            }
            verify(d.rotatePages(Collections.singletonList(1),1),"rotate");
            d.saveTo(target,false);
        }
        try(PdfDocument d=read(target.getPath())){
            verify(d.getPageCount()==2,"page count after save");
            verify(d.pageText(0).contains("Folio check"),"saved text");
            verify(d.pageSize(1).getWidth()>d.pageSize(1).getHeight(),"saved rotation");
            verify(d.deletePages(Collections.singletonList(1))&&d.getPageCount()==1,"delete");
        }
    }
}

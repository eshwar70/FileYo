// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app;

import static org.junit.Assert.*;
import android.graphics.Bitmap;
import android.content.*;
import android.os.ParcelFileDescriptor;
import android.net.Uri;
import android.database.Cursor;
import android.provider.MediaStore;
import org.robolectric.shadows.ShadowContentResolver;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Looper;
import androidx.exifinterface.media.ExifInterface;
import androidx.lifecycle.SavedStateHandle;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.TextRecognizerOptionsInterface;
import dev.offlineoffice.app.scan.ScanSession;
import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, shadows=SaveHomeTest.NoOcr.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SaveHomeTest {
    // Simulate a missing recognizer. Real Android bitmap decoding and page preparation still run.
    @Implements(value=TextRecognition.class, isInAndroidSdk=false)
    public static class NoOcr {
        static final AtomicInteger calls=new AtomicInteger();
        @Implementation public static TextRecognizer getClient(TextRecognizerOptionsInterface options) {
            calls.incrementAndGet();
            throw new IllegalStateException("Simulated OCR outage");
        }
    }

    private static File photo(ScanSession scan, int w, int h) throws Exception {
        Bitmap bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(Color.DKGRAY);
        Paint paper=new Paint();
        paper.setColor(Color.WHITE);
        Canvas canvas=new Canvas(bitmap);
        canvas.drawRect(60,60,w-60,h-60,paper);
        paper.setColor(Color.RED);
        canvas.drawRect(80,80,120,120,paper);
        File file=File.createTempFile("shot-", ".jpg",scan.getDirectory());
        try(var out=new FileOutputStream(file)) {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG,93,out));
        } finally { bitmap.recycle(); }
        return file;
    }

    private static void drain(ScanSession scan) throws Exception {
        long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(25);
        while(scan.getPending()>0 && System.nanoTime()<end) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(80,TimeUnit.MILLISECONDS);
            Thread.sleep(15);
        }
        assertEquals("All photos processed",0,scan.getPending());
    }

    @Test public void retryPendingDownloadAfterFailure() throws Exception {
        var app=RuntimeEnvironment.getApplication();
        var state=new SavedStateHandle();
        var scan=new ScanSession(app,state);
        scan.finishScan();
        assertFalse(scan.getFinishing());
        var portrait=photo(scan,450,650);
        var landscape=photo(scan,600,400);
        var rotated=photo(scan,800,500);
        var exif=new ExifInterface(rotated);
        exif.setAttribute(ExifInterface.TAG_ORIENTATION,Integer.toString(ExifInterface.ORIENTATION_ROTATE_90));
        exif.saveAttributes();
        scan.photo(portrait,true);
        scan.photo(landscape,false);
        scan.photo(rotated,false);
        File output=new File(System.getProperty("folio.output"),"shot-result.pdf");
        class Downloads extends ContentProvider {
            volatile int updates=0;
            volatile int attempts=0;
            volatile int deletes=0;
            volatile boolean published;
            @Override public boolean onCreate(){return true;}
            @Override public Cursor query(Uri u,String[] p,String s,String[] a,String order){return null;}
            @Override public String getType(Uri u){return "application/pdf";}
            @Override public Uri insert(Uri u,ContentValues v) {
                assertEquals(MediaStore.Downloads.EXTERNAL_CONTENT_URI,u);
                assertEquals("Download/FileYo/",v.getAsString(MediaStore.MediaColumns.RELATIVE_PATH));
                assertEquals("application/pdf",v.getAsString(MediaStore.MediaColumns.MIME_TYPE));
                assertEquals(1,(int)v.getAsInteger(MediaStore.MediaColumns.IS_PENDING));
                return ContentUris.withAppendedId(u,++attempts);
            }
            @Override public ParcelFileDescriptor openFile(Uri u,String mode) throws java.io.FileNotFoundException {
                if(published || attempts==1) throw new java.io.FileNotFoundException("simulate first write failure, and skip Android native PDF viewer");
                return ParcelFileDescriptor.open(output,ParcelFileDescriptor.parseMode(mode));
            }
            @Override public int update(Uri u,ContentValues v,String s,String[] a) {
                assertEquals(0,(int)v.getAsInteger(MediaStore.MediaColumns.IS_PENDING));
                published=true;
                updates++;
                return 1;
            }
            @Override public int delete(Uri u,String s,String[] a) {deletes++;return 1;}
        }
        Downloads downloads=new Downloads();
        android.content.pm.ProviderInfo info=new android.content.pm.ProviderInfo();
        info.authority="media";
        downloads.attachInfo(app,info);
        ShadowContentResolver.registerProviderInternal("media",downloads);
        var settings=((OfficeApp)app).getSettings();
        assertFalse(settings.getAutoSaveScans().getValue());
        assertFalse(settings.getDarkPages().getValue());
        scan.finishScan();
        drain(scan);
        assertTrue(scan.getReviewing());
        assertFalse(scan.getFinishing());
        assertEquals(0,downloads.attempts);
        scan.addMore();
        settings.setAutoSaveScans(true);
        assertTrue(new dev.offlineoffice.app.data.Settings(app).getAutoSaveScans().getValue());
        scan.review(); // Even with auto-save on, Review must not write.
        assertTrue(scan.getReviewing());
        assertEquals(0,downloads.attempts);
        scan.addMore();
        scan.finishScan();
        assertTrue(scan.getFinishing());
        for(int phase=0;phase<2;phase++) {
            drain(scan);
            long limit=System.nanoTime()+TimeUnit.SECONDS.toNanos(15);
            while(scan.getFinishing() && !scan.getDone() && System.nanoTime()<limit) {
                Shadows.shadowOf(Looper.getMainLooper()).idleFor(70,TimeUnit.MILLISECONDS);
                Thread.sleep(20);
            }
            System.out.println("phase="+phase+" pending="+scan.getPending()+" pages="+scan.getPages().size()+" inserted="+downloads.attempts+" deleted="+downloads.deletes+" published="+downloads.updates+" done="+scan.getDone());
            assertEquals(3,scan.getPages().size());
            assertEquals(1,downloads.deletes);
            if(phase==0){
                assertFalse(scan.getDone());
                settings.setAutoSaveScans(false);
                scan.save();
                scan.save(); // Repeated press should be ignored.
            }
        }
        assertEquals(1,downloads.updates);
        assertEquals(2,downloads.attempts);
        assertTrue(output.length()>1000);
        assertTrue(scan.getDone());
        assertFalse(new File(scan.getDirectory(),"output.pdf").exists());
    }
}

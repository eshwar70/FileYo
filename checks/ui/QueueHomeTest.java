// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app;

import static org.junit.Assert.*;
import android.graphics.Bitmap;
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
@Config(sdk=35, shadows=QueueHomeTest.NoOcr.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class QueueHomeTest {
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

    @Test public void orderedQueueRetainsPhotosWithoutOcr() throws Exception {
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
        scan.remove(0); // No removal during capture processing.
        drain(scan);
        assertFalse(portrait.exists());
        assertFalse(landscape.exists());
        assertFalse(rotated.exists());
        assertEquals(3,scan.getPages().size());
        assertEquals(3,NoOcr.calls.get());
        var first=scan.getPages().get(0);
        assertTrue(first.getWidth()<first.getHeight() && first.getWidth()>460 && first.getWidth()<565 && first.getDetected()!=null);
        assertTrue(first.getWords().isEmpty());
        var second=scan.getPages().get(1);
        assertEquals(600,second.getWidth());
        assertEquals(400,second.getHeight());
        var third=scan.getPages().get(2);
        assertEquals(500,third.getWidth());
        assertEquals(800,third.getHeight());
        var upright=BitmapFactory.decodeFile(third.getImage().getPath());
        int mark=upright.getPixel(400,100);
        upright.recycle();
        assertTrue("EXIF 90° moves the upper left mark clockwise",Color.red(mark)>230 && Color.green(mark)<25);
        scan.finishScan();
        assertTrue(scan.getReviewing());
        assertFalse(scan.getFinishing());
        scan.remove(1);
        assertEquals(2,scan.getPages().size());
        assertFalse(second.getImage().exists());
        assertFalse(second.getOriginal().exists());
        assertSame(third,scan.getPages().get(1));
        scan.remove(1);
        assertEquals(1,scan.getPages().size());
        float[] manual={.20f,.18f,.80f,.18f,.80f,.82f,.20f,.82f};
        scan.applyCrop(0,new float[]{0,0,1,1,0,1,1,0});
        assertFalse(scan.getFinishing());
        scan.applyCrop(0,manual);
        waitForCrop(scan);
        assertFalse(first.getImage().exists());
        assertTrue(first.getOriginal().exists());
        var changed=scan.getPages().get(0);
        assertArrayEquals(manual,changed.getCorners(),0f);
        assertEquals(405,changed.getWidth(),1);
        assertEquals(624,changed.getHeight(),1);
        var restored=new ScanSession(app,state);
        drain(restored);
        assertTrue(restored.getReviewing());
        assertArrayEquals(manual,restored.getPages().get(0).getCorners(),0f);
        assertEquals(first.getOriginal(),restored.getPages().get(0).getOriginal());
        restored.applyCrop(0,new float[]{0,0,1,0,1,1,0,1});
        waitForCrop(restored);
        var full=restored.getPages().get(0);
        assertEquals(450,full.getWidth());
        assertEquals(650,full.getHeight());
        restored.remove(0);
        assertFalse(restored.getReviewing());
        assertFalse(full.getOriginal().exists());
        assertFalse(full.getImage().exists());
    }

    private static void waitForCrop(ScanSession s) throws Exception {
        long limit=System.nanoTime()+TimeUnit.SECONDS.toNanos(20);
        while (s.getFinishing() && System.nanoTime()<limit) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(80,TimeUnit.MILLISECONDS);
            Thread.sleep(20);
        }
        assertFalse(s.getFinishing());
    }
}

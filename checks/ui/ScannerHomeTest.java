// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app;

import static org.junit.Assert.*;
import android.Manifest;
import dev.offlineoffice.app.scan.ScanSession;
import dev.offlineoffice.app.scan.ScanPage;
import java.util.List;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import dev.offlineoffice.app.scan.ScanActivity;
import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ScannerHomeTest {
    private void settle() {
        androidx.compose.runtime.snapshots.Snapshot.Companion.sendApplyNotifications();
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(500, TimeUnit.MILLISECONDS);
    }

    private Bitmap draw(View view) {
        settle();
        Bitmap bitmap=Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(bitmap));
        return bitmap;
    }

    @Test public void scannerLaunchAndCameraDenial() throws Exception {
        Shadows.shadowOf(RuntimeEnvironment.getApplication()).denyPermissions(Manifest.permission.CAMERA);
        Intent launch;
        try (var home=Robolectric.buildActivity(MainActivity.class).setup()) {
            View root=home.get().getWindow().getDecorView();
            draw(root).recycle();
            assertNull("No permission request before tapping Create PDF",
                Shadows.shadowOf(home.get()).getLastRequestedPermission());
            float dp=root.getResources().getDisplayMetrics().density;
            long now=SystemClock.uptimeMillis();
            for (int action : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
                MotionEvent touch=MotionEvent.obtain(now,now+action*30,action,100*dp,197*dp,0);
                root.dispatchTouchEvent(touch);
                touch.recycle();
            }
            settle();
            launch=Shadows.shadowOf(home.get()).getNextStartedActivity();
            assertNotNull("Create PDF launches scanner",launch);
            assertNotNull(launch.getComponent());
            assertEquals(ScanActivity.class.getName(),launch.getComponent().getClassName());
        }
        try (var scanner=Robolectric.buildActivity(ScanActivity.class,launch).setup()) {
            ScanActivity activity=scanner.get();
            View root=activity.getWindow().getDecorView();
            draw(root).recycle();
            settle();
            var request=Shadows.shadowOf(activity).getLastRequestedPermission();
            assertNotNull("Scanner requests camera access",request);
            assertArrayEquals(new String[]{Manifest.permission.CAMERA},request.requestedPermissions);
            activity.onRequestPermissionsResult(request.requestCode,request.requestedPermissions,
                new int[]{PackageManager.PERMISSION_DENIED});
            Bitmap image=draw(root);
            assertFalse("Scanner allows recovery after denial",activity.isFinishing());
            assertEquals(PackageManager.PERMISSION_DENIED,activity.checkSelfPermission(Manifest.permission.CAMERA));
            File folder=new File(System.getProperty("folio.output"));
            folder.mkdirs();
            try (var out=new FileOutputStream(new File(folder,"scanner-denied.png"))) {
                image.compress(Bitmap.CompressFormat.PNG,100,out);
            }
            var getter = ScanActivity.class.getDeclaredMethod("getScan");
            getter.setAccessible(true);
            ScanSession session = (ScanSession)getter.invoke(activity);
            File temporary = new File(session.getDirectory(),"only.jpg");
            image.eraseColor(android.graphics.Color.WHITE);
            try(var out=new FileOutputStream(temporary)) { assertTrue(image.compress(Bitmap.CompressFormat.JPEG,90,out)); }
            session.getPages().add(new ScanPage(temporary,image.getWidth(),image.getHeight(),List.of()));
            session.finishScan();
            assertTrue(session.getReviewing());
            settle();
            activity.getOnBackPressedDispatcher().onBackPressed();
            for (int i=0;i<10;i++){settle(); Thread.sleep(35);}
            assertFalse(activity.isFinishing());
            var dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog();
            assertNotNull("Back prompts for save or discard",dialog);
            assertTrue(dialog.isShowing());
            var window=dialog.getWindow().getDecorView();
            try(var out=new FileOutputStream(new File(folder,"scan-exit.png"))) {
                draw(window).compress(Bitmap.CompressFormat.PNG,100,out);
            }
            assertTrue(temporary.exists());
            assertFalse(session.getDone());
            long time=SystemClock.uptimeMillis();
            for (int action : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
                MotionEvent tap=MotionEvent.obtain(time,time+action*35,action,window.getWidth()*.41f,window.getHeight()*.77f,0);
                window.dispatchTouchEvent(tap);
                tap.recycle();
            }
            settle();
            assertTrue("Discard closes scanner", activity.isFinishing());
            assertFalse("Discard must not publish any PDF",session.getDone());
        }
    }
}

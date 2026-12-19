// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app;
import static org.junit.Assert.*;
import android.content.Intent;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.net.Uri;
import android.os.Looper;
import android.view.View;
import android.view.MotionEvent;
import android.os.SystemClock;
import java.io.*;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowActivity;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class HomeTest {
    private void settle() {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(500, TimeUnit.MILLISECONDS);
    }
    private void hit(View root, float x, float y) {
        float dp=root.getResources().getDisplayMetrics().density;
        long t=SystemClock.uptimeMillis();
        for (int action: new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}){
            MotionEvent event=MotionEvent.obtain(t,t+action*30,action,x*dp,y*dp,0);
            root.dispatchTouchEvent(event);
            event.recycle();
        }
        settle();
    }
    @Test public void cameraAndScannerAreAbsent() throws Exception {
        Context context=RuntimeEnvironment.getApplication();
        var info=context.getPackageManager().getPackageInfo(context.getPackageName(),
                PackageManager.GET_PERMISSIONS | PackageManager.GET_ACTIVITIES | PackageManager.GET_CONFIGURATIONS);
        if (info.requestedPermissions!=null) for (String permission:info.requestedPermissions)
            assertNotEquals(android.Manifest.permission.CAMERA,permission);
        if (info.reqFeatures!=null) for (var feature:info.reqFeatures)
            assertFalse(feature.name!=null && feature.name.startsWith("android.hardware.camera"));
        assertNotNull(info.activities);
        for (var activity:info.activities)
            assertNotEquals("dev.offlineoffice.app.scan.ScanActivity",activity.name);
    }
    @Test public void fileIntentsResolve() {
        Context context=RuntimeEnvironment.getApplication();
        for (String type:new String[]{"application/msword","application/vnd.ms-powerpoint","application/vnd.ms-excel","application/pdf",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation"}) {
            for(String action:new String[]{Intent.ACTION_VIEW,Intent.ACTION_EDIT,Intent.ACTION_SEND,Intent.ACTION_SEND_MULTIPLE}) {
                Intent i=new Intent(action).setPackage(context.getPackageName());
                if(action.equals(Intent.ACTION_VIEW)||action.equals(Intent.ACTION_EDIT))
                    i.setDataAndType(Uri.parse("content://example.provider/742"),type);
                else i.setType(type);
                assertNotNull(action+" "+type,i.resolveActivity(context.getPackageManager()));
            }
        }
    }
    @Test public void homeAndPicker() throws Exception {
        try (var c=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a=c.get();
            View v=a.getWindow().getDecorView();
            settle();
            Bitmap image=Bitmap.createBitmap(v.getWidth(),v.getHeight(),Bitmap.Config.ARGB_8888);
            v.draw(new Canvas(image));
            File folder=new File(System.getProperty("folio.output"));
            folder.mkdirs();
            try(OutputStream out=new FileOutputStream(new File(folder,"home.png"))) {
                image.compress(Bitmap.CompressFormat.PNG,100,out);
            }
            assertTrue(ToolsHomeTestKt.clickLabel(v,"Open file"));
            ShadowActivity activity=Shadows.shadowOf(a);
            Intent launch=activity.getNextStartedActivity();
            assertNotNull("Open file should launch Android's picker",launch);
            assertEquals(Intent.ACTION_OPEN_DOCUMENT,launch.getAction());
            assertTrue(launch.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE,false));
        }
    }
}

// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app;
import static org.junit.Assert.*;
import android.content.Intent;
import android.content.Context;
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
public class ConvertHomeTest {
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
    @Test public void conversionMenu() throws Exception {
        try (var c=Robolectric.buildActivity(MainActivity.class).setup()) {
            View root=c.get().getWindow().getDecorView();
            settle();
            settle();
            root.draw(new Canvas(Bitmap.createBitmap(root.getWidth(),root.getHeight(),Bitmap.Config.ARGB_8888)));
            assertTrue(ToolsHomeTestKt.clickLabel(root,"Convert"));
            for(int frame=0;frame<12;frame++){androidx.compose.runtime.snapshots.Snapshot.Companion.sendApplyNotifications();settle();Thread.sleep(50);}
            settle();
            android.app.Dialog menu=org.robolectric.shadows.ShadowDialog.getLatestDialog();
            View v;
            if(menu!=null && menu.isShowing()) v=menu.getWindow().getDecorView();
            else {
                Class<?> wm=Class.forName("android.view.WindowManagerGlobal");
                Object manager=wm.getMethod("getInstance").invoke(null);
                java.lang.reflect.Field field=wm.getDeclaredField("mViews");
                field.setAccessible(true);
                java.util.List<?> views=(java.util.List<?>)field.get(manager);
                assertTrue("Convert opens an additional window",views.size()>1);
                v=(View)views.get(views.size()-1);
            }
            assertNotSame(root,v);
            Bitmap image=Bitmap.createBitmap(v.getWidth(),v.getHeight(),Bitmap.Config.ARGB_8888);
            v.draw(new Canvas(image));
            File folder=new File(System.getProperty("folio.output"));
            folder.mkdirs();
            try(OutputStream out=new FileOutputStream(new File(folder,"convert.png"))) {
                image.compress(Bitmap.CompressFormat.PNG,100,out);
            }
            assertTrue("Images to PDF action", ToolsHomeTestKt.clickLabel(v, "Images to PDF")); settle();
            Intent pick=Shadows.shadowOf(c.get()).getNextStartedActivity();
            assertNotNull("Images to PDF opens picker",pick);
            assertEquals(Intent.ACTION_OPEN_DOCUMENT,pick.getAction());
            assertArrayEquals(new String[]{"image/*"},pick.getStringArrayExtra(Intent.EXTRA_MIME_TYPES));
            assertTrue(pick.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE,false));
        }
    }
}

// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.scan;
import static org.junit.Assert.*;
import android.graphics.*;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import androidx.activity.ComponentActivity;
import androidx.activity.compose.ComponentActivityKt;
import dev.offlineoffice.app.ui.ThemeKt;
import java.io.*;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import kotlin.Unit;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ZoomHomeTest {
    private final File dir=new File(System.getProperty("folio.output"));
    private void settle() throws Exception {
        for(int frame=0; frame<12; frame++) {
            androidx.compose.runtime.snapshots.Snapshot.Companion.sendApplyNotifications();
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(100,TimeUnit.MILLISECONDS);
            Thread.sleep(30);
        }
    }
    private void finger(View root, float x, float y, float dx, float dy) throws Exception {
        long t=SystemClock.uptimeMillis();
        float dp=root.getResources().getDisplayMetrics().density;
        int count=dx==0 && dy==0 ? 1:10;
        for(int step=0;step<=count;step++){
            int action=step==0 ? MotionEvent.ACTION_DOWN : (step==count ? MotionEvent.ACTION_UP : MotionEvent.ACTION_MOVE);
            MotionEvent e=MotionEvent.obtain(t,t+step*24,action,(x+dx*step/count)*dp,(y+dy*step/count)*dp,0);
            root.dispatchTouchEvent(e);
            e.recycle();
        }
        settle();
    }
    private void screenshot(View view, String name) throws Exception {
        Bitmap b=Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(b));
        try(var out=new FileOutputStream(new File(dir,name+".png"))){b.compress(Bitmap.CompressFormat.PNG,100,out);}
        b.recycle();
    }
    @Test public void zoomSteps() throws Exception {
        dir.mkdirs();
        var result=new AtomicReference<Float>();
        var controls=CameraScreenKt.class.getDeclaredMethod("ZoomControls",androidx.camera.core.ZoomState.class,
            boolean.class, kotlin.jvm.functions.Function1.class,androidx.compose.ui.Modifier.class, androidx.compose.runtime.Composer.class,int.class);
        controls.setAccessible(true);
        var zoom=new androidx.camera.core.ZoomState() {
            public float getMinZoomRatio() {return 1f;}
            public float getMaxZoomRatio() {return 4f;}
            public float getZoomRatio() {return 2f;}
            public float getLinearZoom() {return .5f;}
        };
        try(var controller=Robolectric.buildActivity(ComponentActivity.class).setup()){
            var activity=controller.get();
            ComponentActivityKt.setContent(activity,null,(composer,flags)->{
                ThemeKt.AppTheme(true,(child,ignored)->{
                    kotlin.jvm.functions.Function1<Float,Unit> setZoom=x->{result.set(x);return Unit.INSTANCE;};
                    try {
                        controls.invoke(null,zoom,true,setZoom,androidx.compose.ui.Modifier.Companion,child,0);
                    } catch(Exception e) {throw new IllegalStateException(e);}
                    return Unit.INSTANCE;
                },composer,0,0);
                return Unit.INSTANCE;
            });
            var root=activity.getWindow().getDecorView();
            settle();screenshot(root,"zoom-controls");
            finger(root,24,24,0,0);
            assertEquals(2f/1.3f,result.get(),0.001f);
            finger(root,82,24,0,0);
            assertEquals(1f,result.get(),0.001f);
            finger(root,136,24,0,0);
            assertEquals(2f*1.3f,result.get(),0.001f);
        }
    }
}

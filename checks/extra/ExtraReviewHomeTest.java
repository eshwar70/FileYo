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
public class ExtraReviewHomeTest {
    private final File dir=new File(System.getProperty("folio.output"), "review-extra");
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
    private File photo(boolean raw) throws Exception {
        Bitmap b=Bitmap.createBitmap(780,1040,Bitmap.Config.ARGB_8888);
        b.eraseColor(raw ? Color.rgb(73,62,55) : Color.WHITE);
        Canvas c=new Canvas(b);
        if(raw) { c.translate(78,104); c.scale(.8f,.8f); }
        Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
        pen.setColor(Color.WHITE);
        c.drawRect(0,0,780,1040,pen);
        pen.setColor(0xff106254);
        pen.setTextSize(26);c.drawText("FIELD NOTES         /         PROJECT 04",60,100,pen);
        pen.setTextSize(56);pen.setFakeBoldText(true);c.drawText("Page alignment",60,205,pen);
        pen.setFakeBoldText(false);pen.setTextSize(30);c.drawText("A sample page for testing edge adjustment.",60,282,pen);
        pen.setColor(0xffe9f3f0);c.drawRect(60,380,720,790,pen);
        pen.setColor(0xff138068);
        for(int i=0;i<6;i++)c.drawRect(110+95*i,660-(i*147)%250,163+95*i,730,pen);
        c.drawRect(60,896,720,900,pen);
        pen.setTextSize(23);c.drawText("TEST PAGE    /    01",60,965,pen);
        File file=new File(dir,raw ? "review-source.jpg":"review-cropped.jpg");
        try(var out=new FileOutputStream(file)){assertTrue(b.compress(Bitmap.CompressFormat.JPEG,96,out));}
        b.recycle();
        return file;
    }
    @Test public void navigateFullFrameDelete() throws Exception {
        dir.mkdirs();
        File source=photo(true), cropped=photo(false);
        float[] points={.1f,.1f,.9f,.1f,.9f,.9f,.1f,.9f};
        ScanPage page=new ScanPage(cropped,780,1040,List.of(),source,points,points);
        AtomicReference<Integer> deleted = new AtomicReference<>();
        AtomicReference<float[]> result=new AtomicReference<>();
        try(var controller=Robolectric.buildActivity(ComponentActivity.class).setup()){
            var activity=controller.get();
            ComponentActivityKt.setContent(activity,null,(composer,flags)->{
                ThemeKt.AppTheme(true,(child,ignored)->{
                    ScanReviewKt.ScanReview(List.of(page,page),0,false,
                        (index,q)->{assertEquals(1,index.intValue());result.set(q);return Unit.INSTANCE;},
                        index->{deleted.set(index);return Unit.INSTANCE;},()->Unit.INSTANCE,()->Unit.INSTANCE,()->Unit.INSTANCE,child,0);
                    return Unit.INSTANCE;
                },composer,0,0);
                return Unit.INSTANCE;
            });
            var root=activity.getWindow().getDecorView();
            settle();
            screenshot(root,"review-start");
            finger(root,336,754,0,0);
            screenshot(root,"review-next");
            finger(root,184,807,0,0);
            settle();
            finger(root,170,807,0,0);
            screenshot(root,"review-full");
            finger(root,319,807,0,0);
            assertArrayEquals(new float[]{0,0,1,0,1,1,0,1},result.get(),0.001f);
            finger(root,40,24,0,0);
            finger(root,334,24,0,0);
            settle();
            var dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog();
            assertNotNull(dialog);
            assertTrue(dialog.isShowing());
            View view=dialog.getWindow().getDecorView();
            screenshot(view,"review-confirm");
            assertNull(deleted.get());
            finger(view,view.getWidth()/2f-72,view.getHeight()/2f-44,0,0);
            assertEquals(1,deleted.get().intValue());
        }
    }
}

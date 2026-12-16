// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.scan;

import static org.junit.Assert.*;
import android.graphics.*;
import java.io.*;
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ProjectionHomeTest {
    @Test public void jpegCropAndExport() throws Exception {
        File dir = new File(System.getProperty("folio.output"), "camera-test");
        dir.mkdirs();
        List<ScanPage> pages = new ArrayList<>();
        for(int i=0; i<4; i++) {
            Bitmap camera=Bitmap.createBitmap(960,1280,Bitmap.Config.ARGB_8888);
            camera.eraseColor(Color.DKGRAY);
            Canvas c = new Canvas(camera);
            Path paper = new Path();
            paper.moveTo(140,168);paper.lineTo(816,76);paper.lineTo(892,1200);paper.lineTo(92,1100);paper.close();
            Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
            ink.setColor(Color.WHITE);c.drawPath(paper,ink);
            ink.setColor(Color.BLACK);ink.setTextSize(58);
            c.drawText("Page "+(i+1),220,310,ink);
            for(int j=0;j<10;j++) c.drawRect(205,740+30*j,732,746+30*j,ink);
            ink.setColor(new int[]{Color.RED,Color.GREEN,Color.BLUE,Color.MAGENTA}[i]);
            c.drawRect(240,390,715,699,ink);
            File shot=new File(dir,"photo.jpg");
            try(var stream=new FileOutputStream(shot)){assertTrue(camera.compress(Bitmap.CompressFormat.JPEG,94,stream));}
            camera.recycle();
            Bitmap src=ScanActivityKt.decodeShot(shot,2560);
            Bitmap crop=PaperCropKt.cropPaper(src);
            assertNotSame(src,crop);
            assertTrue(crop.getWidth()>750 && crop.getWidth()<900);
            assertTrue(crop.getHeight()>1060 && crop.getHeight()<1200);
            int center=crop.getPixel(crop.getWidth()/2,crop.getHeight()/2);
            assertEquals(ink.getColor() & 0x00f0f0f0,center & 0x00f0f0f0);
            File jpg=new File(dir,i+".jpg");
            try(var stream=new FileOutputStream(jpg)){assertTrue(crop.compress(Bitmap.CompressFormat.JPEG,90,stream));}
            pages.add(new ScanPage(jpg,crop.getWidth(),crop.getHeight(),Collections.emptyList()));
            src.recycle();crop.recycle();
        }
        File pdf=new File(dir,"scan.pdf");
        ScanPdf.INSTANCE.write(pages,pdf);
        assertTrue(pdf.length()>10000);
    }
}

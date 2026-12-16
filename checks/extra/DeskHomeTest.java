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
public class DeskHomeTest {
    @Test public void jpegCropAndExport() throws Exception {
        File dir = new File(System.getProperty("folio.output"), "desk-test");
        dir.mkdirs();
        List<ScanPage> pages = new ArrayList<>();
        for(int i=0; i<4; i++) {
            Bitmap camera=Bitmap.createBitmap(960,1280,Bitmap.Config.ARGB_8888);
            camera.eraseColor(Color.DKGRAY);
            Canvas c = new Canvas(camera);
            Matrix tilt = new Matrix();
            assertTrue(tilt.setPolyToPoly(new float[]{0,0,800,0,800,1100,0,1100},0,
                new float[]{140,168,816,76,892,1200,92,1100},0,4));
            c.concat(tilt);
            Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
            ink.setColor(Color.WHITE);c.drawRect(0,0,800,1100,ink);
            ink.setColor(0xff14413f);ink.setTextSize(28);
            c.drawText("FIELD NOTES     /     0"+(i+1),65,98,ink);
            ink.setTextSize(56);ink.setFakeBoldText(true);
            c.drawText(new String[]{"Document scanning","Page alignment","Image quality","Project review"}[i],60,215,ink);
            ink.setFakeBoldText(false);ink.setTextSize(29);
            c.drawText("A synthetic page for checking perspective.",65,280,ink);
            ink.setColor(new int[]{0xffeff5f5,0xffebf1fc,0xfffbefdf,0xfffbeaf0}[i]);
            c.drawRect(64,350,736,785,ink);
            ink.setColor(0xff186258);
            for(int k=0;k<6;k++)c.drawRect(103+100*k,705-((k+i*2)*131%270),165+100*k,730,ink);
            ink.setTextSize(26);
            c.drawText("Keep all four edges inside the camera frame.",65,885,ink);
            c.drawRect(65,962,735,965,ink);
            c.drawText("TEST PAGE   /   "+(i+1),65,1025,ink);
            File shot=new File(dir,"photo.jpg");
            try(var stream=new FileOutputStream(shot)){assertTrue(camera.compress(Bitmap.CompressFormat.JPEG,94,stream));}
            camera.recycle();
            Bitmap src=ScanActivityKt.decodeShot(shot,2560);
            float[] corners=PaperCropKt.detectPaper(src);assertNotNull(corners); Bitmap crop=PaperCropKt.projectPaper(src,corners);
            assertNotSame(src,crop);
            assertTrue(crop.getWidth()>1050 && crop.getWidth()<1250);
            assertTrue(crop.getHeight()==1600);
            int center=crop.getPixel(crop.getWidth()/2,crop.getHeight()/2);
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

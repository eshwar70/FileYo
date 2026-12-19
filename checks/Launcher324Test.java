// SPDX-License-Identifier: GPL-3.0-or-later
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import java.io.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={36,37},application=android.app.Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class Launcher324Test {
 @Test public void verifyBothLaunchers() throws Exception {
  Context app=RuntimeEnvironment.getApplication();
  Bitmap previous=null;
  for(int mode:new int[]{Configuration.UI_MODE_NIGHT_NO,Configuration.UI_MODE_NIGHT_YES}){
   Configuration config=new Configuration(app.getResources().getConfiguration());
   config.uiMode=(config.uiMode & ~Configuration.UI_MODE_NIGHT_MASK)|mode;
   Context c=app.createConfigurationContext(config);
   for(String name:new String[]{"ic_launcher","ic_launcher_round"}){
    int id=c.getResources().getIdentifier(name,"mipmap",app.getPackageName());
    assertTrue(name+" missing "+app.getPackageName(),id!=0);
    AdaptiveIconDrawable d=(AdaptiveIconDrawable)c.getDrawable(id);
    assertNotNull(d.getMonochrome());
    d.setBounds(0,0,300,300);
    Bitmap b=Bitmap.createBitmap(300,300,Bitmap.Config.ARGB_8888);
    d.draw(new Canvas(b));
    assertEquals(Color.WHITE,b.getPixel(150,150));
    assertEquals(Color.WHITE,b.getPixel(150,18));
    int top=300, bottom=0;
    for(int y=0;y<300;y++)for(int x=0;x<300;x++){
     int p=b.getPixel(x,y);
     if(Color.alpha(p)==255 && Color.blue(p)<250 && Color.red(p)<250){
      top=Math.min(y,top);bottom=Math.max(y,bottom);
     }
    }
    System.out.println(name+" mode="+mode+" top="+top+" bottom="+bottom+" height="+(bottom-top+1));
    assertEquals(210,bottom-top+1,3);
    assertEquals(299,top+bottom,4);
    if(previous!=null)assertTrue(previous.sameAs(b));
    previous=b;
   }
  }
  try(OutputStream os=new FileOutputStream(new File(System.getProperty("folio.output"),"icon.png"))){
   assertTrue(previous.compress(Bitmap.CompressFormat.PNG,100,os));
  }
 }
}

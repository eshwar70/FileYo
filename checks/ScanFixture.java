// SPDX-License-Identifier: GPL-3.0-or-later
// Host fixture for scan_pdf.py. No camera, Android or user data required.
import dev.offlineoffice.app.scan.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.imageio.ImageIO;

public class ScanFixture {
    public static void main(String[] args) throws Exception {
        Locale.setDefault(Locale.FRANCE);
        var pages = new ArrayList<ScanPage>();
        for (int i=0; i<4; i++) {
            int w = i%2==0 ? 800 : 1100, h = 1900-w;
            var bitmap = new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
            var g = bitmap.createGraphics();
            g.setColor(Color.WHITE);
            g.fillRect(0,0,w,h);
            g.setColor(Color.BLUE);
            g.fillRect(0,0,80,80);
            g.setColor(Color.RED);
            g.fillRect(w-80,h-80,80,80);
            g.setColor(Color.BLACK);
            g.setFont(new Font("SansSerif",Font.PLAIN,40));
            var words = switch(i) {
                case 0 -> List.of(new ScanWord("Original",100,102,298,158),
                        new ScanWord("Adjacent",330,102,516,158),new ScanWord("Below",100,176,232,225));
                case 1 -> List.of(new ScanWord("Café",70,550,174,600),new ScanWord("A(B)\\C",300,550,460,600));
                case 2 -> List.<ScanWord>of();
                default -> List.of(new ScanWord("Last",500,700,601,745));
            };
            for (var word : words) g.drawString(word.getText(),word.getLeft(),word.getBottom()-10);
            g.dispose();
            File jpeg = new File(i+".jpg");
            if (!ImageIO.write(bitmap,"jpeg",jpeg)) throw new AssertionError("JPEG encoder unavailable");
            pages.add(new ScanPage(jpeg,w,h,words));
        }
        ScanPdf.INSTANCE.write(pages,new File("scan.pdf"));
        var many = new ArrayList<ScanPage>();
        for (int i=0; i<25; i++) many.addAll(pages);
        ScanPdf.INSTANCE.write(many,new File("long.pdf"));
    }
}

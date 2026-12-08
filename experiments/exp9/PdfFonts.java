import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.text.PDFTextStripper;
import java.io.File;
import java.util.Set;
import java.util.TreeSet;
public class PdfFonts {
  public static void main(String[] a) throws Exception {
    try (PDDocument d = Loader.loadPDF(new File(a[0]))) {
      System.out.println("pages=" + d.getNumberOfPages());
      for (int i = 0; i < d.getNumberOfPages(); i++) {
        PDPage p = d.getPage(i);
        System.out.println("page " + (i+1) + " size=" + p.getMediaBox().getWidth() + "x" + p.getMediaBox().getHeight());
        PDResources res = p.getResources();
        Set<String> names = new TreeSet<>();
        for (var n : res.getFontNames()) {
          PDFont f = res.getFont(n);
          names.add(n.getName() + " -> " + (f == null ? "?" : f.getName()));
        }
        System.out.println("  fonts: " + names);
      }
      PDFTextStripper s = new PDFTextStripper();
      String t = s.getText(d);
      System.out.println("chars=" + t.length());
    }
  }
}

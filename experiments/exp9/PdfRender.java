import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import javax.imageio.ImageIO;
import java.io.File;
public class PdfRender {
  public static void main(String[] a) throws Exception {
    try (PDDocument d = Loader.loadPDF(new File(a[0]))) {
      File out = new File(a[1]); out.mkdirs();
      int dpi = a.length > 2 ? Integer.parseInt(a[2]) : 110;
      PDFRenderer r = new PDFRenderer(d);
      int max = a.length > 3 ? Math.min(Integer.parseInt(a[3]), d.getNumberOfPages()) : d.getNumberOfPages();
      for (int i = 0; i < max; i++) {
        ImageIO.write(r.renderImageWithDPI(i, dpi), "png", new File(out, "p" + (i + 1) + ".png"));
      }
      System.out.println("rendered " + max + " of " + d.getNumberOfPages());
    }
  }
}

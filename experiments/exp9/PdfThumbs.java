import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import javax.imageio.ImageIO;
import java.io.File;
public class PdfThumbs {
  public static void main(String[] a) throws Exception {
    try (PDDocument d = Loader.loadPDF(new File(a[0]))) {
      new File("experiments/exp9/thumbs").mkdirs();
      PDFRenderer r = new PDFRenderer(d);
      for (int i = 0; i < d.getNumberOfPages(); i++) {
        ImageIO.write(r.renderImageWithDPI(i, 80), "png", new File("experiments/exp9/thumbs/p" + (i + 1) + ".png"));
      }
      System.out.println("rendered " + d.getNumberOfPages());
    }
  }
}

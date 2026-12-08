import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import java.io.File;
public class PdfSearch {
  public static void main(String[] a) throws Exception {
    try (PDDocument d = Loader.loadPDF(new File(a[0]))) {
      String t = new PDFTextStripper().getText(d);
      System.out.println("hash=" + t.contains("5b90fd3"));
      System.out.println("pending=" + t.contains("待提交"));
      System.out.println("round2hash=" + t.contains("10311a7"));
      System.out.println("pages=" + d.getNumberOfPages());
    }
  }
}

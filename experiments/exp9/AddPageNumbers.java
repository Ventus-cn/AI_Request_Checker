import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.common.PDRectangle;

import java.io.File;
import java.io.IOException;

public class AddPageNumbers {
  public static void main(String[] args) throws IOException {
    if (args.length < 2) {
      System.err.println("usage: AddPageNumbers input.pdf output.pdf");
      System.exit(2);
    }
    try (PDDocument doc = Loader.loadPDF(new File(args[0]))) {
      PDType0Font font = PDType0Font.load(doc, new File("C:/Windows/Fonts/simhei.ttf"));
      float size = 9f;
      for (int i = 0; i < doc.getNumberOfPages(); i++) {
        PDPage page = doc.getPage(i);
        PDRectangle box = page.getMediaBox();
        String text = "第 " + (i + 1) + " 页";
        float width = font.getStringWidth(text) / 1000f * size;
        try (PDPageContentStream cs = new PDPageContentStream(doc, page,
            PDPageContentStream.AppendMode.APPEND, true, true)) {
          cs.beginText();
          cs.setFont(font, size);
          cs.newLineAtOffset((box.getWidth() - width) / 2f, 18f);
          cs.showText(text);
          cs.endText();
        }
      }
      doc.save(args[1]);
    }
  }
}

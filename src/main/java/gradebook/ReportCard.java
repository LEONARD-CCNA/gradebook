package gradebook;

import gradebook.Gradebook.Classroom;
import gradebook.Results.ClassResult;
import gradebook.Results.StudentResult;
import gradebook.Results.SubjectResult;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.springframework.stereotype.Component;

/** Draws report cards as a PDF, one A4 page for each student. */
@Component
public class ReportCard {
    private static final float LEFT = 56;
    private static final float RIGHT = PDRectangle.A4.getWidth() - 56;
    private static final Color INK = new Color(0x1d, 0x24, 0x2b);
    private static final Color SOFT = new Color(0x5c, 0x68, 0x73);
    private static final Color LINE = new Color(0xd5, 0xda, 0xdf);
    private static final Color BLUE = new Color(0x25, 0x7d, 0xe0);
    private static final Color TRACK = new Color(0xe9, 0xee, 0xf3);
    private static final PDFont BOLD = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);

    private final Settings settings;

    public ReportCard(Settings settings) {
        this.settings = settings;
    }

    public byte[] draw(Classroom classroom, ClassResult result, List<StudentResult> students) {
        try (PDDocument pdf = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            // This font comes with PDFBox and is embedded, because the built-in ones can't write every name.
            PDFont font;
            try (InputStream in = PDDocument.class.getResourceAsStream("/org/apache/pdfbox/resources/ttf/LiberationSans-Regular.ttf")) {
                font = PDType0Font.load(pdf, in);
            }
            pdf.getDocumentInformation().setTitle("Report cards, " + classroom.name() + ", " + classroom.term());
            for (StudentResult student : students) {
                PDPage page = new PDPage(PDRectangle.A4);
                pdf.addPage(page);
                try (PDPageContentStream content = new PDPageContentStream(pdf, page)) {
                    new Page(content, font).card(classroom, result, student);
                }
            }
            pdf.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private final class Page {
        private final PDPageContentStream content;
        private final PDFont font;

        Page(PDPageContentStream content, PDFont font) {
            this.content = content;
            this.font = font;
        }

        void card(Classroom classroom, ClassResult result, StudentResult r) throws IOException {
            text(BOLD, 11, BLUE, LEFT, 780, "REPORT CARD");
            textRight(font, 11, SOFT, RIGHT, 780, classroom.name() + ", " + classroom.term());
            text(font, 24, INK, LEFT, 742, fit(font, 24, r.student().name(), RIGHT - LEFT));
            text(font, 11, SOFT, LEFT, 722, "Number " + r.student().number());

            float y = 684;
            text(BOLD, 9, SOFT, LEFT, y, "SUBJECT");
            textRight(BOLD, 9, SOFT, 268, y, "MARK");
            text(BOLD, 9, SOFT, 288, y, "GRADE");
            text(BOLD, 9, SOFT, 336, y, "MARK AND CLASS AVERAGE, 0 TO 100");
            line(y - 8);
            float step = Math.min(27, 330f / Math.max(1, r.subjects().size()));
            y -= 8 + step * 0.65f;
            for (SubjectResult s : r.subjects()) {
                float size = Math.min(11, step * 0.6f);
                text(font, size, INK, LEFT, y, fit(font, size, s.subject().name(), 165));
                if (s.percent() == null) {
                    text(font, size, SOFT, 240, y, s.missing() + (s.missing() == 1 ? " mark not in yet" : " marks not in yet"));
                } else {
                    textRight(font, size, INK, 268, y, s.percent().toPlainString());
                    text(BOLD, size, INK, 298, y, s.band().grade());
                    bar(y + size * 0.36f, Math.min(8, step * 0.45f), s.percent(), result.summary(s.subject()).average());
                }
                y -= step;
            }
            y += step * 0.35f;
            line(y);
            fill(TRACK, 336, y - 19, 14, 7);
            fill(BLUE, 336, y - 19, 9, 7);
            text(font, 9, SOFT, 354, y - 18, "this student");
            fill(INK, 418, y - 21, 1.5f, 11);
            text(font, 9, SOFT, 425, y - 18, "class average");

            y -= 74;
            if (r.average() == null) {
                text(font, 13, INK, LEFT, y, r.missing() == 0 ? "No marks count for this student." : "There is no average yet, because " + r.missing() + (r.missing() == 1 ? " mark is" : " marks are") + " not in.");
            } else {
                figure(LEFT, y, "AVERAGE", r.average().toPlainString() + "%");
                figure(LEFT + 130, y, "GRADE", r.band().grade());
                text(font, 11, SOFT, LEFT + 130 + 24, y, r.band().remark());
                figure(LEFT + 330, y, "POSITION", r.position() + " of " + result.ranked());
            }
            y -= 48;
            if (!r.student().comment().isEmpty()) {
                text(BOLD, 9, SOFT, LEFT, y, "COMMENT");
                for (String row : wrap(r.student().comment(), 11, RIGHT - LEFT)) {
                    y -= 16;
                    text(font, 11, INK, LEFT, y, row);
                }
            }
            for (int i = 0; i < 2; i++) {
                float x = LEFT + i * 260;
                content.setStrokingColor(SOFT);
                content.moveTo(x, 112);
                content.lineTo(x + 210, 112);
                content.stroke();
                text(font, 9, SOFT, x, 99, i == 0 ? "Class teacher" : "Parent or guardian");
            }
            List<String> key = new ArrayList<>();
            settings.bands().forEach(b -> key.add(b.grade() + " from " + b.from().toPlainString()));
            text(font, 9, SOFT, LEFT, 60, "Grades: " + String.join(", ", key) + ".");
        }

        private void figure(float x, float y, String label, String value) throws IOException {
            text(BOLD, 9, SOFT, x, y + 24, label);
            text(font, 20, INK, x, y, value);
        }

        private void bar(float middle, float height, BigDecimal mark, BigDecimal average) throws IOException {
            float width = RIGHT - 336;
            fill(TRACK, 336, middle - height / 2, width, height);
            fill(BLUE, 336, middle - height / 2, width * mark.floatValue() / 100, height);
            fill(INK, 336 + width * average.floatValue() / 100 - 0.75f, middle - height / 2 - 2, 1.5f, height + 4);
        }

        private void fill(Color color, float x, float y, float width, float height) throws IOException {
            content.setNonStrokingColor(color);
            content.addRect(x, y, width, height);
            content.fill();
        }

        private void line(float y) throws IOException {
            content.setStrokingColor(LINE);
            content.moveTo(LEFT, y);
            content.lineTo(RIGHT, y);
            content.stroke();
        }

        private void text(PDFont with, float size, Color color, float x, float y, String value) throws IOException {
            content.beginText();
            content.setNonStrokingColor(color);
            content.setFont(with, size);
            content.newLineAtOffset(x, y);
            content.showText(writable(with, value));
            content.endText();
        }

        private void textRight(PDFont with, float size, Color color, float x, float y, String value) throws IOException {
            text(with, size, color, x - width(with, size, value), y, value);
        }

        private List<String> wrap(String value, float size, float width) throws IOException {
            List<String> rows = new ArrayList<>();
            String row = "";
            for (String word : value.split(" ")) {
                String longer = row.isEmpty() ? word : row + " " + word;
                if (!row.isEmpty() && width(font, size, longer) > width) {
                    rows.add(row);
                    row = word;
                } else {
                    row = longer;
                }
            }
            rows.add(fit(font, size, row, width));
            return rows;
        }

        private static String fit(PDFont with, float size, String value, float width) throws IOException {
            String shorter = value;
            while (width(with, size, shorter) > width) {
                shorter = shorter.substring(0, shorter.length() - (shorter.endsWith("…") ? 2 : 1)) + "…";
            }
            return shorter;
        }

        private static float width(PDFont with, float size, String value) throws IOException {
            return with.getStringWidth(writable(with, value)) / 1000 * size;
        }

        /** Swaps a letter that the font does not have for a question mark. Without this, one emoji stops the whole class. */
        private static String writable(PDFont with, String value) {
            StringBuilder out = new StringBuilder();
            value.codePoints().forEach(c -> {
                String letter = Character.toString(c);
                try {
                    with.encode(letter);
                    out.append(letter);
                } catch (IOException | IllegalArgumentException e) {
                    out.append('?');
                }
            });
            return out.toString();
        }
    }
}

package gradebook;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = {"spring.datasource.url=jdbc:h2:mem:test", "gradebook.password=for-the-tests"})
@AutoConfigureMockMvc
@Transactional
class GradebookTest {
    @Autowired
    Gradebook book;
    @Autowired
    ReportCard card;
    @Autowired
    MockMvc web;

    long room;
    long maths;
    long test;
    long exam;
    long amina;

    @BeforeEach
    void oneClass() {
        room = book.addClassroom("Form 1", "Term 1");
        maths = book.addSubject(room, "Maths");
        test = book.addAssessment(room, maths, "Test", BigDecimal.valueOf(30), 40);
        exam = book.addAssessment(room, maths, "Exam", BigDecimal.valueOf(100), 60);
        amina = book.addStudent(room, "001", "Amina Noor");
    }

    private String refused(org.junit.jupiter.api.function.Executable work) {
        return assertThrows(BadInput.class, work).getMessage();
    }

    @Test
    void marksAreCheckedTogetherAndSavedTogether() {
        long ben = book.addStudent(room, "002", "Ben Ouma");
        String why = refused(() -> book.enter(room, maths, Map.of(amina + "-" + test, "25", amina + "-" + exam, "101", ben + "-" + test, "ten", ben + "-" + exam, "-4")));
        assertEquals("Nothing was saved. Amina Noor, Exam: 101 is more than 100. Ben Ouma, Test: \"ten\" is not a mark. Type a number from 0 to 30, or x for excused. "
                + "Ben Ouma, Exam: \"-4\" is not a mark. Type a number from 0 to 100, or x for excused.", why);
        assertTrue(book.typed(room).isEmpty());

        book.enter(room, maths, Map.of(amina + "-" + test, " 25.5 ", amina + "-" + exam, "X"));
        assertEquals(Map.of(amina + "-" + test, "25.5", amina + "-" + exam, "x"), book.typed(room));
        assertEquals("85.0", book.results(room).of(amina).average().toPlainString());
        book.enter(room, maths, Map.of(amina + "-" + test, ""));
        assertEquals(Map.of(amina + "-" + exam, "x"), book.typed(room));
    }

    @Test
    void readsACsvFileOrSaysEverythingWrongWithIt() {
        assertEquals(2, book.importCsv(room, "\uFEFFNumber,Name,maths: exam,Maths: Test\r\n001,Amina Noor,70,\r\n002,\"Ouma, Ben\",x,12.5\r\n"));
        assertEquals(List.of("Amina Noor", "Ouma, Ben"), book.students(room).stream().map(Results.Student::name).toList());
        assertEquals("number,name,Maths: Test,Maths: Exam\r\n001,Amina Noor,,70\r\n002,\"Ouma, Ben\",12.5,x\r\n", book.exportCsv(room));
        assertEquals(2, book.importCsv(room, book.exportCsv(room)));

        assertTrue(refused(() -> book.importCsv(room, "who,what\n1,2")).startsWith("The first row has to be"));
        assertTrue(refused(() -> book.importCsv(room, "number,name,Art: Exam\n")).startsWith("There is no test called \"Art: Exam\""));
        assertEquals("Nothing was saved. Row 2: 200 is more than 100. Row 4: number 003 is there twice.",
                refused(() -> book.importCsv(room, "number,name,Maths: Exam\n001,Amina Noor,200\n003,Cate,5\n003,Dan,6\n")));
    }

    @Test
    void anExportCannotRunAsAFormula() {
        book.addStudent(room, "003", "=1+1");
        assertTrue(book.exportCsv(room).contains("003,'=1+1,"));
    }

    @Test
    void aNewTermKeepsTheClassAndNotTheMarks() {
        book.enter(room, maths, Map.of(amina + "-" + test, "20"));
        long next = book.copyClassroom(room, "Term 2");
        assertEquals("number,name,Maths: Test,Maths: Exam\r\n001,Amina Noor,,\r\n", book.exportCsv(next));
        assertEquals("That class is already here for that term.", refused(() -> book.copyClassroom(room, "Term 2")));
    }

    @Test
    void oneClassCannotReachIntoAnother() {
        long other = book.addClassroom("Form 2", "Term 1");
        assertThrows(NotFound.class, () -> book.removeStudent(other, amina));
        assertThrows(NotFound.class, () -> book.enter(other, maths, Map.of()));
        assertThrows(NotFound.class, () -> book.addAssessment(other, maths, "Quiz", BigDecimal.TEN, 10));
        assertThrows(NotFound.class, () -> book.comment(other, amina, "Hello"));
        book.removeSubject(room, maths);
        assertTrue(book.assessments(room).isEmpty());
    }

    private String read(byte[] pdf, int pages) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            assertEquals(pages, document.getNumberOfPages());
            return new PDFTextStripper().getText(document);
        }
    }

    @Test
    void theReportCardShowsTheSameFiguresAsTheScreen() throws IOException {
        book.enter(room, maths, Map.of(amina + "-" + test, "15", amina + "-" + exam, "90"));
        book.comment(room, amina, "Steady   work.\nWell done.");
        book.addStudent(room, "002", "Ngũgĩ wa Kamĩrĩ 🎓");
        var result = book.results(room);
        String text = read(card.draw(book.classroom(room), result, result.students()), 2);
        for (String part : List.of("Amina Noor", "Form 1, Term 1", "74.0%", "1 of 1", "Steady work. Well done.", "Ngũgĩ wa Kamĩrĩ ?", "2 marks not in yet")) {
            assertTrue(text.contains(part), part + " is not in: " + text);
        }
    }

    @Test
    void aCardWithManySubjectsAndALongCommentStaysOnOnePage() throws IOException {
        for (int i = 0; i < 25; i++) {
            long subject = book.addSubject(room, "Subject number " + i + " with quite a long name");
            book.addAssessment(room, subject, "Exam", BigDecimal.valueOf(100), 100);
        }
        book.comment(room, amina, "word ".repeat(60));
        var result = book.results(room);
        assertTrue(read(card.draw(book.classroom(room), result, result.students()), 1).contains("Parent or guardian"));
    }

    @Test
    void everythingNeedsASignIn() throws Exception {
        for (String page : List.of("/", "/classes/" + room, "/classes/" + room + "/cards.pdf", "/classes/" + room + "/marks.csv")) {
            web.perform(get(page)).andExpect(redirectedUrl("/sign-in"));
        }
        web.perform(post("/classes").with(user("teacher")).param("name", "X").param("term", "Y")).andExpect(status().isForbidden());
    }

    @Test
    void mistakesStayOnThePage() throws Exception {
        String page = "/classes/" + room + "/subjects/" + maths;
        web.perform(post(page).with(user("teacher")).with(csrf()).param(amina + "-" + exam, "900"))
                .andExpect(redirectedUrl(page)).andExpect(flash().attribute("error", "Nothing was saved. Amina Noor, Exam: 900 is more than 100."))
                .andExpect(flash().attribute("typed", Matchers.hasEntry(amina + "-" + exam, "900")));
        web.perform(get(page).with(user("teacher")).flashAttr("typed", Map.of(amina + "-" + exam, "900"))).andExpect(content().string(Matchers.containsString("value=\"900\"")));
        book.enter(room, maths, Map.of(amina + "-" + exam, "64.5"));
        web.perform(get(page).with(user("teacher"))).andExpect(content().string(Matchers.containsString("value=\"64.5\"")));
        web.perform(post("/classes/" + room + "/students").with(user("teacher")).with(csrf()).param("number", "001").param("name", "Someone"))
                .andExpect(redirectedUrl("/classes/" + room + "/setup")).andExpect(flash().attribute("error", "Number 001 is already in this class."));
    }

    @Test
    void namesAreShownAsText() throws Exception {
        book.addStudent(room, "004", "<script>alert(1)</script>");
        String html = web.perform(get("/classes/" + room).with(user("teacher"))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertTrue(html.contains("&lt;script&gt;"));
        assertFalse(html.contains("<script>"));
    }

    @Test
    void anUploadIsRead() throws Exception {
        web.perform(multipart("/classes/" + room + "/import").file(new MockMultipartFile("file", "marks.csv", "text/csv", "number,name,Maths: Exam\n001,Amina Noor,64".getBytes(StandardCharsets.UTF_8))).with(user("teacher")).with(csrf()))
                .andExpect(flash().attribute("message", "Read 1 student."));
        web.perform(get("/classes/" + room + "/marks.csv").with(user("teacher"))).andExpect(content().string(Matchers.containsString("001,Amina Noor,,64")));
    }
}

package gradebook;

import gradebook.Gradebook.Classroom;
import gradebook.Results.ClassResult;
import gradebook.Results.StudentResult;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.servlet.support.RequestContextUtils;

@Controller
public class Pages {
    private final Gradebook book;
    private final ReportCard card;
    private final Settings settings;

    public Pages(Gradebook book, ReportCard card, Settings settings) {
        this.book = book;
        this.card = card;
        this.settings = settings;
    }

    /** Goes back to the page the form was on, with the reason at the top. */
    @ExceptionHandler(BadInput.class)
    String refused(BadInput e, HttpServletRequest request) {
        RequestContextUtils.getOutputFlashMap(request).put("error", e.getMessage());
        String back = request.getRequestURI().replaceFirst("^(/classes/\\d+).*", "$1/setup");
        if (request.getRequestURI().endsWith("/comment")) {
            back = request.getRequestURI().replaceFirst("/comment$", "");
        }
        return "redirect:" + (back.equals("/classes") ? "/" : back);
    }

    @GetMapping("/sign-in")
    String signIn() {
        return "sign-in";
    }

    @GetMapping("/")
    String home(Model model) {
        model.addAttribute("classes", book.classrooms());
        return "home";
    }

    @PostMapping("/classes")
    String addClass(@RequestParam String name, @RequestParam String term) {
        return "redirect:/classes/" + book.addClassroom(name, term) + "/setup";
    }

    @GetMapping("/classes/{id}")
    String results(@PathVariable long id, Model model) {
        describe(id, model);
        model.addAttribute("result", book.results(id));
        model.addAttribute("bands", settings.bands());
        return "results";
    }

    private void describe(long id, Model model) {
        model.addAttribute("room", book.classroom(id));
        model.addAttribute("subjects", book.subjects(id));
        model.addAttribute("assessments", book.assessments(id));
        model.addAttribute("students", book.students(id));
    }

    @GetMapping("/classes/{id}/setup")
    String setup(@PathVariable long id, Model model) {
        describe(id, model);
        return "setup";
    }

    @PostMapping("/classes/{id}/students")
    String addStudent(@PathVariable long id, @RequestParam String number, @RequestParam String name) {
        book.addStudent(id, number, name);
        return "redirect:/classes/" + id + "/setup";
    }

    @PostMapping("/classes/{id}/subjects")
    String addSubject(@PathVariable long id, @RequestParam String name) {
        book.addSubject(id, name);
        return "redirect:/classes/" + id + "/setup";
    }

    @PostMapping("/classes/{id}/assessments")
    String addAssessment(@PathVariable long id, @RequestParam long subject, @RequestParam String name, @RequestParam BigDecimal outOf, @RequestParam int weight) {
        book.addAssessment(id, subject, name, outOf, weight);
        return "redirect:/classes/" + id + "/setup";
    }

    @PostMapping("/classes/{id}/remove")
    String remove(@PathVariable long id, @RequestParam String what, @RequestParam long which) {
        switch (what) {
            case "student" -> book.removeStudent(id, which);
            case "subject" -> book.removeSubject(id, which);
            case "assessment" -> book.removeAssessment(id, which);
            default -> throw new NotFound();
        }
        return "redirect:/classes/" + id + "/setup";
    }

    @PostMapping("/classes/{id}/copy")
    String copy(@PathVariable long id, @RequestParam String term) {
        return "redirect:/classes/" + book.copyClassroom(id, term) + "/setup";
    }

    @GetMapping("/classes/{id}/subjects/{subject}")
    String marks(@PathVariable long id, @PathVariable long subject, Model model) {
        describe(id, model);
        model.addAttribute("subject", book.subjects(id).stream().filter(s -> s.id() == subject).findFirst().orElseThrow(NotFound::new));
        if (!model.containsAttribute("typed")) {
            model.addAttribute("typed", book.typed(id));
        }
        return "marks";
    }

    @PostMapping("/classes/{id}/subjects/{subject}")
    String enter(@PathVariable long id, @PathVariable long subject, @RequestParam Map<String, String> typed, RedirectAttributes flash) {
        try {
            book.enter(id, subject, typed);
            flash.addFlashAttribute("message", "Saved.");
        } catch (BadInput e) {
            flash.addFlashAttribute("error", e.getMessage());
            flash.addFlashAttribute("typed", typed); // what was typed stays on the page, mistakes included
        }
        return "redirect:/classes/" + id + "/subjects/" + subject;
    }

    @GetMapping("/classes/{id}/students/{student}")
    String student(@PathVariable long id, @PathVariable long student, Model model) {
        ClassResult result = book.results(id);
        describe(id, model);
        model.addAttribute("typed", book.typed(id));
        model.addAttribute("result", result);
        model.addAttribute("r", result.of(student));
        return "student";
    }

    @PostMapping("/classes/{id}/students/{student}/comment")
    String comment(@PathVariable long id, @PathVariable long student, @RequestParam String comment, RedirectAttributes flash) {
        book.comment(id, student, comment);
        flash.addFlashAttribute("message", "Saved.");
        return "redirect:/classes/" + id + "/students/" + student;
    }

    @GetMapping("/classes/{id}/students/{student}/card.pdf")
    ResponseEntity<byte[]> card(@PathVariable long id, @PathVariable long student) {
        Classroom classroom = book.classroom(id);
        ClassResult result = book.results(id);
        StudentResult one = result.of(student);
        return file(MediaType.APPLICATION_PDF, "Report card, " + one.student().name() + ", " + classroom.term() + ".pdf", card.draw(classroom, result, List.of(one)));
    }

    @GetMapping("/classes/{id}/cards.pdf")
    ResponseEntity<byte[]> cards(@PathVariable long id) {
        Classroom classroom = book.classroom(id);
        ClassResult result = book.results(id);
        if (result.students().isEmpty()) {
            throw new BadInput("Add some students first.");
        }
        return file(MediaType.APPLICATION_PDF, "Report cards, " + classroom.name() + ", " + classroom.term() + ".pdf", card.draw(classroom, result, result.students()));
    }

    @GetMapping("/classes/{id}/marks.csv")
    ResponseEntity<byte[]> export(@PathVariable long id) {
        Classroom classroom = book.classroom(id);
        return file(new MediaType("text", "csv", StandardCharsets.UTF_8), "Marks, " + classroom.name() + ", " + classroom.term() + ".csv", book.exportCsv(id).getBytes(StandardCharsets.UTF_8));
    }

    @PostMapping("/classes/{id}/import")
    String importMarks(@PathVariable long id, @RequestParam MultipartFile file, RedirectAttributes flash) throws IOException {
        int rows = book.importCsv(id, new String(file.getBytes(), StandardCharsets.UTF_8));
        flash.addFlashAttribute("message", "Read " + rows + (rows == 1 ? " student." : " students."));
        return "redirect:/classes/" + id;
    }

    private static ResponseEntity<byte[]> file(MediaType type, String name, byte[] bytes) {
        return ResponseEntity.ok().contentType(type)
                .header(HttpHeaders.CONTENT_DISPOSITION, (type.equals(MediaType.APPLICATION_PDF) ? ContentDisposition.inline() : ContentDisposition.attachment()).filename(name, StandardCharsets.UTF_8).build().toString())
                .body(bytes);
    }
}

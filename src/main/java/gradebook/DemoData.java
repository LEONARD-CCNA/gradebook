package gradebook;

import java.math.BigDecimal;
import java.util.List;
import java.util.Random;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** A made-up class of ten with five subjects, for trying things out. Only runs with the demo profile. */
@Component
@Profile("demo")
class DemoData implements CommandLineRunner {
    static final List<String> NAMES = List.of("Achieng Otieno", "Brian Kamau", "Cynthia Mwende", "Daudi Kiplagat", "Esther Njoki", "Farah Abdi", "Grace Atieno", "Hassan Juma", "Ivy Chebet", "James Mutua");

    private final Gradebook book;

    DemoData(Gradebook book) {
        this.book = book;
    }

    @Override
    public void run(String... args) {
        long id = book.addClassroom("Form 2 East", "Term 1, 2027");
        List<String> subjects = List.of("Maths", "English", "Kiswahili", "Biology", "Geography");
        for (String name : subjects) {
            long subject = book.addSubject(id, name);
            book.addAssessment(id, subject, "Test 1", BigDecimal.valueOf(30), 20);
            book.addAssessment(id, subject, "Test 2", BigDecimal.valueOf(30), 20);
            book.addAssessment(id, subject, "Exam", BigDecimal.valueOf(100), 60);
        }
        Random random = new Random(12);
        StringBuilder csv = new StringBuilder("number,name");
        subjects.forEach(s -> csv.append(",%1$s: Test 1,%1$s: Test 2,%1$s: Exam".formatted(s)));
        for (int i = 0; i < NAMES.size(); i++) {
            csv.append("\n").append("F2E-%02d".formatted(i + 1)).append(',').append(NAMES.get(i));
            double able = 0.5 + 0.045 * ((i * 7) % 10);
            for (int s = 0; s < subjects.size(); s++) {
                double here = able + random.nextGaussian() * 0.07;
                for (int most : new int[] {30, 30, 100}) {
                    csv.append(',').append(Math.clamp(Math.round((here + random.nextGaussian() * 0.05) * most), 0, most));
                }
            }
        }
        String text = csv.toString();
        book.importCsv(id, text.substring(0, text.lastIndexOf(',') + 1)); // the last exam mark is left for you to type
        long first = book.results(id).students().getFirst().student().id();
        book.comment(id, first, "A very good term. Keep reading widely, and help the others in your study group.");
    }
}

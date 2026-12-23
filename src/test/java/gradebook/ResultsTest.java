package gradebook;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import gradebook.Results.Assessment;
import gradebook.Results.ClassResult;
import gradebook.Results.Mark;
import gradebook.Results.Student;
import gradebook.Results.Subject;
import gradebook.Settings.Band;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ResultsTest {
    private static final Settings SETTINGS = new Settings("teacher", "long-enough", List.of(band("A", 80), band("B", 70), band("C", 60), band("D", 50), band("F", 0)));

    private static Band band(String grade, int from) {
        return new Band(grade, BigDecimal.valueOf(from), "");
    }

    /** One subject with tests out of 100 that count the same, and a row of marks for each student. "" is not in yet and x is excused. */
    private static ClassResult work(String... rows) {
        List<Student> students = new ArrayList<>();
        List<Mark> marks = new ArrayList<>();
        int tests = rows[0].split(",", -1).length;
        List<Assessment> assessments = new ArrayList<>();
        for (int t = 0; t < tests; t++) {
            assessments.add(new Assessment(t, 1, "Test " + t, BigDecimal.valueOf(100), 1));
        }
        for (int s = 0; s < rows.length; s++) {
            students.add(new Student(s, "" + s, "Student " + s, ""));
            String[] cells = rows[s].split(",", -1);
            for (int t = 0; t < tests; t++) {
                if (!cells[t].isEmpty()) {
                    marks.add(new Mark(s, t, cells[t].equals("x") ? null : new BigDecimal(cells[t])));
                }
            }
        }
        return Results.work(SETTINGS, students, List.of(new Subject(1, "Maths")), assessments, marks);
    }

    @ParameterizedTest
    @CsvSource({"100,A", "80,A", "79.95,A", "79.94,B", "70,B", "69.9,C", "60,C", "59.9,D", "50,D", "49.9,F", "0,F"})
    void gradesAtTheEdges(String mark, String grade) {
        assertEquals(grade, work(mark).of(0).band().grade());
    }

    @Test
    void fiveMarksMakeAnAverage() {
        assertEquals("71.4", work("85,62,70,91,49").of(0).average().toPlainString());
        assertEquals("66.7", work("100,100,0").of(0).average().toPlainString());
    }

    @Test
    void testsCountByWeightAndNotBySize() {
        List<Assessment> tests = List.of(new Assessment(1, 1, "Test", BigDecimal.valueOf(30), 40), new Assessment(2, 1, "Exam", BigDecimal.valueOf(100), 60));
        ClassResult result = Results.work(SETTINGS, List.of(new Student(1, "1", "Amina", "")), List.of(new Subject(1, "Maths")), tests, List.of(new Mark(1, 1, new BigDecimal("15")), new Mark(1, 2, new BigDecimal("90"))));
        assertEquals("74.0", result.of(1).average().toPlainString()); // 50% of 40 and 90% of 60
    }

    @Test
    void anExcusedTestIsLeftOutAndAMissingOneIsWaitedFor() {
        ClassResult result = work("60,x,80", "60,,80", "x,x,x");
        assertEquals("70.0", result.of(0).average().toPlainString());
        assertNull(result.of(1).average());
        assertEquals(1, result.of(1).missing());
        assertNull(result.of(2).average());
        assertEquals(0, result.of(2).missing());
        assertEquals("70.0", result.subjects().getFirst().average().toPlainString());
    }

    @Test
    void equalAveragesShareAPosition() {
        ClassResult result = work("70", "90", "70", "50", "");
        assertEquals(Arrays.asList(1, 2, 2, 4, null), result.students().stream().map(Results.StudentResult::position).toList());
        assertEquals(4, result.ranked());
        assertEquals(List.of(1L, 2L, 0L, 1L, 0L), List.copyOf(result.subjects().getFirst().grades().values()));
    }

    @Test
    void aClassWithNothingInItIsNotAnError() {
        assertEquals(0, Results.work(SETTINGS, List.of(), List.of(new Subject(1, "Maths")), List.of(), List.of()).ranked());
    }

    @Test
    void refusesBandsThatLeaveAMarkWithoutAGrade() {
        assertThrows(IllegalStateException.class, () -> new Settings("t", "long-enough", List.of(band("A", 80), band("B", 40))));
        assertThrows(IllegalStateException.class, () -> new Settings("t", "long-enough", List.of(band("B", 40), band("A", 80), band("F", 0))));
        assertThrows(IllegalStateException.class, () -> new Settings("t", "short", List.of(band("F", 0))));
    }
}

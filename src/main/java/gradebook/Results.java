package gradebook;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Turns marks into percentages, grades and positions. Nothing here touches the database, and every figure is a
 * BigDecimal, because 0.1 + 0.2 is not 0.3 in a double and a mark on a grade boundary matters to somebody.
 */
public final class Results {
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private Results() {}

    public record Student(long id, String number, String name, String comment) {}

    public record Subject(long id, String name) {}

    public record Assessment(long id, long subjectId, String name, BigDecimal outOf, int weight) {}

    /** {@code score} is null when the student was excused. */
    public record Mark(long studentId, long assessmentId, BigDecimal score) {}

    /** {@code percent} and {@code band} are null until every mark is in. */
    public record SubjectResult(Subject subject, BigDecimal percent, Settings.Band band, int missing) {}

    /** {@code average}, {@code band} and {@code position} are null until every subject has a result. */
    public record StudentResult(Student student, List<SubjectResult> subjects, BigDecimal average, Settings.Band band, Integer position) {
        public Optional<SubjectResult> in(Subject subject) {
            return subjects.stream().filter(s -> s.subject().equals(subject)).findFirst();
        }

        public int missing() {
            return subjects.stream().mapToInt(SubjectResult::missing).sum();
        }
    }

    public record SubjectSummary(Subject subject, BigDecimal average, BigDecimal highest, BigDecimal lowest, Map<String, Long> grades) {}

    public record ClassResult(List<StudentResult> students, List<SubjectSummary> subjects) {
        public StudentResult of(long studentId) {
            return students.stream().filter(s -> s.student().id() == studentId).findFirst().orElseThrow(NotFound::new);
        }

        public SubjectSummary summary(Subject subject) {
            return subjects.stream().filter(s -> s.subject().equals(subject)).findFirst().orElseThrow(NotFound::new);
        }

        public long ranked() {
            return students.stream().filter(s -> s.position() != null).count();
        }
    }

    /**
     * The weighted share of the marks that count. An excused assessment is left out and the rest carry its weight.
     * Null when every one was excused.
     */
    static BigDecimal percent(List<Assessment> assessments, Map<Long, BigDecimal> scores) {
        BigDecimal earned = BigDecimal.ZERO;
        int weights = 0;
        for (Assessment a : assessments) {
            BigDecimal score = scores.get(a.id());
            if (score != null) {
                earned = earned.add(score.multiply(BigDecimal.valueOf(a.weight())).divide(a.outOf(), 12, RoundingMode.HALF_UP));
                weights += a.weight();
            }
        }
        return weights == 0 ? null : round(earned.multiply(HUNDRED).divide(BigDecimal.valueOf(weights), 10, RoundingMode.HALF_UP));
    }

    /**
     * One decimal place, once, before the grade is looked up. A card can then never show 80.0 next to a B, which it
     * would if 79.96 were graded first and rounded after.
     */
    private static BigDecimal round(BigDecimal value) {
        return value.setScale(1, RoundingMode.HALF_UP);
    }

    private static BigDecimal average(List<BigDecimal> values) {
        return round(values.stream().reduce(BigDecimal.ZERO, BigDecimal::add).divide(BigDecimal.valueOf(values.size()), 10, RoundingMode.HALF_UP));
    }

    public static ClassResult work(Settings settings, List<Student> students, List<Subject> subjects, List<Assessment> assessments, List<Mark> marks) {
        Map<Long, Map<Long, BigDecimal>> byStudent = new LinkedHashMap<>();
        for (Mark m : marks) {
            byStudent.computeIfAbsent(m.studentId(), id -> new LinkedHashMap<>()).put(m.assessmentId(), m.score());
        }
        List<StudentResult> results = new ArrayList<>();
        for (Student student : students) {
            Map<Long, BigDecimal> scores = byStudent.getOrDefault(student.id(), Map.of());
            List<SubjectResult> perSubject = new ArrayList<>();
            for (Subject subject : subjects) {
                List<Assessment> mine = assessments.stream().filter(a -> a.subjectId() == subject.id()).toList();
                if (mine.isEmpty()) {
                    continue;
                }
                int missing = (int) mine.stream().filter(a -> !scores.containsKey(a.id())).count();
                BigDecimal percent = missing > 0 ? null : percent(mine, scores);
                if (missing > 0 || percent != null) { // a subject somebody is wholly excused from does not count for them
                    perSubject.add(new SubjectResult(subject, percent, percent == null ? null : settings.band(percent), missing));
                }
            }
            boolean complete = !perSubject.isEmpty() && perSubject.stream().allMatch(s -> s.percent() != null);
            BigDecimal average = complete ? average(perSubject.stream().map(SubjectResult::percent).toList()) : null;
            results.add(new StudentResult(student, perSubject, average, average == null ? null : settings.band(average), null));
        }
        List<SubjectSummary> summaries = subjects.stream().map(s -> summary(settings, s, results)).toList();
        return new ClassResult(rank(results), summaries);
    }

    /** Equal averages share a position and the next one is skipped: 1, 2, 2, 4. */
    private static List<StudentResult> rank(List<StudentResult> results) {
        return results.stream().map(r -> {
            Integer position = r.average() == null ? null
                    : 1 + (int) results.stream().filter(o -> o.average() != null && o.average().compareTo(r.average()) > 0).count();
            return new StudentResult(r.student(), r.subjects(), r.average(), r.band(), position);
        }).sorted(Comparator.comparing(StudentResult::position, Comparator.nullsLast(Comparator.naturalOrder())).thenComparing(r -> r.student().name())).toList();
    }

    private static SubjectSummary summary(Settings settings, Subject subject, List<StudentResult> results) {
        List<SubjectResult> done = results.stream().map(r -> r.in(subject).orElse(null)).filter(Objects::nonNull).filter(r -> r.percent() != null).toList();
        Map<String, Long> grades = new LinkedHashMap<>();
        settings.bands().forEach(b -> grades.put(b.grade(), done.stream().filter(r -> r.band().equals(b)).count()));
        if (done.isEmpty()) {
            return new SubjectSummary(subject, null, null, null, grades);
        }
        List<BigDecimal> percents = done.stream().map(SubjectResult::percent).toList();
        return new SubjectSummary(subject, average(percents), percents.stream().max(Comparator.naturalOrder()).orElseThrow(), percents.stream().min(Comparator.naturalOrder()).orElseThrow(), grades);
    }
}

package gradebook;

import gradebook.Results.Assessment;
import gradebook.Results.Mark;
import gradebook.Results.Student;
import gradebook.Results.Subject;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Everything that is kept: classes, students, subjects, assessments and marks. */
@Service
@Transactional
public class Gradebook {
    /** What a teacher types for a student who was excused. */
    static final String EXCUSED = "x";

    private final JdbcClient db;
    private final Settings settings;

    public Gradebook(JdbcClient db, Settings settings) {
        this.db = db;
        this.settings = settings;
    }

    public record Classroom(long id, String name, String term) {}

    public List<Classroom> classrooms() {
        return db.sql("SELECT id, name, term FROM classroom ORDER BY id DESC").query(Classroom.class).list();
    }

    public Classroom classroom(long id) {
        return db.sql("SELECT id, name, term FROM classroom WHERE id = ?").param(id).query(Classroom.class).optional().orElseThrow(NotFound::new);
    }

    public List<Student> students(long classroom) {
        return db.sql("SELECT id, number, name, comment FROM student WHERE classroom_id = ? ORDER BY name, number").param(classroom).query(Student.class).list();
    }

    public List<Subject> subjects(long classroom) {
        return db.sql("SELECT id, name FROM subject WHERE classroom_id = ? ORDER BY id").param(classroom).query(Subject.class).list();
    }

    public List<Assessment> assessments(long classroom) {
        return db.sql("SELECT a.id, a.subject_id, a.name, a.out_of, a.weight FROM assessment a JOIN subject s ON s.id = a.subject_id WHERE s.classroom_id = ? ORDER BY a.id").param(classroom).query(Assessment.class).list();
    }

    private List<Mark> marks(long classroom) {
        return db.sql("SELECT m.student_id, m.assessment_id, m.score FROM mark m JOIN student s ON s.id = m.student_id WHERE s.classroom_id = ?").param(classroom).query(Mark.class).list();
    }

    public Results.ClassResult results(long classroom) {
        return Results.work(settings, students(classroom), subjects(classroom), assessments(classroom), marks(classroom));
    }

    /** The marks of one subject as a teacher would type them, by student and assessment. */
    public Map<String, String> typed(long classroom) {
        Map<String, String> typed = new HashMap<>();
        for (Mark m : marks(classroom)) {
            typed.put(m.studentId() + "-" + m.assessmentId(), m.score() == null ? EXCUSED : m.score().stripTrailingZeros().toPlainString());
        }
        return typed;
    }

    private static String text(String value, String what, int longest) {
        String clean = value == null ? "" : value.strip();
        if (clean.isEmpty()) {
            throw new BadInput("Give " + what + ".");
        }
        if (clean.length() > longest) {
            throw new BadInput("Keep " + what + " to " + longest + " characters.");
        }
        return clean;
    }

    private long insert(String already, String sql, Object... values) {
        try {
            var key = new org.springframework.jdbc.support.GeneratedKeyHolder();
            db.sql(sql).params(values).update(key, "id");
            return key.getKeyAs(Long.class);
        } catch (DuplicateKeyException e) {
            throw new BadInput(already);
        }
    }

    public long addClassroom(String name, String term) {
        return insert("That class is already here for that term.", "INSERT INTO classroom (name, term) VALUES (?, ?)", text(name, "the class a name", 60), text(term, "the term a name", 60));
    }

    /** The same students and subjects in a new term, with no marks. */
    public long copyClassroom(long from, String term) {
        Classroom old = classroom(from);
        long id = addClassroom(old.name(), term);
        db.sql("INSERT INTO student (classroom_id, number, name) SELECT ?, number, name FROM student WHERE classroom_id = ? ORDER BY id").params(id, from).update();
        for (Subject s : subjects(from)) {
            long subject = addSubject(id, s.name());
            db.sql("INSERT INTO assessment (subject_id, name, out_of, weight) SELECT ?, name, out_of, weight FROM assessment WHERE subject_id = ? ORDER BY id").params(subject, s.id()).update();
        }
        return id;
    }

    public long addStudent(long classroom, String number, String name) {
        classroom(classroom);
        String clean = text(number, "the student a number", 20);
        return insert("Number " + clean + " is already in this class.", "INSERT INTO student (classroom_id, number, name) VALUES (?, ?, ?)", classroom, clean, text(name, "the student a name", 100));
    }

    public long addSubject(long classroom, String name) {
        classroom(classroom);
        String clean = text(name, "the subject a name", 60);
        return insert(clean + " is already here.", "INSERT INTO subject (classroom_id, name) VALUES (?, ?)", classroom, clean);
    }

    public long addAssessment(long classroom, long subject, String name, BigDecimal outOf, int weight) {
        checkSubject(classroom, subject);
        if (outOf == null || outOf.signum() <= 0 || outOf.compareTo(BigDecimal.valueOf(1000)) > 0 || outOf.stripTrailingZeros().scale() > 2) {
            throw new BadInput("Marks can be out of anything from 0.01 to 1000.");
        }
        if (weight < 1 || weight > 100) {
            throw new BadInput("A weight is a whole number from 1 to 100.");
        }
        String clean = text(name, "the test a name", 60);
        return insert(clean + " is already here.", "INSERT INTO assessment (subject_id, name, out_of, weight) VALUES (?, ?, ?, ?)", subject, clean, outOf, weight);
    }

    private void checkSubject(long classroom, long subject) {
        if (subjects(classroom).stream().noneMatch(s -> s.id() == subject)) {
            throw new NotFound();
        }
    }

    public void removeStudent(long classroom, long id) {
        removed(db.sql("DELETE FROM student WHERE id = ? AND classroom_id = ?").params(id, classroom).update());
    }

    public void removeSubject(long classroom, long id) {
        removed(db.sql("DELETE FROM subject WHERE id = ? AND classroom_id = ?").params(id, classroom).update());
    }

    public void removeAssessment(long classroom, long id) {
        removed(db.sql("DELETE FROM assessment WHERE id = ? AND subject_id IN (SELECT id FROM subject WHERE classroom_id = ?)").params(id, classroom).update());
    }

    public void comment(long classroom, long student, String comment) {
        String clean = comment == null ? "" : comment.strip().replaceAll("\\s+", " ");
        if (clean.length() > 300) {
            throw new BadInput("Keep the comment to 300 characters.");
        }
        removed(db.sql("UPDATE student SET comment = ? WHERE id = ? AND classroom_id = ?").params(clean, student, classroom).update());
    }

    private static void removed(int rows) {
        if (rows == 0) {
            throw new NotFound();
        }
    }

    /**
     * Saves what was typed in the grid of one subject, keyed {@code student-assessment}. If any mark is wrong, none are
     * saved and every mistake is listed, so that a teacher doesn't have to find them one at a time.
     */
    public void enter(long classroom, long subject, Map<String, String> typed) {
        checkSubject(classroom, subject);
        List<Assessment> columns = assessments(classroom).stream().filter(a -> a.subjectId() == subject).toList();
        List<String> wrong = new ArrayList<>();
        List<Mark> marks = new ArrayList<>();
        List<Mark> blank = new ArrayList<>();
        for (Student student : students(classroom)) {
            for (Assessment a : columns) {
                String text = typed.get(student.id() + "-" + a.id());
                if (text == null) {
                    continue; // this square was not on the page, perhaps because the student was added since
                }
                if (text.isBlank()) {
                    blank.add(new Mark(student.id(), a.id(), null));
                    continue;
                }
                try {
                    marks.add(new Mark(student.id(), a.id(), score(text.strip(), a)));
                } catch (BadInput e) {
                    wrong.add(student.name() + ", " + a.name() + ": " + e.getMessage());
                }
            }
        }
        if (!wrong.isEmpty()) {
            throw new BadInput("Nothing was saved. " + String.join(" ", wrong));
        }
        blank.forEach(m -> db.sql("DELETE FROM mark WHERE student_id = ? AND assessment_id = ?").params(m.studentId(), m.assessmentId()).update());
        marks.forEach(this::save);
    }

    private void save(Mark m) {
        db.sql("MERGE INTO mark (student_id, assessment_id, score) KEY (student_id, assessment_id) VALUES (:student, :assessment, :score)")
                .param("student", m.studentId()).param("assessment", m.assessmentId()).param("score", m.score(), java.sql.Types.DECIMAL).update();
    }

    private static BigDecimal score(String text, Assessment a) {
        if (text.equalsIgnoreCase(EXCUSED)) {
            return null;
        }
        String most = a.outOf().stripTrailingZeros().toPlainString();
        if (!text.matches("\\d{1,4}(\\.\\d{1,2})?")) {
            throw new BadInput("\"" + text + "\" is not a mark. Type a number from 0 to " + most + ", or x for excused.");
        }
        BigDecimal score = new BigDecimal(text);
        if (score.compareTo(a.outOf()) > 0) {
            throw new BadInput(text + " is more than " + most + ".");
        }
        return score;
    }

    /**
     * Reads a CSV file with a row for each student: number, name, then one column for each test, headed
     * "Subject: Test". Students that are not in the class are added. Everything is saved or nothing is.
     */
    public int importCsv(long classroom, String text) {
        List<List<String>> rows = Csv.parse(text);
        if (rows.isEmpty() || rows.getFirst().size() < 2 || !rows.getFirst().get(0).equalsIgnoreCase("number") || !rows.getFirst().get(1).equalsIgnoreCase("name")) {
            throw new BadInput("The first row has to be: number, name, and then a column for each test.");
        }
        List<String> header = rows.getFirst();
        Map<Long, String> subjects = new HashMap<>();
        subjects(classroom).forEach(s -> subjects.put(s.id(), s.name()));
        Map<String, Assessment> tests = new HashMap<>();
        assessments(classroom).forEach(a -> tests.put((subjects.get(a.subjectId()) + ": " + a.name()).toLowerCase(), a));
        Set<String> seen = new HashSet<>();
        for (String column : header.subList(2, header.size())) {
            if (!tests.containsKey(column.toLowerCase())) {
                throw new BadInput("There is no test called \"" + column + "\". Columns are headed like \"Maths: Exam\".");
            }
            if (!seen.add(column.toLowerCase())) {
                throw new BadInput("The column \"" + column + "\" is there twice.");
            }
        }
        Map<String, Long> students = new HashMap<>();
        students(classroom).forEach(s -> students.put(s.number(), s.id()));
        List<String> wrong = new ArrayList<>();
        Set<String> numbers = new HashSet<>();
        for (int i = 1; i < rows.size(); i++) {
            List<String> row = rows.get(i);
            try {
                String number = row.getFirst();
                if (!numbers.add(number)) {
                    throw new BadInput("number " + number + " is there twice.");
                }
                Long known = students.get(number);
                long student = known != null ? known : addStudent(classroom, number, row.size() > 1 ? row.get(1) : "");
                for (int c = 2; c < Math.min(row.size(), header.size()); c++) {
                    if (!row.get(c).isEmpty()) {
                        Assessment a = tests.get(header.get(c).toLowerCase());
                        save(new Mark(student, a.id(), score(row.get(c), a)));
                    }
                }
            } catch (BadInput e) {
                wrong.add("Row " + (i + 1) + ": " + e.getMessage());
            }
        }
        if (!wrong.isEmpty()) {
            throw new BadInput("Nothing was saved. " + String.join(" ", wrong));
        }
        return rows.size() - 1;
    }

    public String exportCsv(long classroom) {
        Map<Long, String> subjects = new HashMap<>();
        subjects(classroom).forEach(s -> subjects.put(s.id(), s.name()));
        List<Assessment> tests = assessments(classroom);
        Map<String, String> typed = typed(classroom);
        List<List<String>> rows = new ArrayList<>();
        List<String> header = new ArrayList<>(List.of("number", "name"));
        tests.forEach(a -> header.add(subjects.get(a.subjectId()) + ": " + a.name()));
        rows.add(header);
        for (Student s : students(classroom)) {
            List<String> row = new ArrayList<>(List.of(s.number(), s.name()));
            tests.forEach(a -> row.add(typed.getOrDefault(s.id() + "-" + a.id(), "")));
            rows.add(row);
        }
        return Csv.write(rows);
    }
}

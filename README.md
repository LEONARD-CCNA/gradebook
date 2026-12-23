# gradebook

Marks go in, and averages, grades, positions and printable report cards come out. A teacher types marks in a grid or reads them from a spreadsheet, and gets a PDF with one page for each student. Java 21 with Spring Boot, H2 and PDFBox.

It grew out of a first programming exercise at KCA University: a `Student` class with five marks, an average and a letter grade. This is the same idea grown into something a class teacher could use. The class in the demo is made up.

![A report card with five subjects, each with its mark, its grade and a bar that also shows the class average, then the overall average, grade, position and a comment](docs/report-card.png)

## Try it

You need Java 21 and Maven.

```bash
mvn spring-boot:run -Dspring-boot.run.profiles=demo
```

Open http://localhost:8080 and sign in as `teacher` with the password `demo-password`. There is one class with ten students, five subjects and three tests in each. One exam mark is missing, so you can type it and watch the results change.

To keep real marks, choose a password. They are saved in `data/`.

```bash
mvn package
GRADEBOOK_PASSWORD=... java -jar target/gradebook.jar
```

## How a result is worked out

1. **Each subject:** every test is turned into a percentage and counted by its weight, so a test out of 30 and an exam out of 100 mix fairly.
2. **The average:** the plain mean of the student's subjects.
3. **The grade:** A from 80, B from 70, C from 60, D from 50, and F below that. The bands and their remarks are in [application.yml](src/main/resources/application.yml).
4. **The position:** by average. Equal averages share a position and the next one is skipped, as in 1, 2, 2, 4.

Some cases need a decision, and these are the ones made here:

| Case | What happens |
| --- | --- |
| 79.95 | It is rounded to 80.0 first and graded after, so a card never shows 80.0 next to a B |
| The student was excused from a test (type `x`) | The test is left out, and the others carry its weight |
| A mark is not in yet | There is no average or position until it is. It never counts as 0 |
| Marks are added up | With `BigDecimal`, because a `double` can put 70 at 69.999 |

## Typing and importing

If any mark on a page is wrong, nothing is saved, every mistake is listed, and what you typed stays where it was. The same goes for a CSV file:

```text
number,name,Maths: Test 1,Maths: Exam
F2E-01,Achieng Otieno,16,60
F2E-02,Brian Kamau,23,x
```

```text
Nothing was saved. Row 2: 200 is more than 100. Row 4: number 003 is there twice.
```

The export has the same columns, so marks can be filled in elsewhere and read back.

## Privacy

Every page and file needs a sign-in, and every form has a CSRF token. The program won't start without a password of at least 8 characters. A student's name that looks like a formula is made harmless in the CSV, because Excel would run it.

## Tests

```bash
mvn test                         # the sums, the CSV files, the PDF text and who may see what
cd e2e && npm ci && npm test     # typing marks and setting up a class in Chrome (run mvn package first)
```

## Not covered

- One sign-in for one teacher. There are no separate accounts for subject teachers, students or parents.
- No limit on sign-in attempts, so put it behind something that has one before it goes on the internet.
- Subjects all count the same in the average. There are no credit hours, so it suits a school more than a university.

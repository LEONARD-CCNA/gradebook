CREATE TABLE IF NOT EXISTS classroom (
  id IDENTITY PRIMARY KEY,
  name VARCHAR(60) NOT NULL,
  term VARCHAR(60) NOT NULL,
  UNIQUE (name, term)
);
CREATE TABLE IF NOT EXISTS subject (
  id IDENTITY PRIMARY KEY,
  classroom_id BIGINT NOT NULL REFERENCES classroom ON DELETE CASCADE,
  name VARCHAR(60) NOT NULL,
  UNIQUE (classroom_id, name)
);
CREATE TABLE IF NOT EXISTS assessment (
  id IDENTITY PRIMARY KEY,
  subject_id BIGINT NOT NULL REFERENCES subject ON DELETE CASCADE,
  name VARCHAR(60) NOT NULL,
  out_of DECIMAL(6, 2) NOT NULL CHECK (out_of > 0),
  weight INT NOT NULL CHECK (weight BETWEEN 1 AND 100),
  UNIQUE (subject_id, name)
);
CREATE TABLE IF NOT EXISTS student (
  id IDENTITY PRIMARY KEY,
  classroom_id BIGINT NOT NULL REFERENCES classroom ON DELETE CASCADE,
  number VARCHAR(20) NOT NULL,
  name VARCHAR(100) NOT NULL,
  comment VARCHAR(300) NOT NULL DEFAULT '',
  UNIQUE (classroom_id, number)
);
-- No row means the mark has not been entered. A row without a value means the student was excused.
CREATE TABLE IF NOT EXISTS mark (
  student_id BIGINT NOT NULL REFERENCES student ON DELETE CASCADE,
  assessment_id BIGINT NOT NULL REFERENCES assessment ON DELETE CASCADE,
  score DECIMAL(6, 2) CHECK (score >= 0),
  PRIMARY KEY (student_id, assessment_id)
);

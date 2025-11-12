import sqlite3

conn = sqlite3.connect("attendance.db")
cur = conn.cursor()

# Table: Attendance session info
cur.execute("""
CREATE TABLE IF NOT EXISTS sessions (
    session_id TEXT PRIMARY KEY,
    class_id TEXT,
    otp TEXT,
    start_time REAL,
    valid_for INTEGER
);
""")

# Table: Student attendance submissions
cur.execute("""
CREATE TABLE IF NOT EXISTS attendance_records (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    session_id TEXT,
    student_id TEXT,
    timestamp REAL,
    latitude REAL,
    longitude REAL,
    match_score REAL
);
""")

# ✅ NEW: Student enrollment + device binding table
cur.execute("""
CREATE TABLE IF NOT EXISTS students (
    student_id TEXT PRIMARY KEY,
    name TEXT,
    class_id TEXT,
    device_id TEXT,
    approved INTEGER DEFAULT 0
);
""")

conn.commit()
conn.close()

print("✅ Database initialized successfully with student registration support.")

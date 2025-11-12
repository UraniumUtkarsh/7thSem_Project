from flask import Flask, request, jsonify
from flask_cors import CORS
import time
import random
import sqlite3

app = Flask(__name__)
CORS(app)

DB = "attendance.db"

def get_db():
    return sqlite3.connect(DB)

# -------------------------------------------
# STUDENT REGISTRATION (first-time setup)
# -------------------------------------------
@app.route("/register_student", methods=["POST"])
def register_student():
    data = request.json
    student_id = data.get("student_id")
    name = data.get("name")
    class_id = data.get("class_id")
    device_id = data.get("device_id")

    conn = get_db()
    cur = conn.cursor()

    # Insert or update, but set approved = 0 until teacher approves
    cur.execute("""
        INSERT OR REPLACE INTO students (student_id, name, class_id, device_id, approved)
        VALUES (?, ?, ?, ?, 0)
    """, (student_id, name, class_id, device_id))

    conn.commit()
    conn.close()

    return jsonify({"success": True, "message": "Registration submitted. Waiting for teacher approval."})

# -------------------------------------------
# TEACHER APPROVES STUDENT DEVICE
# -------------------------------------------
@app.route("/approve_student", methods=["POST"])
def approve_student():
    data = request.json
    student_id = data.get("student_id")

    conn = get_db()
    cur = conn.cursor()

    cur.execute("UPDATE students SET approved = 1 WHERE student_id = ?", (student_id,))
    conn.commit()
    conn.close()

    return jsonify({"success": True, "message": "Student approved successfully."})

@app.route("/check_approval", methods=["POST"])
def check_approval():
    data = request.json
    student_id = data.get("student_id")

    conn = get_db()
    cur = conn.cursor()

    cur.execute("SELECT approved FROM students WHERE student_id = ?", (student_id,))
    student = cur.fetchone()
    conn.close()

    if not student:
        return jsonify({"approved": False})

    return jsonify({"approved": bool(student[0])})

# -------------------------------------------
# TEACHER STARTS ATTENDANCE SESSION
# -------------------------------------------
@app.route("/start_attendance", methods=["POST"])
def start_attendance():
    data = request.json
    class_id = data.get("class_id")

    otp = str(random.randint(100000, 999999))
    start_time = time.time()
    valid_for = 30  # 30 seconds validity

    session_id = f"{class_id}_{int(start_time)}"

    conn = get_db()
    cur = conn.cursor()
    cur.execute("INSERT INTO sessions VALUES (?, ?, ?, ?, ?)",
                (session_id, class_id, otp, start_time, valid_for))
    conn.commit()
    conn.close()

    return jsonify({
        "session_id": session_id,
        "otp": otp,
        "valid_for": valid_for
    })

# -------------------------------------------
# STUDENT SUBMITS ATTENDANCE
# -------------------------------------------
@app.route("/submit_attendance", methods=["POST"])
def submit_attendance():
    data = request.json

    session_id = data.get("session_id")
    student_id = data.get("student_id")
    device_id = data.get("device_id")
    otp_entered = data.get("otp")
    match_score = data.get("match_score", 0)
    latitude = data.get("latitude")
    longitude = data.get("longitude")

    conn = get_db()
    cur = conn.cursor()

    # 1) Validate student & device
    cur.execute("SELECT approved, device_id FROM students WHERE student_id = ?", (student_id,))
    student = cur.fetchone()

    if not student:
        return jsonify({"success": False, "error": "Unknown student."}), 400

    approved, registered_device = student

    if approved != 1:
        return jsonify({"success": False, "error": "Student not yet approved by teacher."}), 403

    if device_id != registered_device:
        return jsonify({"success": False, "error": "Unauthorized device detected."}), 403

    # 2) Validate session and OTP
    cur.execute("SELECT otp, start_time, valid_for FROM sessions WHERE session_id = ?", (session_id,))
    session = cur.fetchone()

    if not session:
        return jsonify({"success": False, "error": "Invalid attendance session."}), 400

    otp_correct, start_time, valid_for = session

    if otp_entered != otp_correct:
        return jsonify({"success": False, "error": "Invalid OTP entered."}), 400

    if time.time() - start_time > valid_for:
        return jsonify({"success": False, "error": "OTP time window expired."}), 400

    # 3) Validate face match
    if match_score < 0.75:
        return jsonify({"success": False, "error": "Face match confidence too low."}), 400

    # 4) Record attendance
    cur.execute("""
        INSERT INTO attendance_records (session_id, student_id, timestamp, latitude, longitude, match_score)
        VALUES (?, ?, ?, ?, ?, ?)
    """, (session_id, student_id, time.time(), latitude, longitude, match_score))

    conn.commit()
    conn.close()

    return jsonify({"success": True, "message": "Attendance marked successfully ✅"})

# -------------------------------------------
@app.route("/")
def home():
    return "Smart Attendance API running ✅"

if __name__ == "__main__":
    app.run(host="0.0.0.0", port=5000, debug=True)


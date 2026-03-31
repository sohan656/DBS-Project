from flask import Flask, jsonify, request, send_from_directory, session
from flask_cors import CORS
import mysql.connector
import hashlib
import os
from functools import wraps

app = Flask(__name__, static_folder='.', static_url_path='')
app.secret_key = 'crimedb-secret-key-change-in-production'
CORS(app, supports_credentials=True)

DB_CONFIG = {
    'host': 'localhost',
    'user': 'root',
    'password': 'sohan@mysql',  
    'database': 'crime_db'
}

def get_db():
    return mysql.connector.connect(**DB_CONFIG)

def query(sql, params=()):
    """Run a plain SELECT and return all rows as dicts."""
    conn = get_db()
    cur = conn.cursor(dictionary=True)
    cur.execute(sql, params)
    rows = cur.fetchall()
    cur.close()
    conn.close()
    return rows

def call_procedure(proc_name, params=()):
    """
    Call a stored procedure and return ALL result sets.
    MySQL stored procedures can return multiple SELECT results;
    this helper collects every one into a list of lists.
    """
    conn = get_db()
    cur = conn.cursor(dictionary=True)
    cur.callproc(proc_name, params)
    results = []
    for result_set in cur.stored_results():
        results.append(result_set.fetchall())
    cur.close()
    conn.close()
    return results


def hash_password(password):
    return hashlib.sha256(password.encode()).hexdigest()

def admin_required(f):
    """Decorator — returns 401 if user is not logged in as admin."""
    @wraps(f)
    def decorated(*args, **kwargs):
        if not session.get('logged_in') or session.get('role') != 'admin':
            return jsonify({'error': 'Admin login required', 'auth': False}), 401
        return f(*args, **kwargs)
    return decorated


@app.route('/api/auth/login', methods=['POST'])
def login():
    data     = request.get_json()
    username = data.get('username', '').strip()
    password = data.get('password', '')
    if not username or not password:
        return jsonify({'error': 'Username and password required'}), 400
    users = query(
        "SELECT * FROM USERS WHERE username = %s AND password_hash = %s",
        (username, hash_password(password))
    )
    if not users:
        return jsonify({'error': 'Invalid username or password'}), 401
    user = users[0]
    session['logged_in'] = True
    session['username']  = user['username']
    session['role']      = user['role']
    return jsonify({'success': True, 'username': user['username'], 'role': user['role']})

@app.route('/api/auth/logout', methods=['POST'])
def logout():
    session.clear()
    return jsonify({'success': True})

@app.route('/api/auth/me', methods=['GET'])
def me():
    if session.get('logged_in'):
        return jsonify({
            'logged_in': True,
            'username':  session.get('username'),
            'role':      session.get('role')
        })
    return jsonify({'logged_in': False})

#  Serve Frontend 

@app.route('/')
def index():
    return send_from_directory('.', 'index.html')

#  Victims 

# Map typed sex labels to the single-char codes stored in DB
SEX_LABEL_MAP = {
    'm':          'M',
    'ma':         'M',
    'mal':        'M',
    'male':       'M',
    'f':          'F',
    'fe':         'F',
    'fem':        'F',
    'fema':       'F',
    'femal':      'F',
    'female':     'F',
    'x':          'X',
    'no':         'X',
    'non':        'X',
    'nonb':       'X',
    'non-b':      'X',
    'nonbinary':  'X',
    'non-binary': 'X',
}

@app.route('/api/victims', methods=['GET'])
def get_victims():
    search = request.args.get('search', '').strip()
    if search:
        # Resolve any sex label the user may have typed
        sex_code = SEX_LABEL_MAP.get(search.lower())

        if sex_code:
            # Pure sex search
            rows = query(
                "SELECT * FROM VICTIM WHERE sex = %s",
                (sex_code,)
            )
        else:
            # Numeric victim_id or descent text
            rows = query(
                "SELECT * FROM VICTIM WHERE victim_id = %s OR descent LIKE %s",
                (search, f'%{search}%')
            )
    else:
        rows = query("SELECT * FROM VICTIM LIMIT 100")
    return jsonify(rows)

@app.route('/api/victims/<int:victim_id>', methods=['GET'])
def get_victim(victim_id):
    """Uses stored procedure: GetVictimWithCases"""
    results = call_procedure('GetVictimWithCases', (victim_id,))
    if not results or not results[0]:
        return jsonify({'error': 'Victim not found'}), 404
    victim = results[0][0]
    victim['cases'] = results[1] if len(results) > 1 else []
    return jsonify(victim)

#  Add Victim 

@app.route('/api/victims', methods=['POST'])
@admin_required
def add_victim():
    data = request.get_json()
    required = ['victim_id', 'sex', 'descent', 'age']
    for field in required:
        if field not in data or data[field] == '':
            return jsonify({'error': f'Missing required field: {field}'}), 400
    try:
        conn = get_db()
        cur  = conn.cursor()
        cur.execute(
            "INSERT INTO VICTIM (victim_id, sex, descent, age) VALUES (%s, %s, %s, %s)",
            (data['victim_id'], data['sex'], data['descent'], int(data['age']))
        )
        conn.commit()
        cur.close()
        conn.close()
        return jsonify({'success': True, 'victim_id': data['victim_id']}), 201
    except Exception as e:
        return jsonify({'error': str(e)}), 500

#  Victim Profile Search 

@app.route('/api/victims/search/profile', methods=['GET'])
def search_victims_by_profile():
    """Uses stored procedure: SearchVictimsByProfile"""
    sex     = request.args.get('sex', '').strip()     or None
    descent = request.args.get('descent', '').strip() or None
    age_min = request.args.get('age_min', None)
    age_max = request.args.get('age_max', None)
    age_min = int(age_min) if age_min else None
    age_max = int(age_max) if age_max else None

    results = call_procedure('SearchVictimsByProfile', (sex, descent, age_min, age_max))
    return jsonify(results[0] if results else [])

#  Cases 

#  Add Case 

@app.route('/api/cases', methods=['POST'])
@admin_required
def add_case():
    data = request.get_json()
    required = ['case_id', 'status', 'area_code']
    for field in required:
        if field not in data or data[field] == '':
            return jsonify({'error': f'Missing required field: {field}'}), 400
    try:
        conn = get_db()
        cur  = conn.cursor()
        cur.execute("""
            INSERT INTO CRIME_CASE
                (case_id, time, area_code, status, motivation, latitude, longitude, class_id)
            VALUES (%s, %s, %s, %s, %s, %s, %s, %s)
        """, (
            data['case_id'],
            data.get('time')       or None,
            data['area_code'],
            data['status'],
            data.get('motivation') or None,
            float(data['latitude'])  if data.get('latitude')  else None,
            float(data['longitude']) if data.get('longitude') else None,
            data.get('class_id')   or None,
        ))

        # Optionally link a victim via SUFFERS
        victim_id = data.get('victim_id')
        if victim_id:
            cur.execute(
                "INSERT IGNORE INTO SUFFERS (victim_id, case_id) VALUES (%s, %s)",
                (victim_id, data['case_id'])
            )

        conn.commit()
        cur.close()
        conn.close()
        return jsonify({'success': True, 'case_id': data['case_id']}), 201
    except Exception as e:
        return jsonify({'error': str(e)}), 500

#  Add Report 

@app.route('/api/reports', methods=['POST'])
@admin_required
def add_report():
    data = request.get_json()
    required = ['report_id', 'case_id', 'district']
    for field in required:
        if field not in data or data[field] == '':
            return jsonify({'error': f'Missing required field: {field}'}), 400
    try:
        conn = get_db()
        cur  = conn.cursor()
        cur.execute("""
            INSERT INTO REPORT (report_id, case_id, time, district)
            VALUES (%s, %s, %s, %s)
        """, (
            data['report_id'],
            data['case_id'],
            data.get('time') or None,
            data['district'],
        ))
        conn.commit()
        cur.close()
        conn.close()
        return jsonify({'success': True, 'report_id': data['report_id']}), 201
    except Exception as e:
        return jsonify({'error': str(e)}), 500

#  Cases GET routes 
# Specific sub-routes must come BEFORE dynamic <case_id> to avoid 404 conflicts

@app.route('/api/cases/status/<string:status>', methods=['GET'])
def get_cases_by_status(status):
    results = call_procedure('GetCasesByStatus', (status,))
    return jsonify(results[0] if results else [])

@app.route('/api/cases/motivation/<string:keyword>', methods=['GET'])
def get_cases_by_motivation(keyword):
    results = call_procedure('GetCasesByMotivation', (keyword,))
    return jsonify(results[0] if results else [])

@app.route('/api/cases', methods=['GET'])
def get_cases():
    search = request.args.get('search', '').strip()
    status = request.args.get('status', '').strip()
    area   = request.args.get('area', '').strip()
    where_clauses, params = [], []
    if search:
        where_clauses.append("(cc.case_id = %s OR cl.description LIKE %s OR cc.motivation LIKE %s)")
        params += [search, '%' + search + '%', '%' + search + '%']
    if status:
        where_clauses.append("cc.status = %s")
        params.append(status)
    if area:
        where_clauses.append("cc.area_code = %s")
        params.append(area)
    where_sql = ("WHERE " + " AND ".join(where_clauses)) if where_clauses else ""
    rows = query(
        "SELECT cc.*, cl.description AS crime_description, cl.part, cl.code "
        "FROM CRIME_CASE cc "
        "LEFT JOIN CLASSIFICATION cl ON cc.class_id = cl.class_id "
        + where_sql +
        " LIMIT 100", params)
    return jsonify(rows)

@app.route('/api/cases/<int:case_id>', methods=['GET'])
def get_case(case_id):
    results = call_procedure('GetCaseSummary', (case_id,))
    if not results or not results[0]:
        return jsonify({'error': 'Case not found'}), 404
    case = results[0][0]
    case['victims'] = results[1] if len(results) > 1 else []
    case['reports'] = results[2] if len(results) > 2 else []
    return jsonify(case)

#  Area 

@app.route('/api/areas', methods=['GET'])
def get_areas():
    """Uses stored procedure: GetCrimesByArea — summary of all areas"""
    results = call_procedure('GetCrimesByArea', ('',))
    return jsonify(results[0] if results else [])

@app.route('/api/areas/<string:area_code>', methods=['GET'])
def get_area_cases(area_code):
    """Uses stored procedure: GetCrimesByArea — cases for one area"""
    results = call_procedure('GetCrimesByArea', (area_code,))
    return jsonify(results[0] if results else [])

#  Reports 

@app.route('/api/reports', methods=['GET'])
def get_reports():
    search   = request.args.get('search', '').strip()
    district = request.args.get('district', '').strip()

    where_clauses = []
    params = []

    if search:
        where_clauses.append("(r.report_id = %s OR r.district LIKE %s)")
        params += [search, f'%{search}%']
    if district:
        where_clauses.append("r.district = %s")
        params.append(district)

    where_sql = ("WHERE " + " AND ".join(where_clauses)) if where_clauses else ""

    rows = query(f"""
        SELECT r.*, cl.description AS crime_description
        FROM REPORT r
        LEFT JOIN CRIME_CASE cc ON r.case_id = cc.case_id
        LEFT JOIN CLASSIFICATION cl ON cc.class_id = cl.class_id
        {where_sql}
        LIMIT 100
    """, params)
    return jsonify(rows)

@app.route('/api/reports/<int:report_id>', methods=['GET'])
def get_report_detail(report_id):
    """Uses stored procedure: GetReportDetail"""
    results = call_procedure('GetReportDetail', (report_id,))
    if not results or not results[0]:
        return jsonify({'error': 'Report not found'}), 404
    report = results[0][0]
    report['victims'] = results[1] if len(results) > 1 else []
    return jsonify(report)

#  Classifications 

@app.route('/api/classifications', methods=['GET'])
def get_classifications():
    search = request.args.get('search', '').strip()
    if search:
        rows = query(
            "SELECT * FROM CLASSIFICATION WHERE description LIKE %s OR code LIKE %s",
            (f'%{search}%', f'%{search}%')
        )
    else:
        rows = query("SELECT * FROM CLASSIFICATION LIMIT 200")
    return jsonify(rows)

#  Stats 

@app.route('/api/stats', methods=['GET'])
def get_stats():
    """Uses stored procedure: GetCrimeStatsSummary"""
    results = call_procedure('GetCrimeStatsSummary')
    counts           = results[0][0] if results else {}
    status_breakdown = results[1]    if len(results) > 1 else []
    top_crimes       = results[2]    if len(results) > 2 else []
    area_breakdown   = results[3]    if len(results) > 3 else []

    return jsonify({
        'total_victims':    counts.get('total_victims', 0),
        'total_cases':      counts.get('total_cases', 0),
        'total_reports':    counts.get('total_reports', 0),
        'status_breakdown': status_breakdown,
        'top_crimes':       top_crimes,
        'area_breakdown':   area_breakdown,
    })

#  Crime Hotspots (for heatmap) 

@app.route('/api/hotspots', methods=['GET'])
def get_hotspots():
    status   = request.args.get('status', '').strip()
    class_id = request.args.get('class_id', '').strip()

    where_clauses = [
        "cc.latitude  IS NOT NULL",
        "cc.longitude IS NOT NULL",
        "cc.latitude  != 0",
        "cc.longitude != 0"
    ]
    params = []

    if status:
        where_clauses.append("TRIM(UPPER(cc.status)) = TRIM(UPPER(%s))")
        params.append(status)
    if class_id:
        where_clauses.append("cc.class_id = %s")
        params.append(class_id)

    where_sql = "WHERE " + " AND ".join(where_clauses)

    rows = query(f"""
        SELECT
            cc.case_id,
            cc.latitude,
            cc.longitude,
            cc.status,
            cc.area_code,
            cl.description AS crime_description
        FROM CRIME_CASE cc
        LEFT JOIN CLASSIFICATION cl ON cc.class_id = cl.class_id
        {where_sql}
    """, params)

    # Convert Decimal to float so JSON serialization works
    for row in rows:
        row['latitude']  = float(row['latitude'])
        row['longitude'] = float(row['longitude'])

    return jsonify(rows)

#  Chart: Crimes by Area 

@app.route('/api/charts/crimes-by-area', methods=['GET'])
def chart_crimes_by_area():
    rows = query("""
        SELECT area_code, COUNT(*) AS total
        FROM CRIME_CASE
        WHERE area_code IS NOT NULL AND area_code != ''
        GROUP BY area_code
        ORDER BY total DESC
        LIMIT 20
    """)
    return jsonify(rows)

#  Chart: Crime Trend over Time 

@app.route('/api/charts/crime-trend', methods=['GET'])
def chart_crime_trend():
    rows = query("""
        SELECT
            DATE_FORMAT(
                COALESCE(
                    STR_TO_DATE(r.time, '%m/%d/%Y'),
                    STR_TO_DATE(r.time, '%Y-%m-%d'),
                    STR_TO_DATE(SUBSTRING(r.time, 1, 8), '%Y%m%d')
                ), '%Y-%m'
            ) AS month,
            COUNT(*) AS total
        FROM REPORT r
        WHERE r.time IS NOT NULL
          AND COALESCE(
                STR_TO_DATE(r.time, '%m/%d/%Y'),
                STR_TO_DATE(r.time, '%Y-%m-%d'),
                STR_TO_DATE(SUBSTRING(r.time, 1, 8), '%Y%m%d')
              ) IS NOT NULL
        GROUP BY month
        ORDER BY month ASC
    """)

    # If report table gave nothing, fall back to CRIME_CASE.time
    if not rows:
        rows = query("""
            SELECT
                DATE_FORMAT(
                    COALESCE(
                        STR_TO_DATE(time, '%m/%d/%Y'),
                        STR_TO_DATE(time, '%Y-%m-%d'),
                        STR_TO_DATE(SUBSTRING(time, 1, 8), '%Y%m%d')
                    ), '%Y-%m'
                ) AS month,
                COUNT(*) AS total
            FROM CRIME_CASE
            WHERE time IS NOT NULL
              AND COALESCE(
                    STR_TO_DATE(time, '%m/%d/%Y'),
                    STR_TO_DATE(time, '%Y-%m-%d'),
                    STR_TO_DATE(SUBSTRING(time, 1, 8), '%Y%m%d')
                  ) IS NOT NULL
            GROUP BY month
            ORDER BY month ASC
        """)

    return jsonify(rows)

@app.route('/api/debug/time-samples', methods=['GET'])
def debug_time_samples():
    """Helper to see what your time fields actually look like"""
    case_times   = query("SELECT time FROM CRIME_CASE   WHERE time IS NOT NULL LIMIT 5")
    report_times = query("SELECT time FROM REPORT        WHERE time IS NOT NULL LIMIT 5")
    return jsonify({ 'crime_case_times': case_times, 'report_times': report_times })

#  Chart: Victim Age Distribution 

@app.route('/api/charts/victim-age', methods=['GET'])
def chart_victim_age():
    rows = query("""
        SELECT
            CASE
                WHEN age < 10  THEN '0-9'
                WHEN age < 20  THEN '10-19'
                WHEN age < 30  THEN '20-29'
                WHEN age < 40  THEN '30-39'
                WHEN age < 50  THEN '40-49'
                WHEN age < 60  THEN '50-59'
                WHEN age < 70  THEN '60-69'
                WHEN age < 80  THEN '70-79'
                ELSE '80+'
            END AS age_group,
            COUNT(*) AS total
        FROM VICTIM
        WHERE age IS NOT NULL AND age > 0
        GROUP BY age_group
        ORDER BY MIN(age)
    """)
    return jsonify(rows)

#  Debug: check actual status values in DB 
@app.route('/api/debug/statuses', methods=['GET'])
def debug_statuses():
    rows = query("SELECT DISTINCT status, COUNT(*) as count FROM CRIME_CASE GROUP BY status ORDER BY count DESC")
    return jsonify(rows)

if __name__ == '__main__':
    app.run(debug=True, port=5000)

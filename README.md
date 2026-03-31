# CrimeDB — Case Intelligence System

A full-stack crime database web app with Flask backend and a dark investigative-themed frontend.

## Project Structure

```
crime_app/
├── app.py           ← Flask backend (REST API)
├── index.html       ← Frontend (open directly in browser)
├── requirements.txt ← Python dependencies
└── README.md
```

## Setup

### 1. Install Python dependencies

```bash
pip install -r requirements.txt
```

### 2. Configure your database

Open `app.py` and update the `DB_CONFIG` block:

```python
DB_CONFIG = {
    'host': 'localhost',
    'user': 'root',
    'password': 'YOUR_PASSWORD_HERE',   # ← set your MySQL password
    'database': 'crime_db'
}
```

### 3. Start the backend

```bash
python app.py
```

The API runs at **http://localhost:5000**

### 4. Open the frontend

Just open `index.html` in your browser (double-click or drag into Chrome/Firefox).

No build step needed — it's plain HTML/CSS/JS.

---

## API Endpoints

| Method | Endpoint | Description |
|--------|----------|-------------|
| GET | `/api/stats` | Dashboard stats & top crimes |
| GET | `/api/victims?search=` | List/search victims |
| GET | `/api/victims/<id>` | Victim detail + their cases |
| GET | `/api/cases?search=&status=` | List/search cases |
| GET | `/api/cases/<id>` | Case detail + victims + reports |
| GET | `/api/reports?search=&district=` | List/search reports |
| GET | `/api/classifications?search=` | List/search classifications |

---

## Features

- **Dashboard** — live counts, status breakdown, top crime types
- **Victims** — search by ID, sex, descent; click to see all linked cases
- **Cases** — search by ID, crime type, motivation; filter by status; click to see victims & reports
- **Reports** — search by ID or district; click through to parent case
- **Classifications** — browse/search all crime codes and descriptions
- **Slide-out detail panel** — click any row for a full record view with linked data

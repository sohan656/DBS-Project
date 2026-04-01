# CrimeDB — Case Intelligence System

A full-stack crime database web app with a Java (Javalin) backend, MySQL database, and a dark investigative-themed frontend.

## Project Structure

```
project_v2/
├── backend/                  ← Java (Javalin) Maven Project
│   ├── pom.xml
│   └── src/main/java/org/crimedb/
│       ├── App.java          ← Main Server and API Endpoints
│       ├── ImportData.java   ← CSV to MySQL Importer Script
│       └── Repository.java   ← JDBC Database Interaction
├── frontend/                 ← Vanilla HTML/CSS/JS Application
│   ├── index.html
│   ├── style.css
│   └── main.js
└── README.md
```

## Setup & Running

### 1. Database Configuration
Ensure MySQL is running on `localhost:3306` with the `crime_db` schema, stored procedures, and tables configured (via `backend/src/main/resources/` scripts).
Update the default credentials (`root` / `passwd`) in `backend/src/main/java/org/crimedb/App.java`, `Repository.java`, and `ImportData.java` if needed.

### 2. Import Data
If you need to populate the database from the `crime_sample.csv`, run the importer script:
```bash
cd backend
mvn clean compile exec:java -Dexec.mainClass="org.crimedb.ImportData"
```

### 3. Start the Backend
```bash
cd backend
mvn exec:java -Dexec.mainClass="org.crimedb.App"
```
The API and frontend are served simultaneously at **http://localhost:5000**.

### 4. Open the Application
Navigate to `http://localhost:5000` in your browser.

---

## Features

- **Dashboard** — live counts, status breakdown, top crime types
- **Victims** — search by ID, sex, descent; click to see all linked cases
- **Cases** — search by ID, crime type, motivation; filter by status; click to see victims & reports
- **Reports** — search by ID or district; click through to parent case
- **Classifications** — browse/search all crime codes and descriptions
- **Hotspots** — view mapping of crimes
- **Slide-out detail panel** — click any row for a full record view with linked data

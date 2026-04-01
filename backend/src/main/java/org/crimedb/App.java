package org.crimedb;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import io.javalin.Javalin;
import io.javalin.http.Context;
import io.javalin.http.staticfiles.Location;
import io.javalin.json.JavalinJackson;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

public class App {

    private static final Repository repo = new Repository();

    public static void main(String[] args) {
        ObjectMapper objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

        Javalin app = Javalin.create(config -> {
            config.jsonMapper(new JavalinJackson(objectMapper, true));
            config.staticFiles.add(staticFiles -> {
                staticFiles.hostedPath = "/";
                staticFiles.directory = "../frontend";
                staticFiles.location = Location.EXTERNAL;
            });
            config.bundledPlugins.enableCors(cors -> cors.addRule(it -> {
                it.anyHost();
                it.allowCredentials = true;
            }));
        }).start(5000);

        // --- Auth Routes ---
        app.post("/api/auth/login", App::login);
        app.post("/api/auth/logout", App::logout);
        app.get("/api/auth/me", App::me);

        // --- Victim Routes ---
        app.get("/api/victims", App::getVictims);
        app.post("/api/victims", App::addVictim);
        app.get("/api/victims/{victim_id}", App::getVictim);
        app.get("/api/victims/search/profile", App::searchVictimsByProfile);

        // --- Case Routes ---
        app.post("/api/cases", App::addCase);
        app.get("/api/cases", App::getCases);
        app.get("/api/cases/status/{status}", App::getCasesByStatus);
        app.get("/api/cases/motivation/{keyword}", App::getCasesByMotivation);
        app.get("/api/cases/{case_id}", App::getCase);

        // --- Report Routes ---
        app.post("/api/reports", App::addReport);
        app.get("/api/reports", App::getReports);
        app.get("/api/reports/{report_id}", App::getReportDetail);

        // --- Area Routes ---
        app.get("/api/areas", App::getAreas);
        app.get("/api/areas/{area_code}", App::getAreaCases);

        // --- Classification Routes ---
        app.get("/api/classifications", App::getClassifications);

        // --- Stats & Charts ---
        app.get("/api/stats", App::getStats);
        app.get("/api/hotspots", App::getHotspots);
        app.get("/api/charts/crimes-by-area", App::chartCrimesByArea);
        app.get("/api/charts/crime-trend", App::chartCrimeTrend);
        app.get("/api/charts/victim-age", App::chartVictimAge);

        // Before filter for admin routes
        app.before(ctx -> {
            if (ctx.method().name().equals("POST")) {
                String path = ctx.path();
                if (path.equals("/api/victims") || path.equals("/api/cases") || path.equals("/api/reports")) {
                    if (!Boolean.TRUE.equals(ctx.sessionAttribute("logged_in")) || !"admin".equals(ctx.sessionAttribute("role"))) {
                        throw new io.javalin.http.UnauthorizedResponse("Admin login required");
                    }
                }
            }
        });

        app.exception(Exception.class, (e, ctx) -> {
            if (e instanceof io.javalin.http.HttpResponseException) {
                throw (io.javalin.http.HttpResponseException) e;
            }
            System.err.println("Unhandled error: " + e.getMessage());
            e.printStackTrace();
            ctx.status(500).json(Map.of("error", e.getMessage() != null ? e.getMessage() : "Internal Server Error"));
        });
    }

    private static String hashPassword(String password) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(password.getBytes());
            StringBuilder hexString = new StringBuilder();
            for (byte b : hash) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) hexString.append('0');
                hexString.append(hex);
            }
            return hexString.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException(e);
        }
    }

    private static void login(Context ctx) {
        Map<String, String> data = ctx.bodyAsClass(Map.class);
        String username = data.getOrDefault("username", "").trim();
        String password = data.getOrDefault("password", "");

        if (username.isEmpty() || password.isEmpty()) {
            ctx.status(400).json(Map.of("error", "Username and password required"));
            return;
        }

        List<Map<String, Object>> users = repo.query(
                "SELECT * FROM USERS WHERE username = ? AND password_hash = ?",
                username, hashPassword(password)
        );

        if (users.isEmpty()) {
            ctx.status(401).json(Map.of("error", "Invalid username or password"));
            return;
        }

        Map<String, Object> user = users.get(0);
        ctx.sessionAttribute("logged_in", true);
        ctx.sessionAttribute("username", user.get("username"));
        ctx.sessionAttribute("role", user.get("role"));

        ctx.json(Map.of("success", true, "username", user.get("username"), "role", user.get("role")));
    }

    private static void logout(Context ctx) {
        ctx.req().getSession().invalidate();
        ctx.json(Map.of("success", true));
    }

    private static void me(Context ctx) {
        if (Boolean.TRUE.equals(ctx.sessionAttribute("logged_in"))) {
            ctx.json(Map.of(
                    "logged_in", true,
                    "username", ctx.sessionAttribute("username"),
                    "role", ctx.sessionAttribute("role")
            ));
        } else {
            ctx.json(Map.of("logged_in", false));
        }
    }

    // --- Victims ---
    private static final Map<String, String> SEX_LABEL_MAP = Map.ofEntries(
            Map.entry("m", "M"), Map.entry("ma", "M"), Map.entry("mal", "M"), Map.entry("male", "M"),
            Map.entry("f", "F"), Map.entry("fe", "F"), Map.entry("fem", "F"), Map.entry("fema", "F"), Map.entry("femal", "F"), Map.entry("female", "F"),
            Map.entry("x", "X"), Map.entry("no", "X"), Map.entry("non", "X"), Map.entry("nonb", "X"), Map.entry("non-b", "X"), Map.entry("nonbinary", "X"), Map.entry("non-binary", "X")
    );

    private static void getVictims(Context ctx) {
        String search = ctx.queryParam("search");
        if (search != null && !search.trim().isEmpty()) {
            search = search.trim();
            String sexCode = SEX_LABEL_MAP.get(search.toLowerCase());
            if (sexCode != null) {
                ctx.json(repo.query("SELECT * FROM VICTIM WHERE sex = ?", sexCode));
            } else {
                ctx.json(repo.query("SELECT * FROM VICTIM WHERE victim_id = ? OR descent LIKE ?", search, "%" + search + "%"));
            }
        } else {
            ctx.json(repo.query("SELECT * FROM VICTIM LIMIT 100"));
        }
    }

    private static void getVictim(Context ctx) {
        int victimId = Integer.parseInt(ctx.pathParam("victim_id"));
        List<List<Map<String, Object>>> results = repo.callProcedure("GetVictimWithCases", victimId);
        if (results.isEmpty() || results.get(0).isEmpty()) {
            ctx.status(404).json(Map.of("error", "Victim not found"));
            return;
        }
        Map<String, Object> victim = new HashMap<>(results.get(0).get(0));
        victim.put("cases", results.size() > 1 ? results.get(1) : new ArrayList<>());
        ctx.json(victim);
    }

    private static Object nullIfEmpty(Object val) {
        if (val == null || val.toString().trim().isEmpty()) return null;
        return val;
    }

    private static void addVictim(Context ctx) {
        Map<String, Object> data = ctx.bodyAsClass(Map.class);
        String[] required = {"victim_id", "sex", "descent", "age"};
        for (String field : required) {
            if (!data.containsKey(field) || data.get(field).toString().isEmpty()) {
                ctx.status(400).json(Map.of("error", "Missing required field: " + field));
                return;
            }
        }
        try {
            repo.executeUpdate("INSERT INTO VICTIM (victim_id, sex, descent, age) VALUES (?, ?, ?, ?)",
                    Integer.parseInt(data.get("victim_id").toString()),
                    data.get("sex"),
                    data.get("descent"),
                    Integer.parseInt(data.get("age").toString()));
            ctx.status(201).json(Map.of("success", true, "victim_id", data.get("victim_id")));
        } catch (Exception e) {
            System.err.println("Error adding victim: " + e.getMessage());
            e.printStackTrace();
            ctx.status(500).json(Map.of("error", e.getMessage()));
        }
    }

    private static void searchVictimsByProfile(Context ctx) {
        String sex = ctx.queryParam("sex");
        String descent = ctx.queryParam("descent");
        String ageMinStr = ctx.queryParam("age_min");
        String ageMaxStr = ctx.queryParam("age_max");

        Integer ageMin = (ageMinStr != null && !ageMinStr.isEmpty()) ? Integer.parseInt(ageMinStr) : null;
        Integer ageMax = (ageMaxStr != null && !ageMaxStr.isEmpty()) ? Integer.parseInt(ageMaxStr) : null;

        List<List<Map<String, Object>>> results = repo.callProcedure("SearchVictimsByProfile",
                (sex != null && !sex.trim().isEmpty()) ? sex.trim() : null,
                (descent != null && !descent.trim().isEmpty()) ? descent.trim() : null,
                ageMin, ageMax);

        ctx.json(results.isEmpty() ? new ArrayList<>() : results.get(0));
    }

    // --- Cases ---
    private static void addCase(Context ctx) {
        Map<String, Object> data = ctx.bodyAsClass(Map.class);
        String[] required = {"case_id", "status", "area_code"};
        for (String field : required) {
            if (!data.containsKey(field) || data.get(field).toString().isEmpty()) {
                ctx.status(400).json(Map.of("error", "Missing required field: " + field));
                return;
            }
        }
        try {
            repo.executeUpdate(
                    "INSERT INTO CRIME_CASE (case_id, time, area_code, status, motivation, latitude, longitude, class_id) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                    Integer.parseInt(data.get("case_id").toString()),
                    nullIfEmpty(data.get("time")),
                    data.get("area_code"),
                    data.get("status"),
                    nullIfEmpty(data.get("motivation")),
                    data.get("latitude") != null && !data.get("latitude").toString().isEmpty() ? Double.parseDouble(data.get("latitude").toString()) : null,
                    data.get("longitude") != null && !data.get("longitude").toString().isEmpty() ? Double.parseDouble(data.get("longitude").toString()) : null,
                    data.get("class_id") != null && !data.get("class_id").toString().isEmpty() ? Integer.parseInt(data.get("class_id").toString()) : null
            );

            if (data.containsKey("victim_id") && data.get("victim_id") != null && !data.get("victim_id").toString().isEmpty()) {
                repo.executeUpdate("INSERT IGNORE INTO SUFFERS (victim_id, case_id) VALUES (?, ?)",
                        Integer.parseInt(data.get("victim_id").toString()),
                        Integer.parseInt(data.get("case_id").toString()));
            }

            ctx.status(201).json(Map.of("success", true, "case_id", data.get("case_id")));
        } catch (Exception e) {
            System.err.println("Error adding case: " + e.getMessage());
            e.printStackTrace();
            ctx.status(500).json(Map.of("error", e.getMessage()));
        }
    }

    private static void getCases(Context ctx) {
        String search = ctx.queryParam("search");
        String status = ctx.queryParam("status");
        String area = ctx.queryParam("area");

        List<String> whereClauses = new ArrayList<>();
        List<Object> params = new ArrayList<>();

        if (search != null && !search.trim().isEmpty()) {
            whereClauses.add("(cc.case_id = ? OR cl.description LIKE ? OR cc.motivation LIKE ?)");
            params.add(search);
            params.add("%" + search + "%");
            params.add("%" + search + "%");
        }
        if (status != null && !status.trim().isEmpty()) {
            whereClauses.add("cc.status = ?");
            params.add(status);
        }
        if (area != null && !area.trim().isEmpty()) {
            whereClauses.add("cc.area_code = ?");
            params.add(area);
        }

        String whereSql = whereClauses.isEmpty() ? "" : "WHERE " + String.join(" AND ", whereClauses);
        String sql = "SELECT cc.*, cl.description AS crime_description, cl.part, cl.code " +
                     "FROM CRIME_CASE cc " +
                     "LEFT JOIN CLASSIFICATION cl ON cc.class_id = cl.class_id " +
                     whereSql + " LIMIT 100";

        ctx.json(repo.query(sql, params.toArray()));
    }

    private static void getCasesByStatus(Context ctx) {
        String status = ctx.pathParam("status");
        List<List<Map<String, Object>>> results = repo.callProcedure("GetCasesByStatus", status);
        ctx.json(results.isEmpty() ? new ArrayList<>() : results.get(0));
    }

    private static void getCasesByMotivation(Context ctx) {
        String keyword = ctx.pathParam("keyword");
        List<List<Map<String, Object>>> results = repo.callProcedure("GetCasesByMotivation", keyword);
        ctx.json(results.isEmpty() ? new ArrayList<>() : results.get(0));
    }

    private static void getCase(Context ctx) {
        int caseId = Integer.parseInt(ctx.pathParam("case_id"));
        List<List<Map<String, Object>>> results = repo.callProcedure("GetCaseSummary", caseId);
        if (results.isEmpty() || results.get(0).isEmpty()) {
            ctx.status(404).json(Map.of("error", "Case not found"));
            return;
        }
        Map<String, Object> crimeCase = new HashMap<>(results.get(0).get(0));
        crimeCase.put("victims", results.size() > 1 ? results.get(1) : new ArrayList<>());
        crimeCase.put("reports", results.size() > 2 ? results.get(2) : new ArrayList<>());
        ctx.json(crimeCase);
    }

    // --- Reports ---
    private static void addReport(Context ctx) {
        Map<String, Object> data = ctx.bodyAsClass(Map.class);
        String[] required = {"report_id", "case_id", "district"};
        for (String field : required) {
            if (!data.containsKey(field) || data.get(field).toString().isEmpty()) {
                ctx.status(400).json(Map.of("error", "Missing required field: " + field));
                return;
            }
        }
        try {
            repo.executeUpdate("INSERT INTO REPORT (report_id, case_id, time, district) VALUES (?, ?, ?, ?)",
                    Integer.parseInt(data.get("report_id").toString()),
                    Integer.parseInt(data.get("case_id").toString()),
                    nullIfEmpty(data.get("time")),
                    data.get("district"));
            ctx.status(201).json(Map.of("success", true, "report_id", data.get("report_id")));
        } catch (Exception e) {
            System.err.println("Error adding report: " + e.getMessage());
            e.printStackTrace();
            ctx.status(500).json(Map.of("error", e.getMessage()));
        }
    }

    private static void getReports(Context ctx) {
        String search = ctx.queryParam("search");
        String district = ctx.queryParam("district");

        List<String> whereClauses = new ArrayList<>();
        List<Object> params = new ArrayList<>();

        if (search != null && !search.trim().isEmpty()) {
            whereClauses.add("(r.report_id = ? OR r.district LIKE ?)");
            params.add(search);
            params.add("%" + search + "%");
        }
        if (district != null && !district.trim().isEmpty()) {
            whereClauses.add("r.district = ?");
            params.add(district);
        }

        String whereSql = whereClauses.isEmpty() ? "" : "WHERE " + String.join(" AND ", whereClauses);
        String sql = "SELECT r.*, cl.description AS crime_description " +
                     "FROM REPORT r " +
                     "LEFT JOIN CRIME_CASE cc ON r.case_id = cc.case_id " +
                     "LEFT JOIN CLASSIFICATION cl ON cc.class_id = cl.class_id " +
                     whereSql + " LIMIT 100";

        ctx.json(repo.query(sql, params.toArray()));
    }

    private static void getReportDetail(Context ctx) {
        int reportId = Integer.parseInt(ctx.pathParam("report_id"));
        List<List<Map<String, Object>>> results = repo.callProcedure("GetReportDetail", reportId);
        if (results.isEmpty() || results.get(0).isEmpty()) {
            ctx.status(404).json(Map.of("error", "Report not found"));
            return;
        }
        Map<String, Object> report = new HashMap<>(results.get(0).get(0));
        report.put("victims", results.size() > 1 ? results.get(1) : new ArrayList<>());
        ctx.json(report);
    }

    // --- Areas ---
    private static void getAreas(Context ctx) {
        List<List<Map<String, Object>>> results = repo.callProcedure("GetCrimesByArea", "");
        ctx.json(results.isEmpty() ? new ArrayList<>() : results.get(0));
    }

    private static void getAreaCases(Context ctx) {
        String areaCode = ctx.pathParam("area_code");
        List<List<Map<String, Object>>> results = repo.callProcedure("GetCrimesByArea", areaCode);
        ctx.json(results.isEmpty() ? new ArrayList<>() : results.get(0));
    }

    // --- Classifications ---
    private static void getClassifications(Context ctx) {
        String search = ctx.queryParam("search");
        if (search != null && !search.trim().isEmpty()) {
            ctx.json(repo.query("SELECT * FROM CLASSIFICATION WHERE description LIKE ? OR code LIKE ?", "%" + search + "%", "%" + search + "%"));
        } else {
            ctx.json(repo.query("SELECT * FROM CLASSIFICATION LIMIT 200"));
        }
    }

    // --- Stats ---
    private static void getStats(Context ctx) {
        List<List<Map<String, Object>>> results = repo.callProcedure("GetCrimeStatsSummary");
        Map<String, Object> response = new HashMap<>();
        Map<String, Object> counts = results.size() > 0 && !results.get(0).isEmpty() ? results.get(0).get(0) : new HashMap<>();
        
        response.put("total_victims", counts.getOrDefault("total_victims", 0));
        response.put("total_cases", counts.getOrDefault("total_cases", 0));
        response.put("total_reports", counts.getOrDefault("total_reports", 0));
        response.put("status_breakdown", results.size() > 1 ? results.get(1) : new ArrayList<>());
        response.put("top_crimes", results.size() > 2 ? results.get(2) : new ArrayList<>());
        response.put("area_breakdown", results.size() > 3 ? results.get(3) : new ArrayList<>());
        
        ctx.json(response);
    }

    // --- Hotspots ---
    private static void getHotspots(Context ctx) {
        String status = ctx.queryParam("status");
        String classId = ctx.queryParam("class_id");

        List<String> whereClauses = new ArrayList<>(Arrays.asList(
                "cc.latitude IS NOT NULL",
                "cc.longitude IS NOT NULL",
                "cc.latitude != 0",
                "cc.longitude != 0"
        ));
        List<Object> params = new ArrayList<>();

        if (status != null && !status.trim().isEmpty()) {
            whereClauses.add("TRIM(UPPER(cc.status)) = TRIM(UPPER(?))");
            params.add(status);
        }
        if (classId != null && !classId.trim().isEmpty()) {
            whereClauses.add("cc.class_id = ?");
            params.add(classId);
        }

        String whereSql = "WHERE " + String.join(" AND ", whereClauses);
        String sql = "SELECT cc.case_id, cc.latitude, cc.longitude, cc.status, cc.area_code, cl.description AS crime_description " +
                     "FROM CRIME_CASE cc " +
                     "LEFT JOIN CLASSIFICATION cl ON cc.class_id = cl.class_id " +
                     whereSql;

        ctx.json(repo.query(sql, params.toArray()));
    }

    // --- Charts ---
    private static void chartCrimesByArea(Context ctx) {
        ctx.json(repo.query("SELECT area_code, COUNT(*) AS total FROM CRIME_CASE WHERE area_code IS NOT NULL AND area_code != '' GROUP BY area_code ORDER BY total DESC LIMIT 20"));
    }

    private static void chartCrimeTrend(Context ctx) {
        List<Map<String, Object>> rows = repo.query(
            "SELECT DATE_FORMAT(COALESCE(STR_TO_DATE(r.time, '%m/%d/%Y'), STR_TO_DATE(r.time, '%Y-%m-%d'), STR_TO_DATE(SUBSTRING(r.time, 1, 8), '%Y%m%d')), '%Y-%m') AS month, COUNT(*) AS total " +
            "FROM REPORT r WHERE r.time IS NOT NULL AND COALESCE(STR_TO_DATE(r.time, '%m/%d/%Y'), STR_TO_DATE(r.time, '%Y-%m-%d'), STR_TO_DATE(SUBSTRING(r.time, 1, 8), '%Y%m%d')) IS NOT NULL " +
            "GROUP BY month ORDER BY month ASC"
        );
        if (rows.isEmpty()) {
            rows = repo.query(
                "SELECT DATE_FORMAT(COALESCE(STR_TO_DATE(time, '%m/%d/%Y'), STR_TO_DATE(time, '%Y-%m-%d'), STR_TO_DATE(SUBSTRING(time, 1, 8), '%Y%m%d')), '%Y-%m') AS month, COUNT(*) AS total " +
                "FROM CRIME_CASE WHERE time IS NOT NULL AND COALESCE(STR_TO_DATE(time, '%m/%d/%Y'), STR_TO_DATE(time, '%Y-%m-%d'), STR_TO_DATE(SUBSTRING(time, 1, 8), '%Y%m%d')) IS NOT NULL " +
                "GROUP BY month ORDER BY month ASC"
            );
        }
        ctx.json(rows);
    }

    private static void chartVictimAge(Context ctx) {
        ctx.json(repo.query(
            "SELECT CASE WHEN age < 10 THEN '0-9' WHEN age < 20 THEN '10-19' WHEN age < 30 THEN '20-29' WHEN age < 40 THEN '30-39' WHEN age < 50 THEN '40-49' " +
            "WHEN age < 60 THEN '50-59' WHEN age < 70 THEN '60-69' WHEN age < 80 THEN '70-79' ELSE '80+' END AS age_group, COUNT(*) AS total " +
            "FROM VICTIM WHERE age IS NOT NULL AND age > 0 GROUP BY age_group ORDER BY MIN(age)"
        ));
    }
}

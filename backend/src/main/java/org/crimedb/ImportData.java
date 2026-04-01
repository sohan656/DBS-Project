package org.crimedb;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVRecord;

import java.io.FileReader;
import java.io.Reader;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public class ImportData {

    private static final String URL = "jdbc:mysql://localhost:3306/crime_db?allowPublicKeyRetrieval=true&useSSL=false";
    private static final String USER = "root";
    private static final String PASSWORD = "passwd"; // Fallback to 'passwd', can be configured

    public static void main(String[] args) {
        String csvFilePath = "crime_sample.csv";
        if (args.length > 0) {
            csvFilePath = args[0];
        }

        // If default file doesn't exist, try backend/ prefix (in case run from root)
        java.io.File file = new java.io.File(csvFilePath);
        if (!file.exists() && csvFilePath.equals("crime_sample.csv")) {
            csvFilePath = "backend/crime_sample.csv";
        }

        try (Connection conn = DriverManager.getConnection(URL, USER, PASSWORD)) {
            System.out.println("Connected to MySQL Database.");

            Set<Integer> insertedClassifications = new HashSet<>();
            int currentVictimId = 1000;
            int currentReportId = 5000;

            String insertClassSql = "INSERT INTO CLASSIFICATION (class_id, part, code, description) VALUES (?, ?, ?, ?)";
            String insertVictimSql = "INSERT INTO VICTIM (victim_id, descent, age, sex) VALUES (?, ?, ?, ?)";
            String insertCaseSql = "INSERT INTO CRIME_CASE (case_id, time, area_code, status, motivation, latitude, longitude, class_id) VALUES (?, ?, ?, ?, ?, ?, ?, ?)";
            String insertReportSql = "INSERT INTO REPORT (report_id, case_id, time, district) VALUES (?, ?, ?, ?)";
            String insertSuffersSql = "INSERT INTO SUFFERS (victim_id, case_id) VALUES (?, ?)";

            try (
                PreparedStatement psClass = conn.prepareStatement(insertClassSql);
                PreparedStatement psVictim = conn.prepareStatement(insertVictimSql);
                PreparedStatement psCase = conn.prepareStatement(insertCaseSql);
                PreparedStatement psReport = conn.prepareStatement(insertReportSql);
                PreparedStatement psSuffers = conn.prepareStatement(insertSuffersSql);
                Reader reader = new FileReader(csvFilePath)
            ) {
                Iterable<CSVRecord> records = CSVFormat.DEFAULT
                        .builder()
                        .setHeader()
                        .setSkipHeaderRecord(true)
                        .build()
                        .parse(reader);

                System.out.println("Reading CSV and inserting records from " + csvFilePath + "...");
                conn.setAutoCommit(false); // Enable batch processing

                int batchSize = 0;
                // Using single letters like M and d to make them more flexible for both 01/01/2023 and 1/1/2023
                DateTimeFormatter caseTimeFormatter = DateTimeFormatter.ofPattern("M/d/yyyy HHmm", Locale.US);
                DateTimeFormatter caseTimeFormatterAlt = DateTimeFormatter.ofPattern("yyyy-MM-dd HHmm", Locale.US);
                DateTimeFormatter reportTimeFormatter = DateTimeFormatter.ofPattern("M/d/yyyy h:m:s a", Locale.US);

                for (CSVRecord record : records) {
                    try {
                        int caseId = Integer.parseInt(record.get("DR_NO"));

                        int classId = Integer.parseInt(record.get("Crm Cd"));
                        String classPart = record.get("Part 1-2");
                        String classDesc = record.get("Crm Cd Desc");

                        String victAgeStr = record.get("Vict Age");
                        Integer victAge = (victAgeStr != null && !victAgeStr.trim().isEmpty()) ? Integer.parseInt(victAgeStr) : null;
                        String victSex = record.get("Vict Sex");
                        if (victSex == null || victSex.trim().isEmpty()) victSex = "Unknown";
                        String victDescent = record.get("Vict Descent");
                        if (victDescent == null || victDescent.trim().isEmpty()) victDescent = "Unknown";

                        String dateOcc = record.get("DATE OCC");
                        String timeOcc = record.get("TIME OCC");
                        // pad timeOcc to 4 chars
                        while (timeOcc.length() < 4) {
                            timeOcc = "0" + timeOcc;
                        }
                        
                        LocalDateTime caseTime;
                        // Attempt to parse based on format. DATE OCC might have time component of 12:00:00 AM
                        String cleanDateOcc = dateOcc.contains(" ") ? dateOcc.split(" ")[0] : dateOcc;
                        try {
                            caseTime = LocalDateTime.parse(cleanDateOcc + " " + timeOcc, caseTimeFormatter);
                        } catch (Exception e) {
                            caseTime = LocalDateTime.parse(cleanDateOcc + " " + timeOcc, caseTimeFormatterAlt);
                        }

                        String areaCode = record.get("AREA");
                        String status = record.get("Status Desc");
                        String motivation = record.get("Mocodes");
                        if (motivation == null || motivation.trim().isEmpty()) motivation = "None listed";
                        
                        double lat = Double.parseDouble(record.get("LAT"));
                        double lon = Double.parseDouble(record.get("LON"));

                        String dateRptd = record.get("Date Rptd");
                        LocalDateTime reportTime;
                        try {
                            reportTime = LocalDateTime.parse(dateRptd, reportTimeFormatter);
                        } catch (Exception e) {
                            // Fallback if seconds are missing: MM/dd/yyyy hh:mm a
                            reportTime = LocalDateTime.parse(dateRptd, DateTimeFormatter.ofPattern("M/d/yyyy h:m a", Locale.US));
                        }
                        String district = record.get("Rpt Dist No");

                        // 1. CLASSIFICATION
                        if (!insertedClassifications.contains(classId)) {
                            psClass.setInt(1, classId);
                            psClass.setString(2, classPart);
                            psClass.setString(3, String.valueOf(classId));
                            psClass.setString(4, classDesc);
                            psClass.addBatch();
                            insertedClassifications.add(classId);
                        }

                        // 2. VICTIM
                        psVictim.setInt(1, currentVictimId);
                        psVictim.setString(2, victDescent);
                        if (victAge != null) {
                            psVictim.setInt(3, victAge);
                        } else {
                            psVictim.setNull(3, java.sql.Types.INTEGER);
                        }
                        psVictim.setString(4, victSex);
                        psVictim.addBatch();

                        // 3. CRIME_CASE
                        psCase.setInt(1, caseId);
                        psCase.setObject(2, caseTime);
                        psCase.setString(3, areaCode);
                        psCase.setString(4, status);
                        psCase.setString(5, motivation);
                        psCase.setDouble(6, lat);
                        psCase.setDouble(7, lon);
                        psCase.setInt(8, classId);
                        psCase.addBatch();

                        // 4. REPORT
                        psReport.setInt(1, currentReportId);
                        psReport.setInt(2, caseId);
                        psReport.setObject(3, reportTime);
                        psReport.setString(4, district);
                        psReport.addBatch();

                        // 5. SUFFERS junction
                        psSuffers.setInt(1, currentVictimId);
                        psSuffers.setInt(2, caseId);
                        psSuffers.addBatch();

                        currentVictimId++;
                        currentReportId++;
                        batchSize++;

                        if (batchSize % 1000 == 0) {
                            psClass.executeBatch();
                            psVictim.executeBatch();
                            psCase.executeBatch();
                            psReport.executeBatch();
                            psSuffers.executeBatch();
                            conn.commit();
                            System.out.println("Inserted " + batchSize + " records...");
                        }

                    } catch (Exception e) {
                        System.err.println("Error parsing row: " + record);
                        e.printStackTrace();
                    }
                }

                // Execute remaining
                psClass.executeBatch();
                psVictim.executeBatch();
                psCase.executeBatch();
                psReport.executeBatch();
                psSuffers.executeBatch();
                conn.commit();

                System.out.println("All valid records inserted and committed successfully!");

            } catch (Exception e) {
                System.err.println("Import failed: " + e.getMessage());
                e.printStackTrace();
                if (!conn.getAutoCommit()) {
                    conn.rollback();
                }
            }

        } catch (SQLException e) {
            System.err.println("Database connection failed: " + e.getMessage());
            e.printStackTrace();
        }
    }
}

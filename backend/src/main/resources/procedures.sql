
USE crime_db;

-- ─────────────────────────────────────────────────────────────
-- 1. GET VICTIM WITH ALL THEIR CASES
--    Returns victim info + every case they are linked to
-- ─────────────────────────────────────────────────────────────
DROP PROCEDURE IF EXISTS GetVictimWithCases;
DELIMITER $$
CREATE PROCEDURE GetVictimWithCases(IN p_victim_id INT)
BEGIN
    -- Victim details
    SELECT * FROM VICTIM WHERE victim_id = p_victim_id;

    -- All cases linked to this victim
    SELECT
        cc.case_id,
        cc.time,
        cc.area_code,
        cc.status,
        cc.motivation,
        cc.latitude,
        cc.longitude,
        cl.description  AS crime_description,
        cl.part,
        cl.code
    FROM SUFFERS s
    JOIN CRIME_CASE cc    ON s.case_id   = cc.case_id
    LEFT JOIN CLASSIFICATION cl ON cc.class_id = cl.class_id
    WHERE s.victim_id = p_victim_id;
END$$
DELIMITER ;


-- ─────────────────────────────────────────────────────────────
-- 2. GET FULL CASE SUMMARY
--    Returns case info + its victims + its reports in one call
-- ─────────────────────────────────────────────────────────────
DROP PROCEDURE IF EXISTS GetCaseSummary;
DELIMITER $$
CREATE PROCEDURE GetCaseSummary(IN p_case_id INT)
BEGIN
    -- Case + classification
    SELECT
        cc.*,
        cl.description AS crime_description,
        cl.part,
        cl.code
    FROM CRIME_CASE cc
    LEFT JOIN CLASSIFICATION cl ON cc.class_id = cl.class_id
    WHERE cc.case_id = p_case_id;

    -- Victims of this case
    SELECT v.*
    FROM SUFFERS s
    JOIN VICTIM v ON s.victim_id = v.victim_id
    WHERE s.case_id = p_case_id;

    -- Reports filed for this case
    SELECT * FROM REPORT WHERE case_id = p_case_id;
END$$
DELIMITER ;


-- ─────────────────────────────────────────────────────────────
-- 3. GET CRIMES BY AREA
--    Count and list cases grouped by area code
-- ─────────────────────────────────────────────────────────────
DROP PROCEDURE IF EXISTS GetCrimesByArea;
DELIMITER $$
CREATE PROCEDURE GetCrimesByArea(IN p_area_code VARCHAR(20))
BEGIN
    IF p_area_code IS NULL OR p_area_code = '' THEN
        -- Summary of ALL areas
        SELECT
            cc.area_code,
            COUNT(*)                        AS total_cases,
            SUM(cc.status = 'AO')           AS solved,
            SUM(cc.status = 'IC')           AS under_investigation,
            SUM(cc.status IN ('AA','JA','JO')) AS other
        FROM CRIME_CASE cc
        GROUP BY cc.area_code
        ORDER BY total_cases DESC;
    ELSE
        -- Detail for a specific area
        SELECT
            cc.case_id,
            cc.time,
            cc.status,
            cc.motivation,
            cl.description AS crime_description
        FROM CRIME_CASE cc
        LEFT JOIN CLASSIFICATION cl ON cc.class_id = cl.class_id
        WHERE cc.area_code = p_area_code
        ORDER BY cc.time DESC;
    END IF;
END$$
DELIMITER ;


-- ─────────────────────────────────────────────────────────────
-- 4. SEARCH VICTIMS BY PROFILE
--    Filter by sex, descent, and/or age range
-- ─────────────────────────────────────────────────────────────
DROP PROCEDURE IF EXISTS SearchVictimsByProfile;
DELIMITER $$
CREATE PROCEDURE SearchVictimsByProfile(
    IN p_sex     VARCHAR(5),
    IN p_descent VARCHAR(50),
    IN p_age_min INT,
    IN p_age_max INT
)
BEGIN
    SELECT *
    FROM VICTIM
    WHERE
        (p_sex     IS NULL OR p_sex     = '' OR sex     = p_sex)
        AND (p_descent IS NULL OR p_descent = '' OR descent = p_descent)
        AND (p_age_min IS NULL OR age >= p_age_min)
        AND (p_age_max IS NULL OR age <= p_age_max)
    ORDER BY victim_id;
END$$
DELIMITER ;


-- ─────────────────────────────────────────────────────────────
-- 5. GET CASES BY STATUS
--    Return all cases matching a given status with full detail
-- ─────────────────────────────────────────────────────────────
DROP PROCEDURE IF EXISTS GetCasesByStatus;
DELIMITER $$
CREATE PROCEDURE GetCasesByStatus(IN p_status VARCHAR(10))
BEGIN
    SELECT
        cc.case_id,
        cc.time,
        cc.area_code,
        cc.status,
        cc.motivation,
        cl.description AS crime_description,
        cl.part,
        COUNT(s.victim_id) AS victim_count
    FROM CRIME_CASE cc
    LEFT JOIN CLASSIFICATION cl ON cc.class_id = cl.class_id
    LEFT JOIN SUFFERS s         ON cc.case_id  = s.case_id
    WHERE cc.status = p_status
    GROUP BY cc.case_id, cc.time, cc.area_code, cc.status,
             cc.motivation, cl.description, cl.part
    ORDER BY cc.time DESC;
END$$
DELIMITER ;


-- ─────────────────────────────────────────────────────────────
-- 6. GET CRIME STATISTICS SUMMARY
--    High-level dashboard numbers
-- ─────────────────────────────────────────────────────────────
DROP PROCEDURE IF EXISTS GetCrimeStatsSummary;
DELIMITER $$
CREATE PROCEDURE GetCrimeStatsSummary()
BEGIN
    -- Overall counts
    SELECT
        (SELECT COUNT(*) FROM VICTIM)     AS total_victims,
        (SELECT COUNT(*) FROM CRIME_CASE) AS total_cases,
        (SELECT COUNT(*) FROM REPORT)     AS total_reports;

    -- Cases per status
    SELECT status, COUNT(*) AS count
    FROM CRIME_CASE
    GROUP BY status
    ORDER BY count DESC;

    -- Top 5 crime types
    SELECT cl.description, COUNT(*) AS count
    FROM CRIME_CASE cc
    JOIN CLASSIFICATION cl ON cc.class_id = cl.class_id
    GROUP BY cl.description
    ORDER BY count DESC
    LIMIT 5;

    -- Cases per area (top 10)
    SELECT area_code, COUNT(*) AS count
    FROM CRIME_CASE
    GROUP BY area_code
    ORDER BY count DESC
    LIMIT 10;
END$$
DELIMITER ;


-- ─────────────────────────────────────────────────────────────
-- 7. GET CASES BY MOTIVATION
--    Find all cases matching a motivation keyword
-- ─────────────────────────────────────────────────────────────
DROP PROCEDURE IF EXISTS GetCasesByMotivation;
DELIMITER $$
CREATE PROCEDURE GetCasesByMotivation(IN p_keyword VARCHAR(100))
BEGIN
    SELECT
        cc.case_id,
        cc.time,
        cc.area_code,
        cc.status,
        cc.motivation,
        cl.description AS crime_description
    FROM CRIME_CASE cc
    LEFT JOIN CLASSIFICATION cl ON cc.class_id = cl.class_id
    WHERE cc.motivation LIKE CONCAT('%', p_keyword, '%')
    ORDER BY cc.time DESC;
END$$
DELIMITER ;


-- ─────────────────────────────────────────────────────────────
-- 8. GET REPORT WITH CASE AND VICTIMS
--    Full detail for a single report
-- ─────────────────────────────────────────────────────────────
DROP PROCEDURE IF EXISTS GetReportDetail;
DELIMITER $$
CREATE PROCEDURE GetReportDetail(IN p_report_id INT)
BEGIN
    -- Report + case info
    SELECT
        r.*,
        cc.status,
        cc.area_code,
        cc.motivation,
        cl.description AS crime_description
    FROM REPORT r
    JOIN CRIME_CASE cc          ON r.case_id   = cc.case_id
    LEFT JOIN CLASSIFICATION cl ON cc.class_id = cl.class_id
    WHERE r.report_id = p_report_id;

    -- Victims linked to the same case
    SELECT v.*
    FROM REPORT r
    JOIN SUFFERS s ON r.case_id    = s.case_id
    JOIN VICTIM  v ON s.victim_id  = v.victim_id
    WHERE r.report_id = p_report_id;
END$$
DELIMITER ;


-- ─────────────────────────────────────────────────────────────
-- 9. VALIDATE VICTIM AGE
--    Ensures victim age is between 0 and 120
-- ─────────────────────────────────────────────────────────────
DROP TRIGGER IF EXISTS Before_Victim_Insert;
DELIMITER $$
CREATE TRIGGER Before_Victim_Insert
BEFORE INSERT ON VICTIM
FOR EACH ROW
BEGIN
    IF NEW.age < 0 OR NEW.age > 120 THEN
        SIGNAL SQLSTATE '45000' 
        SET MESSAGE_TEXT = 'Error: Age must be between 0 and 120.';
    END IF;
END$$
DELIMITER ;


-- ─────────────────────────────────────────────────────────────
-- 10. AUTO-UPDATE CASE STATUS
--     Sets case status to 'IC' (Invest Cont) when a report is filed
-- ─────────────────────────────────────────────────────────────
DROP TRIGGER IF EXISTS After_Report_Insert;
DELIMITER $$
CREATE TRIGGER After_Report_Insert
AFTER INSERT ON REPORT
FOR EACH ROW
BEGIN
    UPDATE CRIME_CASE 
    SET status = 'Invest Cont' 
    WHERE case_id = NEW.case_id AND status != 'Invest Cont';
END$$
DELIMITER ;

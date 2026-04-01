CREATE TABLE VICTIM (
    victim_id INT PRIMARY KEY,
    descent VARCHAR(50),
    age INT,
    sex VARCHAR(10)
);

CREATE TABLE CLASSIFICATION (
    class_id INT PRIMARY KEY,
    part VARCHAR(20),
    code VARCHAR(50),
    description VARCHAR(255)
);

CREATE TABLE CRIME_CASE (
    case_id INT PRIMARY KEY,
    time DATETIME,
    area_code VARCHAR(20),
    status VARCHAR(50),
    motivation VARCHAR(100),
    latitude DECIMAL(9, 6),
    longitude DECIMAL(9, 6),
    class_id INT,
    FOREIGN KEY (class_id) REFERENCES CLASSIFICATION(class_id)
);

CREATE TABLE REPORT (
    report_id INT PRIMARY KEY,
    case_id INT,
    time DATETIME,
    district VARCHAR(100),
    FOREIGN KEY (case_id) REFERENCES CRIME_CASE(case_id)
);

CREATE TABLE SUFFERS (
    victim_id INT,
    case_id INT,
    PRIMARY KEY (victim_id, case_id),
    FOREIGN KEY (victim_id) REFERENCES VICTIM(victim_id),
    FOREIGN KEY (case_id) REFERENCES CRIME_CASE(case_id)
);

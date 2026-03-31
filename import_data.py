import csv
import mysql.connector
from datetime import datetime

# --- DATABASE CONFIGURATION ---
USERNAME = 'root'
PASSWORD = 'sohan@mysql'
HOST = 'localhost'
PORT = 3306  # default MySQL port
DATABASE = 'crime_db'


def import_csv_to_mysql():
    # 1. Establish the connection
    try:
        connection = mysql.connector.connect(
            user=USERNAME,
            password=PASSWORD,
            host=HOST,
            port=PORT,
            database=DATABASE
        )
        cursor = connection.cursor()
        print("Connected to MySQL Database.")
    except mysql.connector.Error as e:
        print(f"Connection failed: {e}")
        return

    # Track classifications to avoid primary key errors
    inserted_classifications = set()

    current_victim_id = 1000
    current_report_id = 5000

    # 2. Read CSV and insert
    print("Reading CSV and inserting records...")
    with open('crime_sample.csv', mode='r', encoding='utf-8-sig') as file:
        reader = csv.DictReader(file)

        for row in reader:
            try:
                # --- PARSE DATA ---
                case_id = int(row['DR_NO'])

                class_id = int(row['Crm Cd'])
                class_part = row['Part 1-2']
                class_desc = row['Crm Cd Desc']

                vict_age = int(row['Vict Age']) if row['Vict Age'] else None
                vict_sex = row['Vict Sex'] if row['Vict Sex'] else 'Unknown'
                vict_descent = row['Vict Descent'] if row['Vict Descent'] else 'Unknown'

                date_occ = row['DATE OCC']
                time_occ = row['TIME OCC'].zfill(4)
                case_time = datetime.strptime(f"{date_occ} {time_occ}", "%Y-%m-%d %H%M")

                area_code = row['AREA']
                status = row['Status Desc']
                motivation = row['Mocodes'] if row['Mocodes'] else 'None listed'
                lat = float(row['LAT'])
                lon = float(row['LON'])

                report_time = datetime.strptime(row['Date Rptd'], "%m/%d/%Y %I:%M:%S %p")
                district = row['Rpt Dist No']

                # --- INSERT INTO DATABASE ---
                # 1. CLASSIFICATION
                if class_id not in inserted_classifications:
                    cursor.execute("""
                        INSERT INTO CLASSIFICATION (class_id, part, code, description)
                        VALUES (%s, %s, %s, %s)
                    """, (class_id, class_part, str(class_id), class_desc))
                    inserted_classifications.add(class_id)

                # 2. VICTIM
                cursor.execute("""
                    INSERT INTO VICTIM (victim_id, descent, age, sex)
                    VALUES (%s, %s, %s, %s)
                """, (current_victim_id, vict_descent, vict_age, vict_sex))

                # 3. CRIME_CASE
                cursor.execute("""
                    INSERT INTO CRIME_CASE (case_id, time, area_code, status, motivation, latitude, longitude, class_id)
                    VALUES (%s, %s, %s, %s, %s, %s, %s, %s)
                """, (case_id, case_time, area_code, status, motivation, lat, lon, class_id))

                # 4. REPORT
                cursor.execute("""
                    INSERT INTO REPORT (report_id, case_id, time, district)
                    VALUES (%s, %s, %s, %s)
                """, (current_report_id, case_id, report_time, district))

                # 5. SUFFERS junction table
                cursor.execute("""
                    INSERT INTO SUFFERS (victim_id, case_id)
                    VALUES (%s, %s)
                """, (current_victim_id, case_id))

                current_victim_id += 1
                current_report_id += 1

            except mysql.connector.Error as e:
                print(f"Error inserting row DR_NO {case_id}: {e}")
                connection.rollback()
                continue

    connection.commit()
    print("All valid records inserted and committed successfully!")
    cursor.close()
    connection.close()

if __name__ == "__main__":
    import_csv_to_mysql()
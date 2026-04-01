package org.crimedb;

import java.sql.*;
import java.util.*;

public class Repository {

    private static final String URL = "jdbc:mysql://localhost:3306/crime_db?allowPublicKeyRetrieval=true&useSSL=false";
    private static final String USER = "root";
    private static final String PASSWORD = "passwd";

    private Connection getConnection() throws SQLException {
        return DriverManager.getConnection(URL, USER, PASSWORD);
    }

    // Helper to run a plain query and return a list of maps (like Python's dictionary cursor)
    public List<Map<String, Object>> query(String sql, Object... params) {
        List<Map<String, Object>> result = new ArrayList<>();
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setObject(i + 1, params[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                ResultSetMetaData metaData = rs.getMetaData();
                int columnCount = metaData.getColumnCount();
                while (rs.next()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    for (int i = 1; i <= columnCount; i++) {
                        row.put(metaData.getColumnName(i).toLowerCase(), rs.getObject(i));
                    }
                    result.add(row);
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return result;
    }

    // Helper to call a stored procedure that returns multiple result sets
    public List<List<Map<String, Object>>> callProcedure(String procName, Object... params) {
        List<List<Map<String, Object>>> allResults = new ArrayList<>();
        
        StringBuilder sql = new StringBuilder("{CALL ").append(procName).append("(");
        for (int i = 0; i < params.length; i++) {
            sql.append("?");
            if (i < params.length - 1) sql.append(", ");
        }
        sql.append(")}");

        try (Connection conn = getConnection();
             CallableStatement cs = conn.prepareCall(sql.toString())) {
            
            for (int i = 0; i < params.length; i++) {
                cs.setObject(i + 1, params[i]);
            }

            boolean hasResults = cs.execute();
            while (hasResults) {
                try (ResultSet rs = cs.getResultSet()) {
                    ResultSetMetaData metaData = rs.getMetaData();
                    int columnCount = metaData.getColumnCount();
                    List<Map<String, Object>> resultSetList = new ArrayList<>();
                    
                    while (rs.next()) {
                        Map<String, Object> row = new LinkedHashMap<>();
                        for (int i = 1; i <= columnCount; i++) {
                            row.put(metaData.getColumnName(i).toLowerCase(), rs.getObject(i));
                        }
                        resultSetList.add(row);
                    }
                    allResults.add(resultSetList);
                }
                hasResults = cs.getMoreResults();
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return allResults;
    }

    public boolean executeUpdate(String sql, Object... params) throws SQLException {
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setObject(i + 1, params[i]);
            }
            return ps.executeUpdate() > 0;
        }
    }
}

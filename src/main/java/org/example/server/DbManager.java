package org.example.server;

import org.apache.commons.dbcp2.BasicDataSource;
import java.sql.*;
import java.util.stream.IntStream;

public class DbManager {
    private static final String DB_URL = "jdbc:mysql://172.30.82.145:3306/cafeteria_db?characterEncoding=utf8&serverTimezone=UTC&useSSL=false&allowPublicKeyRetrieval=true&connectTimeout=30000&socketTimeout=30000";
    private static final String DB_USER = "app_user";
    private static final String DB_PASS = "rest";
    
    private static BasicDataSource ds = new BasicDataSource();

    static {
        try {
            ds.setDriverClassName("com.mysql.cj.jdbc.Driver");
            ds.setUrl(DB_URL);
            ds.setUsername(DB_USER);
            ds.setPassword(DB_PASS);
            ds.setMinIdle(5);
            ds.setMaxIdle(10);
            ds.setMaxOpenPreparedStatements(100);
        } catch (Exception e) {
            System.err.println("Fatal Error: DBCP2 DataSource initialization failed.");
            throw new RuntimeException("DBCP2 DataSource initialization failed.", e);
        }
    }

    public Connection getConnection() throws SQLException {
        return ds.getConnection();
    }

    public int executeScalarInt(String query) throws SQLException {
        try (Connection conn = getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(query)) {
            if (rs.next()) {
                return rs.getInt(1);
            }
            return -1;
        }
    }

    public int executeInsertAndGetId(Connection conn, String query) throws SQLException {
        try (Statement stmt = conn.createStatement()) {
            stmt.executeUpdate(query, Statement.RETURN_GENERATED_KEYS);
            try (ResultSet rs = stmt.getGeneratedKeys()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
            }
        }
        return -1;
    }

    public void executeQuery(Connection conn, String query) throws SQLException {
        try (Statement stmt = conn.createStatement()) {
            stmt.executeUpdate(query);
        }
    }

    public int executeUpdate(Connection conn, String query) throws SQLException {
        try (Statement stmt = conn.createStatement()) {
            return stmt.executeUpdate(query);
        }
    }

    public String executeQuery(String query) throws SQLException {
        try (Connection conn = getConnection();
             Statement stmt = conn.createStatement()) {
            if (query.toUpperCase().trim().startsWith("SELECT")) {
                try (ResultSet rs = stmt.executeQuery(query)) {
                    return serializeResultSet(rs);
                }
            } else {
                int rowsAffected = stmt.executeUpdate(query);
                return "Query OK. Rows affected: " + rowsAffected + "\n";
            }
        }
    }

    public int executeInsertAndGetId(String query) throws SQLException {
        try (Connection conn = getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.executeUpdate(query, Statement.RETURN_GENERATED_KEYS);
            try (ResultSet rs = stmt.getGeneratedKeys()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
            }
            return -1;
        }
    }

    public void executeBlobInsert(String sql, int menuId, byte[] imgData) throws SQLException {
        try (Connection conn = getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setInt(1, menuId);
            pstmt.setBytes(2, imgData);
            pstmt.executeUpdate();
        }
    }

    public byte[] executeBlobQuery(String query) throws SQLException {
        try (Connection conn = getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(query)) {
            if (rs.next()) {
                return rs.getBytes(1);
            }
            return null;
        }
    }

    public int findOrInsertMenuItem(String itemName, String category) throws SQLException {
        try (Connection conn = getConnection();
             PreparedStatement pstmtSelect = conn.prepareStatement("SELECT item_id FROM MenuItem WHERE item_name = ?")) {
            pstmtSelect.setString(1, itemName);
            try (ResultSet rs = pstmtSelect.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt("item_id");
                }
            }

            try (PreparedStatement pstmtInsert = conn.prepareStatement("INSERT INTO MenuItem (item_name, category) VALUES (?, ?)", Statement.RETURN_GENERATED_KEYS)) {
                pstmtInsert.setString(1, itemName);
                pstmtInsert.setString(2, category);
                pstmtInsert.executeUpdate();
                try (ResultSet rs = pstmtInsert.getGeneratedKeys()) {
                    if (rs.next()) {
                        return rs.getInt(1);
                    }
                }
            }
        }
        return -1;
    }

    public int findOrInsertMenuItem(Connection conn, String itemName, String category) throws SQLException {
        try (PreparedStatement pstmtSelect = conn.prepareStatement("SELECT item_id FROM MenuItem WHERE item_name = ?")) {
            pstmtSelect.setString(1, itemName);
            try (ResultSet rs = pstmtSelect.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt("item_id");
                }
            }

            try (PreparedStatement pstmtInsert = conn.prepareStatement("INSERT INTO MenuItem (item_name, category) VALUES (?, ?)", Statement.RETURN_GENERATED_KEYS)) {
                pstmtInsert.setString(1, itemName);
                pstmtInsert.setString(2, category);
                pstmtInsert.executeUpdate();
                try (ResultSet rs = pstmtInsert.getGeneratedKeys()) {
                    if (rs.next()) {
                        return rs.getInt(1);
                    }
                }
            }
        }
        return -1;
    }

    public void linkMenuItemToMenu(int menuId, int menuItemId) throws SQLException {
        try (Connection conn = getConnection();
             PreparedStatement pstmt = conn.prepareStatement("INSERT INTO MenuComposition (menu_id, item_id) VALUES (?, ?)")) {
            pstmt.setInt(1, menuId);
            pstmt.setInt(2, menuItemId);
            pstmt.executeUpdate();
        }
    }

    public void linkMenuItemToMenu(Connection conn, int menuId, int menuItemId) throws SQLException {
        try (PreparedStatement pstmt = conn.prepareStatement("INSERT INTO MenuComposition (menu_id, item_id) VALUES (?, ?)")) {
            pstmt.setInt(1, menuId);
            pstmt.setInt(2, menuItemId);
            pstmt.executeUpdate();
        }
    }

    public String authenticateUser(String id, String pwd) throws SQLException {
        String checkQuery = "SELECT password, user_type FROM User WHERE id = ?";
        try (Connection conn = getConnection();
             PreparedStatement pstmt = conn.prepareStatement(checkQuery)) {
            pstmt.setString(1, id);
            try (ResultSet rs = pstmt.executeQuery()) {
                if (rs.next()) {
                    String dbPwd = rs.getString("password");
                    String userType = rs.getString("user_type");
                    if (dbPwd.equals(pwd) || dbPwd.trim().equals(pwd)) {
                        return (userType != null) ? userType.toUpperCase() : "STUDENT";
                    }
                }
            }
        }
        return null;
    }

    public String serializeResultSet(ResultSet rs) throws SQLException {
        StringBuilder resultBuilder = new StringBuilder();
        ResultSetMetaData meta = rs.getMetaData();
        int columnCount = meta.getColumnCount();
        for (int i = 1; i <= columnCount; i++) {
            resultBuilder.append(meta.getColumnLabel(i)).append("\t");
        }
        resultBuilder.append("\n");
        while (rs.next()) {
            for (int i = 1; i <= columnCount; i++) {
                String val = rs.getString(i);
                resultBuilder.append(val == null ? "NULL" : val).append("\t");
            }
            resultBuilder.append("\n");
        }
        return resultBuilder.toString();
    }

    private void closeResources(Connection conn, Statement stmt, ResultSet rs) {
        try {
            if (rs != null) rs.close();
            if (stmt != null) stmt.close();
            if (conn != null) conn.close();
        } catch (SQLException e) {}
    }
}
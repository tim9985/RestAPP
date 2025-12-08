package org.example.server;

import org.apache.commons.dbcp2.BasicDataSource;
import java.sql.*;
import java.util.stream.IntStream;

public class DbManager {
    private static final String DB_URL = "jdbc:mysql://172.30.82.145:3306/cafeteria_db?characterEncoding=utf8&serverTimezone=UTC&useSSL=false&allowPublicKeyRetrieval=true";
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

    private Connection getConnection() throws SQLException {
        return ds.getConnection();
    }

    public String executeQuery(String query) throws SQLException {
        Connection conn = null;
        Statement stmt = null;
        ResultSet rs = null;
        try {
            conn = getConnection();
            stmt = conn.createStatement();
            if (query.toUpperCase().trim().startsWith("SELECT")) {
                rs = stmt.executeQuery(query);
                return serializeResultSet(rs);
            } else {
                int rowsAffected = stmt.executeUpdate(query);
                return "Query OK. Rows affected: " + rowsAffected + "\n";
            }
        } finally {
            closeResources(conn, stmt, rs);
        }
    }

    public int executeInsertAndGetId(String query) throws SQLException {
        Connection conn = null;
        Statement stmt = null;
        ResultSet rs = null;
        try {
            conn = getConnection();
            stmt = conn.createStatement();
            stmt.executeUpdate(query, Statement.RETURN_GENERATED_KEYS);
            rs = stmt.getGeneratedKeys();
            if (rs.next()) return rs.getInt(1);
            return -1;
        } finally {
            closeResources(conn, stmt, rs);
        }
    }

    public void executeBlobInsert(String sql, int menuId, byte[] imgData) throws SQLException {
        Connection conn = null;
        PreparedStatement pstmt = null;
        try {
            conn = getConnection();
            pstmt = conn.prepareStatement(sql);
            pstmt.setInt(1, menuId);
            pstmt.setBytes(2, imgData);
            pstmt.executeUpdate();
        } finally {
            closeResources(conn, pstmt, null);
        }
    }

    public byte[] executeBlobQuery(String query) throws SQLException {
        Connection conn = null;
        Statement stmt = null;
        ResultSet rs = null;
        try {
            conn = getConnection();
            stmt = conn.createStatement();
            rs = stmt.executeQuery(query);
            if (rs.next()) {
                return rs.getBytes(1);
            }
            return null;
        } finally {
            closeResources(conn, stmt, rs);
        }
    }

    public int findOrInsertMenuItem(String itemName, String category) throws SQLException {
        Connection conn = null;
        PreparedStatement pstmt = null;
        ResultSet rs = null;
        try {
            conn = getConnection();
            pstmt = conn.prepareStatement("SELECT item_id FROM MenuItem WHERE item_name = ?");
            pstmt.setString(1, itemName);
            rs = pstmt.executeQuery();

            if (rs.next()) {
                return rs.getInt("item_id");
            } else {
                rs.close();
                pstmt.close();
                pstmt = conn.prepareStatement("INSERT INTO MenuItem (item_name, category) VALUES (?, ?)", Statement.RETURN_GENERATED_KEYS);
                pstmt.setString(1, itemName);
                pstmt.setString(2, category);
                pstmt.executeUpdate();
                rs = pstmt.getGeneratedKeys();
                if (rs.next()) {
                    return rs.getInt(1);
                }
            }
            return -1;
        } finally {
            closeResources(conn, pstmt, rs);
        }
    }

    public void linkMenuItemToMenu(int menuId, int menuItemId) throws SQLException {
        Connection conn = null;
        PreparedStatement pstmt = null;
        try {
            conn = getConnection();
            pstmt = conn.prepareStatement("INSERT INTO MenuComposition (menu_id, item_id) VALUES (?, ?)");
            pstmt.setInt(1, menuId);
            pstmt.setInt(2, menuItemId);
            pstmt.executeUpdate();
        } finally {
            closeResources(conn, pstmt, null);
        }
    }

    public String authenticateUser(String id, String pwd) throws SQLException {
        String checkQuery = "SELECT password, user_type FROM User WHERE id = ?";
        Connection conn = null;
        PreparedStatement pstmt = null;
        ResultSet rs = null;

        System.out.println("\n🔍 [로그인 정밀 분석] ID: " + id);

        try {
            conn = getConnection();
            pstmt = conn.prepareStatement(checkQuery);
            pstmt.setString(1, id);
            rs = pstmt.executeQuery();

            if (rs.next()) {
                String dbPwdRaw = rs.getString("password");
                String dbPwdTrim = dbPwdRaw.trim();
                String userType = rs.getString("user_type");

                System.out.println("   ▶ DB 저장값: [" + dbPwdRaw + "] (길이: " + dbPwdRaw.length() + ")");
                System.out.println("   ▶ 유저 입력: [" + pwd + "] (길이: " + pwd.length() + ")");

                if (dbPwdRaw.equals(pwd)) {
                    System.out.println("   ✅ 정확히 일치함.");
                    return (userType != null) ? userType.toUpperCase() : "STUDENT";
                }
                else if (dbPwdTrim.equals(pwd)) {
                    System.out.println("   ⚠️ 길이 불일치 -> 공백 제거 후 일치함! (DB 데이터에 공백 있음)");
                    return (userType != null) ? userType.toUpperCase() : "STUDENT";
                } else {
                    System.out.println("   ❌ 비밀번호 완전 불일치.");
                }
            } else {
                System.out.println("   ❌ DB에서 ID를 찾을 수 없음.");
            }
            return null;

        } finally {
            closeResources(conn, pstmt, rs);
        }
    }

    public String serializeResultSet(ResultSet rs) throws SQLException {
        StringBuilder resultBuilder = new StringBuilder();
        ResultSetMetaData meta = rs.getMetaData();
        int columnCount = meta.getColumnCount();
        IntStream.rangeClosed(1, columnCount).forEach(i -> {
            try { resultBuilder.append(meta.getColumnLabel(i)).append("\t"); } catch (SQLException e) {}
        });
        resultBuilder.append("\n");
        while (rs.next()) {
            IntStream.rangeClosed(1, columnCount).forEach(i -> {
                try {
                    String val = rs.getString(i);
                    resultBuilder.append(val == null ? "NULL" : val).append("\t");
                } catch (SQLException e) {}
            });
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
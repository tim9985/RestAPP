package org.example.server;

import org.apache.commons.dbcp2.BasicDataSource;
import java.sql.*;
import java.util.stream.IntStream;

/**
 * DbManager 클래스
 *
 * [목적]
 * - MySQL 데이터베이스와의 연결 및 쿼리 실행을 담당하는 핵심 클래스
 * - Apache Commons DBCP2를 사용한 커넥션 풀링으로 성능 최적화
 * - 모든 서비스 계층(Auth, Menu, Order, Admin, Coupon)에서 사용됨
 *
 * [주요 기능]
 * 1. 연결 관리: getConnection() - 풀에서 연결 가져오기
 * 2. 쿼리 실행: executeQuery() - SELECT, INSERT, UPDATE, DELETE
 * 3. 이미지 처리: executeBlobInsert/Query() - BLOB 데이터 저장/조회
 * 4. 인증: authenticateUser() - 사용자 로그인 검증
 * 5. 메뉴 항목 관리: findOrInsertMenuItem() - MenuItem 조회 또는 삽입
 * 6. 결과 직렬화: serializeResultSet() - ResultSet을 표 형태의 텍스트로 변환
 *
 * [연결 풀링 설정]
 * - minIdle: 5개 (최소 유지 연결 수)
 * - maxIdle: 10개 (최대 유휴 연결 수)
 * - maxOpenPreparedStatements: 100개
 *
 * [DB 정보]
 * - Host: 172.30.82.145:3306
 * - Database: cafeteria_db
 * - User: app_user
 */
public class DbManager {
    // ============================================================
    // DB 연결 정보
    // ============================================================

    /**
     * DB_URL: 데이터베이스 연결 주소
     * - 호스트: 172.30.82.145:3306
     * - DB명: cafeteria_db
     * - 옵션:
     *   - characterEncoding=utf8: 한글 처리
     *   - serverTimezone=UTC: 시간대 설정
     *   - useSSL=false: SSL 미사용
     *   - allowPublicKeyRetrieval=true: 공개 키 인증 허용
     *   - connectTimeout/socketTimeout=30000: 타임아웃 30초
     */
    private static final String DB_URL = "jdbc:mysql://172.30.82.145:3306/cafeteria_db?characterEncoding=utf8&serverTimezone=UTC&useSSL=false&allowPublicKeyRetrieval=true&connectTimeout=30000&socketTimeout=30000";

    /** DB_USER: 데이터베이스 접속 사용자명 */
    private static final String DB_USER = "app_user";

    /** DB_PASS: 데이터베이스 접속 비밀번호 */
    private static final String DB_PASS = "rest";

    /**
     * ds: Apache Commons DBCP2 연결 풀
     * - 모든 DB 연결을 풀에서 관리하여 성능 향상
     * - 연결 재사용으로 연결 생성/종료 오버헤드 감소
     */
    private static BasicDataSource ds = new BasicDataSource();

    /**
     * static 초기화 블록: 서버 시작 시 한 번만 실행
     * - 데이터베이스 연결 풀 설정
     * - 초기화 실패 시 서버 시작 중단 (RuntimeException)
     */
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

    // ============================================================
    // 연결 관리
    // ============================================================

    /**
     * getConnection 메서드: 연결 풀에서 DB 연결 획득
     *
     * [용도]
     * - 트랜잭션 처리가 필요할 때 직접 연결을 가져옴
     * - CSV 업로드처럼 여러 쿼리를 하나의 트랜잭션으로 묶어야 할 때 사용
     *
     * @return Connection 객체 (사용 후 반드시 close() 호출 필요)
     * @throws SQLException DB 연결 실패 시 발생
     */
    public Connection getConnection() throws SQLException {
        return ds.getConnection();
    }

    // ============================================================
    // 단순 쿼리 실행 메서드들
    // ============================================================

    /**
     * executeScalarInt: 단일 정수값을 반환하는 쿼리 실행
     *
     * [용도]
     * - COUNT(*) 쿼리 등 숫자 하나만 반환하는 쿼리에 사용
     * - 예: "SELECT COUNT(*) FROM User WHERE id = 'user1'"
     *
     * @param query 실행할 SQL 쿼리
     * @return 첫 번째 행의 첫 번째 컬럼 정수값, 결과 없으면 -1
     * @throws SQLException DB 오류 시 발생
     */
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

    /**
     * executeInsertAndGetId: INSERT 실행 후 생성된 ID 반환 (트랜잭션용)
     *
     * [용도]
     * - 기존 Connection을 사용하여 INSERT 실행 (트랜잭션 내부에서 사용)
     * - AUTO_INCREMENT 컬럼의 값을 반환받아야 할 때
     *
     * @param conn  기존 Connection 객체 (트랜잭션 관리 중)
     * @param query INSERT 쿼리
     * @return 생성된 레코드의 ID, 실패 시 -1
     * @throws SQLException DB 오류 시 발생
     */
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

    /**
     * executeQuery: UPDATE/DELETE 쿼리 실행 (트랜잭션용)
     *
     * @param conn  기존 Connection 객체
     * @param query SQL 쿼리
     * @throws SQLException DB 오류 시 발생
     */
    public void executeQuery(Connection conn, String query) throws SQLException {
        try (Statement stmt = conn.createStatement()) {
            stmt.executeUpdate(query);
        }
    }

    /**
     * executeUpdate: UPDATE/DELETE 쿼리 실행 (트랜잭션용)
     *
     * @param conn  기존 Connection 객체
     * @param query SQL 쿼리
     * @throws SQLException DB 오류 시 발생
     */
    public void executeUpdate(Connection conn, String query) throws SQLException {
        try (Statement stmt = conn.createStatement()) {
            stmt.executeUpdate(query);
        }
    }

    /**
     * executeQuery: 범용 쿼리 실행 메서드 (가장 많이 사용됨)
     *
     * [동작]
     * - SELECT 쿼리: ResultSet을 표 형태의 텍스트로 변환하여 반환
     * - INSERT/UPDATE/DELETE: 영향받은 행 수를 문자열로 반환
     *
     * [용도]
     * - 서비스 계층에서 대부분의 쿼리 실행 시 사용
     * - 결과를 클라이언트에 바로 전송할 수 있는 형태로 반환
     *
     * @param query SQL 쿼리 (SELECT, INSERT, UPDATE, DELETE)
     * @return SELECT: 표 형태의 텍스트, 그 외: "Query OK. Rows affected: N"
     * @throws SQLException DB 오류 시 발생
     *
     * [예시]
     * String result = executeQuery("SELECT * FROM Menu WHERE menu_id = 1");
     * // 반환: "menu_id\tmenu_name\t...\n1\t김치찌개\t...\n"
     */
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

    /**
     * executeInsertAndGetId: INSERT 실행 후 생성된 ID 반환 (일반용)
     *
     * [용도]
     * - 새 레코드 삽입 후 AUTO_INCREMENT ID를 반환받아야 할 때
     * - 예: 새 메뉴 등록 후 menu_id 획득
     *
     * @param query INSERT 쿼리
     * @return 생성된 레코드의 ID, 실패 시 -1
     * @throws SQLException DB 오류 시 발생
     */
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

    // ============================================================
    // BLOB 데이터 처리 (이미지)
    // ============================================================

    /**
     * executeBlobInsert: 이미지 등 바이너리 데이터를 DB에 저장
     *
     * [용도]
     * - 메뉴 이미지를 MenuImage 테이블에 BLOB으로 저장
     * - PreparedStatement를 사용하여 SQL Injection 방지
     *
     * @param sql      INSERT 쿼리 (예: "INSERT INTO MenuImage ... VALUES (?, ?)")
     * @param menuId   메뉴 ID
     * @param imgData  이미지 바이트 배열
     * @throws SQLException DB 오류 시 발생
     */
    public void executeBlobInsert(String sql, int menuId, byte[] imgData) throws SQLException {
        try (Connection conn = getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setInt(1, menuId);
            pstmt.setBytes(2, imgData);
            pstmt.executeUpdate();
        }
    }

    /**
     * executeBlobQuery: DB에서 바이너리 데이터(BLOB) 조회
     *
     * [용도]
     * - MenuImage 테이블에서 이미지 데이터를 byte[]로 조회
     * - 클라이언트의 이미지 다운로드 요청 처리
     *
     * @param query SELECT 쿼리 (예: "SELECT image_data FROM MenuImage WHERE menu_id = 1")
     * @return 이미지 바이트 배열, 결과 없으면 null
     * @throws SQLException DB 오류 시 발생
     */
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

    // ============================================================
    // 메뉴 구성 항목 관리
    // ============================================================

    /**
     * findOrInsertMenuItem: MenuItem 조회 또는 신규 삽입 (일반용)
     *
     * [용도]
     * - 메뉴 구성 항목(밥, 국, 김치 등)을 MenuItem 테이블에서 찾거나 새로 삽입
     * - 이미 존재하면 기존 ID 반환, 없으면 새로 삽입 후 ID 반환
     *
     * @param itemName 항목명 (예: "밥", "국", "김치")
     * @param category 카테고리 (예: "Default")
     * @return MenuItem의 item_id, 실패 시 -1
     * @throws SQLException DB 오류 시 발생
     */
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

    /**
     * findOrInsertMenuItem: MenuItem 조회 또는 신규 삽입 (트랜잭션용)
     *
     * @param conn     기존 Connection 객체
     * @param itemName 항목명
     * @param category 카테고리
     * @return MenuItem의 item_id
     * @throws SQLException DB 오류 시 발생
     */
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

    /**
     * linkMenuItemToMenu: Menu와 MenuItem 연결 (일반용)
     *
     * [용도]
     * - MenuComposition 테이블에 menu_id와 item_id 매핑 삽입
     * - 한 메뉴가 여러 구성 항목을 가질 수 있음 (N:M 관계)
     *
     * @param menuId     메뉴 ID
     * @param menuItemId 구성 항목 ID
     * @throws SQLException DB 오류 시 발생
     */
    public void linkMenuItemToMenu(int menuId, int menuItemId) throws SQLException {
        try (Connection conn = getConnection();
             PreparedStatement pstmt = conn.prepareStatement("INSERT INTO MenuComposition (menu_id, item_id) VALUES (?, ?)")) {
            pstmt.setInt(1, menuId);
            pstmt.setInt(2, menuItemId);
            pstmt.executeUpdate();
        }
    }

    /**
     * linkMenuItemToMenu: Menu와 MenuItem 연결 (트랜잭션용)
     *
     * @param conn       기존 Connection 객체
     * @param menuId     메뉴 ID
     * @param menuItemId 구성 항목 ID
     * @throws SQLException DB 오류 시 발생
     */
    public void linkMenuItemToMenu(Connection conn, int menuId, int menuItemId) throws SQLException {
        try (PreparedStatement pstmt = conn.prepareStatement("INSERT INTO MenuComposition (menu_id, item_id) VALUES (?, ?)")) {
            pstmt.setInt(1, menuId);
            pstmt.setInt(2, menuItemId);
            pstmt.executeUpdate();
        }
    }

    // ============================================================
    // 인증
    // ============================================================

    /**
     * authenticateUser: 사용자 로그인 인증
     *
     * [동작]
     * 1. User 테이블에서 id로 사용자 검색
     * 2. password 일치 여부 확인
     * 3. 일치하면 user_type 반환, 불일치하면 null 반환
     *
     * [주의]
     * - 현재는 평문 비밀번호 비교 (보안 취약)
     * - 실무에서는 해시(bcrypt 등) 사용 필요
     *
     * @param id  사용자 ID
     * @param pwd 비밀번호
     * @return 사용자 타입 (STUDENT, FACULTY, ADMIN), 인증 실패 시 null
     * @throws SQLException DB 오류 시 발생
     */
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

    // ============================================================
    // 결과 직렬화
    // ============================================================

    /**
     * serializeResultSet: ResultSet을 표 형태의 텍스트로 변환
     *
     * [형식]
     * - 첫 줄: 컬럼명 (탭으로 구분)
     * - 이후: 각 행의 데이터 (탭으로 구분)
     *
     * [용도]
     * - DB 조회 결과를 클라이언트에 전송할 수 있는 형태로 변환
     * - 클라이언트는 이를 파싱하여 화면에 출력
     *
     * @param rs ResultSet 객체
     * @return 표 형태의 텍스트 (컬럼명\n행1\n행2\n...)
     * @throws SQLException DB 오류 시 발생
     *
     * [예시]
     * menu_id    menu_name    price
     * 1          김치찌개     6000
     * 2          된장찌개     6000
     */
    public String serializeResultSet(ResultSet rs) throws SQLException {
        StringBuilder resultBuilder = new StringBuilder();
        ResultSetMetaData meta = rs.getMetaData();
        int columnCount = meta.getColumnCount();

        // 컬럼명 출력
        for (int i = 1; i <= columnCount; i++) {
            resultBuilder.append(meta.getColumnLabel(i)).append("\t");
        }
        resultBuilder.append("\n");

        // 데이터 행 출력
        while (rs.next()) {
            for (int i = 1; i <= columnCount; i++) {
                String val = rs.getString(i);
                resultBuilder.append(val == null ? "NULL" : val).append("\t");
            }
            resultBuilder.append("\n");
        }
        return resultBuilder.toString();
    }

    /**
     * closeResources: DB 리소스 정리 (현재 미사용)
     *
     * [참고]
     * - try-with-resources 사용으로 자동 정리되므로 현재는 거의 사용하지 않음
     *
     * @param conn Connection
     * @param stmt Statement
     * @param rs   ResultSet
     */
    private void closeResources(Connection conn, Statement stmt, ResultSet rs) {
        try {
            if (rs != null) rs.close();
            if (stmt != null) stmt.close();
            if (conn != null) conn.close();
        } catch (SQLException e) {}
    }
}

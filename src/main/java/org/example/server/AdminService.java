package org.example.server;

import java.io.*;
import java.sql.SQLException;

public class AdminService {
    private final DbManager dbManager;
    private static final String ADMIN_MENU_GUIDE = """
            === 관리자 메뉴 ===
            1. 메뉴 관리 (등록/수정/삭제)
            2. 가격 관리 (조회/수정)
            3. 주문/매출 보고서
            4. CSV 일괄 업로드
            """;

    public AdminService(DbManager dbManager) {
        this.dbManager = dbManager;
    }

    public String getAdminGuide() { return ADMIN_MENU_GUIDE; }

    public String handleMenuUpdate(String data) {
        try {
            String[] parts = data.split("\\|", -1);
            String action = parts[0].toUpperCase();

            switch (action) {
                case "ADD":
                    if (parts.length < 9) return "Error: 데이터 부족 (학기 정보 등 확인)";
                    String rId = parts[1], time = parts[2], date = parts[3], mName = parts[4];
                    String baseP = parts[5], stuP = parts[6], facP = parts[7], semester = parts[8];

                    int menuId = dbManager.executeInsertAndGetId(String.format(
                            "INSERT INTO Menu (menu_name, created_at) VALUES ('%s', NOW())", mName));
                    if (menuId == -1) return "Error: 메뉴 생성 실패";

                    dbManager.executeQuery(String.format(
                            "INSERT INTO Price (restaurant_id, menu_id, base_price, student_price, professor_price, valid_from, semester) " +
                            "VALUES (%s, %d, %s, %s, %s, CURDATE(), '%s')", rId, menuId, baseP, stuP, facP, semester));
                    dbManager.executeQuery(String.format(
                            "INSERT INTO MenuSchedule (restaurant_id, menu_id, serving_date, meal_time, is_available) " +
                            "VALUES (%s, %d, '%s', '%s', 1)", rId, menuId, date, time));

                    return "SUCCESS: 메뉴 등록 완료 ID:" + menuId;

                case "UPDATE":
                    // UPDATE|메뉴ID|식당ID|시간대|날짜|메뉴명|기본가|학생가|교직원가|학기
                    if (parts.length < 10) return "Error: 수정 데이터 부족 (10개 필요, " + parts.length + "개 받음)";
                    String updMenuId = parts[1], updRestId = parts[2], updTime = parts[3], updDate = parts[4];
                    String updName = parts[5], updBaseP = parts[6], updStuP = parts[7], updFacP = parts[8], updSemester = parts[9];

                    // 1. Menu 테이블 업데이트
                    dbManager.executeQuery(String.format(
                            "UPDATE Menu SET menu_name = '%s' WHERE menu_id = %s", updName, updMenuId));

                    // 2. Price 테이블 업데이트
                    dbManager.executeQuery(String.format(
                            "UPDATE Price SET restaurant_id = %s, base_price = %s, student_price = %s, professor_price = %s, semester = '%s' " +
                            "WHERE menu_id = %s", updRestId, updBaseP, updStuP, updFacP, updSemester, updMenuId));

                    // 3. MenuSchedule 테이블 업데이트
                    dbManager.executeQuery(String.format(
                            "UPDATE MenuSchedule SET restaurant_id = %s, serving_date = '%s', meal_time = '%s' " +
                            "WHERE menu_id = %s", updRestId, updDate, updTime, updMenuId));

                    return "SUCCESS: 메뉴 수정 완료 ID:" + updMenuId;

                case "UPLOAD":
                    // CSV 업로드: UPLOAD|식당ID|CSV데이터
                    if (parts.length < 3) return "Error: CSV 데이터 부족";
                    return handleCsvUpload(parts[1], parts[2]);

                case "GET_CSV":
                    // CSV 다운로드: GET_CSV|식당ID
                    if (parts.length < 2) return "Error: 식당 ID 필요";
                    return handleCsvDownload(parts[1]);

                case "LIST":
                    return dbManager.executeQuery("SELECT * FROM Menu ORDER BY created_at DESC LIMIT 20");

                case "DELETE":
                    if (parts.length < 2) return "Error: 삭제할 메뉴 ID 필요";
                    String delId = parts[1];
                    dbManager.executeQuery("DELETE FROM MenuImage WHERE menu_id=" + delId);
                    dbManager.executeQuery("DELETE FROM Price WHERE menu_id=" + delId);
                    dbManager.executeQuery("DELETE FROM MenuSchedule WHERE menu_id=" + delId);
                    dbManager.executeQuery("DELETE FROM MenuComposition WHERE menu_id=" + delId);
                    dbManager.executeQuery("DELETE FROM Menu WHERE menu_id=" + delId);
                    return "SUCCESS: 삭제 완료";

                default:
                    return "Error: 알 수 없는 명령 (" + action + ")";
            }
        } catch (SQLException e) {
            return "Error: DB 오류 " + e.getMessage();
        }
    }

    // CSV 업로드: 시간,날짜,메뉴명,기본가,학생가,교직원가,학기
    // 여러 줄은 세미콜론(;) 또는 줄바꿈(\n)으로 구분
    private String handleCsvUpload(String restId, String csvData) throws SQLException {
        // 줄바꿈을 세미콜론으로 변환하여 통합 처리
        String normalizedData = csvData.replace("\r\n", ";").replace("\n", ";");
        String[] rows = normalizedData.split(";");
        int successCount = 0;
        StringBuilder errors = new StringBuilder();

        for (String row : rows) {
            String trimmedRow = row.trim();

            // 빈 줄 건너뛰기
            if (trimmedRow.isEmpty()) continue;

            // 헤더 줄 건너뛰기 (시간,날짜 또는 time,date로 시작하면)
            if (trimmedRow.toLowerCase().startsWith("시간") || trimmedRow.toLowerCase().startsWith("time")) {
                continue;
            }

            String[] cols = trimmedRow.split(",");
            if (cols.length < 7) {
                errors.append("데이터 부족: ").append(trimmedRow).append("\n");
                continue;
            }
            try {
                String time = cols[0].trim();
                String date = cols[1].trim();
                String menuName = cols[2].trim();
                // 소수점 제거 (5000.00 -> 5000)
                String basePrice = cols[3].trim().split("\\.")[0];
                String studentPrice = cols[4].trim().split("\\.")[0];
                String profPrice = cols[5].trim().split("\\.")[0];
                String semester = cols[6].trim();

                int menuId = dbManager.executeInsertAndGetId(
                        String.format("INSERT INTO Menu (menu_name, created_at) VALUES ('%s', NOW())", menuName));
                if (menuId == -1) {
                    errors.append("메뉴 생성 실패: ").append(menuName).append("\n");
                    continue;
                }

                dbManager.executeQuery(String.format(
                        "INSERT INTO Price (restaurant_id, menu_id, base_price, student_price, professor_price, valid_from, semester) " +
                        "VALUES (%s, %d, %s, %s, %s, CURDATE(), '%s')",
                        restId, menuId, basePrice, studentPrice, profPrice, semester));

                dbManager.executeQuery(String.format(
                        "INSERT INTO MenuSchedule (restaurant_id, menu_id, serving_date, meal_time, is_available) " +
                        "VALUES (%s, %d, '%s', '%s', 1)",
                        restId, menuId, date, time));

                successCount++;
            } catch (Exception e) {
                errors.append("오류: ").append(row).append(" - ").append(e.getMessage()).append("\n");
            }
        }
        String result = "CSV 업로드 완료: " + successCount + "건 성공";
        if (errors.length() > 0) {
            result += "\n[오류]\n" + errors;
        }
        return result;
    }

    // CSV 다운로드
    private String handleCsvDownload(String restId) throws SQLException {
        String query = String.format(
                "SELECT ms.meal_time, ms.serving_date, m.menu_name, " +
                "p.base_price, p.student_price, p.professor_price, COALESCE(p.semester,'') " +
                "FROM MenuSchedule ms " +
                "JOIN Menu m ON ms.menu_id = m.menu_id " +
                "JOIN Price p ON m.menu_id = p.menu_id AND ms.restaurant_id = p.restaurant_id " +
                "WHERE ms.restaurant_id = %s " +
                "ORDER BY ms.serving_date DESC LIMIT 50", restId);

        String result = dbManager.executeQuery(query);
        if (result == null || result.trim().isEmpty()) {
            return "안내: 해당 식당 메뉴 없음";
        }

        StringBuilder csv = new StringBuilder("시간,날짜,메뉴명,기본가,학생가,교직원가,학기\n");
        String[] lines = result.split("\n");
        for (int i = 1; i < lines.length; i++) {
            String line = lines[i].trim();
            if (!line.isEmpty()) {
                csv.append(line.replace("\t", ",")).append("\n");
            }
        }
        return "[CSV]\n" + csv;
    }

    public String handleImageUpload(byte[] data) {
        try (DataInputStream dis = new DataInputStream(new ByteArrayInputStream(data))) {
            int menuId = dis.readInt();
            byte[] imgData = new byte[data.length - 4];
            dis.readFully(imgData);

            String fileName = "menu_" + menuId + ".jpg";
            File file = new File(fileName);
            try (FileOutputStream fos = new FileOutputStream(file)) {
                fos.write(imgData);
            }

            dbManager.executeQuery(String.format(
                    "INSERT INTO MenuImage (menu_id, image_path, uploaded_at) VALUES (%d, '%s', NOW())",
                    menuId, file.getAbsolutePath().replace("\\", "\\\\")));
            return "SUCCESS: 이미지 업로드";
        } catch (Exception e) {
            return "Error: " + e.getMessage();
        }
    }

    public String handleReport(String data) {
        try {
            String type = data.trim().toUpperCase();

            switch (type) {
                case "ALL_ORDERS":
                    // 전체 주문 내역 조회
                    return "[전체 주문 내역]\n" + dbManager.executeQuery(
                        "SELECT o.order_id, o.user_id, u.name, o.order_time, o.total_amount, o.order_status " +
                        "FROM `Order` o JOIN User u ON o.user_id = u.user_id " +
                        "ORDER BY o.order_time DESC LIMIT 50");

                case "ALL_PAYMENTS":
                    // 전체 결제 내역 조회
                    return "[전체 결제 내역]\n" + dbManager.executeQuery(
                        "SELECT p.payment_id, p.order_id, o.user_id, u.name, p.payment_method, p.payment_amount, p.payment_status, p.payment_time " +
                        "FROM Payment p JOIN `Order` o ON p.order_id = o.order_id JOIN User u ON o.user_id = u.user_id " +
                        "ORDER BY p.payment_time DESC LIMIT 50");

                case "SALES_BY_RESTAURANT":
                    // 식당별 매출 현황
                    return "[식당별 매출 현황]\n" + dbManager.executeQuery(
                        "SELECT r.restaurant_name, COUNT(DISTINCT o.order_id) as 주문수, SUM(p.payment_amount) as 총매출 " +
                        "FROM Payment p " +
                        "JOIN `Order` o ON p.order_id = o.order_id " +
                        "JOIN OrderItem oi ON o.order_id = oi.order_id " +
                        "JOIN MenuSchedule ms ON oi.schedule_id = ms.schedule_id " +
                        "JOIN Restaurant r ON ms.restaurant_id = r.restaurant_id " +
                        "WHERE p.payment_status = 'completed' " +
                        "GROUP BY r.restaurant_id, r.restaurant_name");

                case "USERS_BY_RESTAURANT":
                    // 식당별 이용자 통계
                    return "[식당별 이용자 통계]\n" + dbManager.executeQuery(
                        "SELECT r.restaurant_name, COUNT(DISTINCT o.user_id) as 이용자수, COUNT(o.order_id) as 주문수 " +
                        "FROM `Order` o " +
                        "JOIN OrderItem oi ON o.order_id = oi.order_id " +
                        "JOIN MenuSchedule ms ON oi.schedule_id = ms.schedule_id " +
                        "JOIN Restaurant r ON ms.restaurant_id = r.restaurant_id " +
                        "GROUP BY r.restaurant_id, r.restaurant_name");

                case "SALES":
                    return dbManager.executeQuery("SELECT * FROM `Order` WHERE order_status='completed' LIMIT 20");

                case "ORDER":
                    return dbManager.executeQuery("SELECT * FROM `Order` ORDER BY order_time DESC LIMIT 20");

                default:
                    return "Error: 알 수 없는 통계 타입 (" + type + ")";
            }
        } catch (SQLException e) {
            return "Error: " + e.getMessage();
        }
    }
}


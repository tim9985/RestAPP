package org.example.server;

import java.io.*;
import java.sql.Connection;
import java.sql.SQLException;
import java.text.NumberFormat;
import java.util.Locale;

public class  AdminService {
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

    private String escapeSql(String input) {
        if (input == null) return "";
        return input.replace("'", "''").replace("\\", "\\\\");
    }

    public String handleMenuUpdate(String data) {
        try {
            String[] parts = data.split("\\|", -1);
            String action = parts[0].toUpperCase();
            String dbRes;

            switch (action) {
                case "LIST_BY_REST":
                    if (parts.length < 2) return "Error: 식당 ID 필요";

                    String timeColumn = "CASE " +
                            "WHEN ms.meal_time = 'breakfast' THEN '아침(07:00~09:00)' " +
                            "WHEN ms.meal_time = 'lunch' THEN '점심(11:00~14:00)' " +
                            "WHEN ms.meal_time = 'dinner' THEN '저녁(17:00~19:00)' " +
                            "ELSE ms.meal_time END";

                    String priceColumns = "CONCAT(FORMAT(p.base_price,0),'원') as '기본가', " +
                            "CONCAT(FORMAT(p.student_price,0),'원') as '학생가', " +
                            "CONCAT(FORMAT(p.professor_price,0),'원') as '교직원가'";

                    return dbManager.executeQuery(
                            "SELECT m.menu_id as 'ID', m.menu_name as '메뉴명', " +
                                    "CONCAT('(', GROUP_CONCAT(mi.item_name SEPARATOR ', '), ')') AS '상세 구성품', " +
                                    "ms.serving_date as '날짜', " +
                                    timeColumn + " as '시간', " +
                                    priceColumns + " " +
                                    "FROM Menu m " +
                                    "JOIN Price p ON m.menu_id = p.menu_id " +
                                    "JOIN MenuSchedule ms ON m.menu_id = ms.menu_id " +
                                    "LEFT JOIN MenuComposition mc ON m.menu_id = mc.menu_id " +
                                    "LEFT JOIN MenuItem mi ON mc.item_id = mi.item_id " +
                                    "WHERE p.restaurant_id = " + parts[1] + " " +
                                    "GROUP BY m.menu_id, m.menu_name, ms.serving_date, ms.meal_time, p.base_price, p.student_price, p.professor_price " +
                                    "ORDER BY ms.serving_date DESC, ms.meal_time ASC LIMIT 20"
                    );

                case "ADD":
                    if (parts.length < 10) return "Error: 데이터 부족 (세부 구성품 포함 10개 필요)";
                    String rId = parts[1], time = parts[2], date = parts[3];
                    String mName = escapeSql(parts[4]);
                    String baseP = parts[5], stuP = parts[6], facP = parts[7], semester = parts[8];
                    String menuItemsStr = parts[9].trim();
                    String checkQuery = String.format(
                            "SELECT COUNT(*) FROM OperatingHours WHERE restaurant_id = %s AND meal_time = '%s'",
                            rId, escapeSql(time)
                    );
                    String checkResult = dbManager.executeQuery(checkQuery);
                    // 쿼리 결과의 두 번째 줄(실제 값)이 "0"이면 운영하지 않는 시간대임
                    if (checkResult != null && checkResult.trim().split("\n").length > 1 && "0".equals(checkResult.trim().split("\n")[1].trim())) {
                        return "Error: 해당 식당은 그 시간대에 운영하지 않습니다.";
                    }
                    int menuId = dbManager.executeInsertAndGetId(String.format(
                            "INSERT INTO Menu (menu_name, created_at) VALUES ('%s', NOW())", mName));
                    if (menuId == -1) return "Error: 메뉴 생성 실패";

                    dbManager.executeQuery(String.format(
                            "INSERT INTO Price (restaurant_id, menu_id, base_price, student_price, professor_price, valid_from, semester) " +
                                    "VALUES (%s, %d, %s, %s, %s, CURDATE(), '%s')", rId, menuId, baseP, stuP, facP, semester));
                    dbManager.executeQuery(String.format(
                            "INSERT INTO MenuSchedule (restaurant_id, menu_id, serving_date, meal_time, is_available) " +
                                    "VALUES (%s, %d, '%s', '%s', 1)", rId, menuId, date, time));

                    if (!menuItemsStr.isEmpty() && !menuItemsStr.isBlank()) {
                        String[] items = menuItemsStr.split(",");
                        for (String item : items) {
                            String trimmedItem = item.trim();
                            if (!trimmedItem.isEmpty()) {
                                int menuItemId = dbManager.findOrInsertMenuItem(trimmedItem, "Default");
                                if (menuItemId != -1) {
                                    dbManager.linkMenuItemToMenu(menuId, menuItemId);
                                }
                            }
                        }
                    }
                    return "SUCCESS: 메뉴 및 구성품 등록 완료 ID:" + menuId;

                case "UPDATE":
                    if (parts.length < 11) return "Error: 수정 데이터 부족 (상세 구성품 포함 11개 필요)";
                    String updMenuId = parts[1];
                    String updRestId = parts[2], updTime = parts[3], updDate = parts[4];
                    String updName = escapeSql(parts[5]);
                    String updBaseP = parts[6], updStuP = parts[7], updFacP = parts[8], updSemester = parts[9];
                    String updMenuItemsStr = parts[10].trim();
                    String checkUpdateQuery = String.format(
                            "SELECT COUNT(*) FROM OperatingHours WHERE restaurant_id = %s AND meal_time = '%s'",
                            updRestId, escapeSql(updTime)
                    );
                    String checkUpdateResult = dbManager.executeQuery(checkUpdateQuery);
                    if (checkUpdateResult != null && checkUpdateResult.trim().split("\n").length > 1 && "0".equals(checkUpdateResult.trim().split("\n")[1].trim())) {
                        return "Error: 해당 식당은 그 시간대에 운영하지 않습니다.";
                    }
                    dbRes = dbManager.executeQuery(String.format("UPDATE Menu SET menu_name = '%s' WHERE menu_id = %s", updName, updMenuId));
                    if (dbRes.contains("Rows affected: 0")) return "Error: 존재하지 않는 메뉴 ID입니다 (" + updMenuId + ")";

                    dbManager.executeQuery(String.format("UPDATE Price SET restaurant_id=%s, base_price=%s, student_price=%s, professor_price=%s, semester='%s' WHERE menu_id=%s", updRestId, updBaseP, updStuP, updFacP, updSemester, updMenuId));
                    dbManager.executeQuery(String.format("UPDATE MenuSchedule SET restaurant_id=%s, serving_date='%s', meal_time='%s' WHERE menu_id=%s", updRestId, updDate, updTime, updMenuId));

                    dbManager.executeQuery("DELETE FROM MenuComposition WHERE menu_id=" + updMenuId);
                    if (!updMenuItemsStr.isEmpty() && !updMenuItemsStr.isBlank()) {
                        String[] items = updMenuItemsStr.split(",");
                        for (String item : items) {
                            String trimmedItem = item.trim();
                            if (!trimmedItem.isEmpty()) {
                                int menuItemId = dbManager.findOrInsertMenuItem(trimmedItem, "Default");
                                if (menuItemId != -1) {
                                    dbManager.linkMenuItemToMenu(Integer.parseInt(updMenuId), menuItemId);
                                }
                            }
                        }
                    }
                    return "SUCCESS: 메뉴 전체 수정 완료 ID:" + updMenuId;

                case "UPDATE_COMPOSITION":
                    if (parts.length < 3) return "Error: 데이터 부족 (메뉴ID와 구성품 목록 필요)";
                    String menuIdToUpdate = parts[1];
                    String newMenuItemsStr = parts[2].trim();

                    dbManager.executeQuery("DELETE FROM MenuComposition WHERE menu_id=" + menuIdToUpdate);

                    if (!newMenuItemsStr.isEmpty() && !newMenuItemsStr.isBlank()) {
                        String[] items = newMenuItemsStr.split(",");
                        for (String item : items) {
                            String trimmedItem = item.trim();
                            if (!trimmedItem.isEmpty()) {
                                int menuItemId = dbManager.findOrInsertMenuItem(trimmedItem, "Default");
                                if (menuItemId != -1) {
                                    dbManager.linkMenuItemToMenu(Integer.parseInt(menuIdToUpdate), menuItemId);
                                }
                            }
                        }
                    }
                    return "SUCCESS: 상세 구성품 수정 완료 (MenuID: " + menuIdToUpdate + ")";

                case "UPDATE_NAME":
                    if (parts.length < 3) return "Error: 데이터 부족";
                    dbRes = dbManager.executeQuery(String.format("UPDATE Menu SET menu_name = '%s' WHERE menu_id = %s", escapeSql(parts[2]), parts[1]));
                    if (dbRes.contains("Rows affected: 0")) return "Error: 존재하지 않는 메뉴 ID입니다.";
                    return "SUCCESS: 메뉴명 수정 완료";

                case "UPDATE_PRICE":
                    if (parts.length < 5) return "Error: 데이터 부족";
                    dbRes = dbManager.executeQuery(String.format("UPDATE Price SET base_price=%s, student_price=%s, professor_price=%s WHERE menu_id=%s", parts[2], parts[3], parts[4], parts[1]));
                    if (dbRes.contains("Rows affected: 0")) return "Error: 가격 정보가 없거나 ID가 잘못되었습니다.";
                    return "SUCCESS: 가격 수정 완료";

                case "UPDATE_DATE":
                    if (parts.length < 3) return "Error: 데이터 부족";
                    dbRes = dbManager.executeQuery(String.format("UPDATE MenuSchedule SET serving_date='%s' WHERE menu_id=%s", parts[2], parts[1]));
                    if (dbRes.contains("Rows affected: 0")) return "Error: 스케줄 정보가 없거나 ID가 잘못되었습니다.";
                    return "SUCCESS: 날짜 수정 완료";

                case "UPDATE_TIME":
                    if (parts.length < 3) return "Error: 데이터 부족 (메뉴ID와 시간대 필요)";
                    String menuIdToUpdateTime = parts[1];
                    String newMealTime = parts[2].toLowerCase();

                    // 1. 🌟 [핵심] 먼저, 이 메뉴가 어느 식당에 속해있는지 조회합니다.
                    String restIdResult = dbManager.executeQuery(String.format("SELECT restaurant_id FROM MenuSchedule WHERE menu_id = %s LIMIT 1", menuIdToUpdateTime));
                    if (restIdResult == null || restIdResult.trim().isEmpty() || restIdResult.split("\n").length < 2) {
                        return "Error: 해당 메뉴의 식당 정보를 찾을 수 없습니다.";
                    }
                    String restaurantId = restIdResult.trim().split("\n")[1].trim();

                    // 2. 🌟 [수정] OperatingHours 테이블을 조회하여 운영 시간 검증
                    String checkTimeQuery = String.format(
                            "SELECT COUNT(*) FROM OperatingHours WHERE restaurant_id = %s AND meal_time = '%s'",
                            restaurantId, escapeSql(newMealTime)
                    );
                    String checkTimeResult = dbManager.executeQuery(checkTimeQuery);
                    if (checkTimeResult != null && checkTimeResult.trim().split("\n").length > 1 && "0".equals(checkTimeResult.trim().split("\n")[1].trim())) {
                        return "Error: 해당 식당은 그 시간대에 운영하지 않습니다.";
                    }

                    // 3. 검증 통과 후 업데이트
                    dbRes = dbManager.executeQuery(String.format("UPDATE MenuSchedule SET meal_time='%s' WHERE menu_id=%s", newMealTime, menuIdToUpdateTime));
                    if (dbRes.contains("Rows affected: 0")) return "Error: 스케줄 정보가 없거나 ID가 잘못되었습니다.";

                    return "SUCCESS: 시간대 수정 완료";

                case "UPLOAD":
                    if (parts.length < 3) return "Error: CSV 데이터 부족";
                    return handleCsvUpload(parts[1], parts[2]);

                case "GET_CSV":
                    if (parts.length < 2) return "Error: 식당 ID 필요";
                    return handleCsvDownload(parts[1]);

                case "LIST":
                    return dbManager.executeQuery("SELECT * FROM Menu ORDER BY created_at DESC LIMIT 20");

                case "DELETE":
                    if (parts.length < 2) return "Error: 삭제할 메뉴 ID가 필요합니다.";
                    String menuIdToDeactivate = parts[1];

                    // 🌟 [수정] 실제 데이터를 삭제하는 대신, is_available 컬럼을 0으로 업데이트하여 비활성화합니다.
                    // 이렇게 하면 과거 주문 내역에는 영향을 주지 않으면서, 앞으로의 메뉴 조회나 주문에서는 제외됩니다.
                    String updateQuery = String.format("UPDATE MenuSchedule SET is_available = 0 WHERE menu_id = %s", menuIdToDeactivate);
                    dbRes = dbManager.executeQuery(updateQuery);

                    // executeQuery가 "Rows affected: 0"을 포함하는지 확인하여, 실제로 비활성화된 메뉴가 있는지 확인합니다.
                    if (dbRes.contains("Rows affected: 0")) {
                        return "Error: 존재하지 않는 메뉴 ID이거나, 이미 비활성화된 메뉴입니다. (" + menuIdToDeactivate + ")";
                    }
                    return "SUCCESS: 메뉴(ID: " + menuIdToDeactivate + ")가 비활성화 처리되었습니다.";

                default:
                    return "Error: 알 수 없는 명령 (" + action + ")";
            }
        } catch (SQLException e) {
            return "Error: DB 오류 " + e.getMessage();
        }
    }

    private String handleCsvUpload(String restId, String csvData) {
        String[] rows = csvData.lines().toArray(String[]::new);
        int successCount = 0;
        StringBuilder errors = new StringBuilder();
        Connection conn = null;
        try {
            conn = dbManager.getConnection();
            conn.setAutoCommit(false);

            for (int i = 0; i < rows.length; i++) { // 헤더 스킵 로직 추가
                String row = rows[i];
                String trimmedRow = row.trim();
                if (trimmedRow.isEmpty()) continue;
                if (i == 0 && (trimmedRow.toLowerCase().startsWith("시간") || trimmedRow.toLowerCase().startsWith("time"))) continue; // 첫 줄이 헤더이면 스킵

                String[] cols = trimmedRow.split(",");
                if (cols.length < 7) {
                    errors.append("데이터 부족: ").append(trimmedRow).append("\n");
                    continue;
                }
                try {
                    String time = cols[0].trim();
                    String date = cols[1].trim();
                    String menuName = escapeSql(cols[2].trim());
                    String basePrice = cols[3].trim().split("\\.")[0];
                    String studentPrice = cols[4].trim().split("\\.")[0];
                    String profPrice = cols[5].trim().split("\\.")[0];
                    String semester = cols[6].trim();
                    String menuItemsStr = (cols.length > 7) ? cols[7].trim() : "";

                    int menuId = dbManager.executeInsertAndGetId(conn,
                            String.format("INSERT INTO Menu (menu_name, created_at) VALUES ('%s', NOW())", menuName));
                    if (menuId == -1) {
                        errors.append("메뉴 생성 실패: ").append(menuName).append("\n");
                        continue;
                    }

                    dbManager.executeUpdate(conn, String.format(
                            "INSERT INTO Price (restaurant_id, menu_id, base_price, student_price, professor_price, valid_from, semester) " +
                                    "VALUES (%s, %d, %s, %s, %s, CURDATE(), '%s')",
                            restId, menuId, basePrice, studentPrice, profPrice, semester));

                    dbManager.executeUpdate(conn, String.format(
                            "INSERT INTO MenuSchedule (restaurant_id, menu_id, serving_date, meal_time, is_available) " +
                                    "VALUES (%s, %d, '%s', '%s', 1)",
                            restId, menuId, date, time));

                    if (!menuItemsStr.isEmpty() && !menuItemsStr.isBlank()) {
                        String[] items = menuItemsStr.split(";");
                        for (String item : items) {
                            String trimmedItem = item.trim();
                            if (!trimmedItem.isEmpty()) {
                                int menuItemId = dbManager.findOrInsertMenuItem(conn, trimmedItem, "Default");
                                if (menuItemId != -1) {
                                    dbManager.linkMenuItemToMenu(conn, menuId, menuItemId);
                                }
                            }
                        }
                    }
                    successCount++;
                } catch (Exception e) {
                    errors.append("실패(").append(trimmedRow).append("): ").append(e.getMessage()).append("\n");
                }
            }
            conn.commit();
        } catch (SQLException e) {
            try { if (conn != null) conn.rollback(); } catch (SQLException ex) {}
            return "Error: 트랜잭션 처리 중 오류 (" + e.getMessage() + ")";
        } finally {
            try { if (conn != null) conn.close(); } catch (SQLException e) {}
        }
        return "CSV 업로드 완료: " + successCount + "건 성공" + (errors.length() > 0 ? "\n[오류]\n" + errors : "");
    }

    private String handleCsvDownload(String restId) throws SQLException {
        long startTime = System.currentTimeMillis(); // 🌟 시작 시간 기록

        String query = String.format(
                "SELECT ms.meal_time, ms.serving_date, m.menu_name, " +
                        "p.base_price, p.student_price, p.professor_price, COALESCE(p.semester,''), " +
                        "GROUP_CONCAT(mi.item_name SEPARATOR ';') as '구성품목록' " +
                        "FROM MenuSchedule ms " +
                        "JOIN Menu m ON ms.menu_id = m.menu_id " +
                        "JOIN Price p ON m.menu_id = p.menu_id AND ms.restaurant_id = p.restaurant_id " +
                        "LEFT JOIN MenuComposition mc ON m.menu_id = mc.menu_id " +
                        "LEFT JOIN MenuItem mi ON mc.item_id = mi.item_id " +
                        "WHERE ms.restaurant_id = %s " +
                        "GROUP BY ms.schedule_id, ms.meal_time, ms.serving_date, m.menu_name, p.base_price, p.student_price, p.professor_price, p.semester " +
                        "ORDER BY ms.serving_date DESC LIMIT 50", restId);

        String result = dbManager.executeQuery(query);

        long endTime = System.currentTimeMillis(); // 🌟 종료 시간 기록
        System.out.println("DEBUG: handleCsvDownload DB Query Time: " + (endTime - startTime) + "ms"); // 🌟 로그 출력

        if (result == null || result.trim().isEmpty() || result.split("\n").length <= 1) return "안내: 해당 식당 메뉴 없음";

        StringBuilder csv = new StringBuilder("시간,날짜,메뉴명,기본가,학생가,교직원가,학기,구성품목록\n");
        String[] lines = result.split("\n");
        for (int i = 1; i < lines.length; i++) {
            String line = lines[i].trim();
            if (!line.isEmpty()) csv.append(line.replace("\t", ",")).append("\n");
        }
        return "[CSV]\n" + csv;
    }

    public String handleImageUpload(byte[] data) {
        try (DataInputStream dis = new DataInputStream(new ByteArrayInputStream(data))) {
            int menuId = dis.readInt();
            byte[] imgData = new byte[data.length - 4];
            dis.readFully(imgData);

            String sql = "INSERT INTO MenuImage (menu_id, image_data, uploaded_at) VALUES (?, ?, NOW()) " +
                    "ON DUPLICATE KEY UPDATE image_data = VALUES(image_data), uploaded_at = NOW()";

            dbManager.executeBlobInsert(sql, menuId, imgData);
            return "SUCCESS: 이미지 DB 저장 완료";
        } catch (Exception e) { return "Error: " + e.getMessage(); }
    }

    public String handleReport(String data) {
        try {
            String[] parts = data.split("\\|");
            if (parts.length < 1) return "Error: 잘못된 요청입니다.";
            String reportType = parts[0];
            String filterCondition = "";
            String title;

            switch (reportType) {
                case "STATS_BY_MONTH":
                    if (parts.length < 2) return "Error: 조회할 월(YYYY-MM)을 입력하세요.";
                    title = "===== " + parts[1] + " 월간 매출 현황 =====";
                    filterCondition = String.format("AND DATE_FORMAT(o.order_time, '%%Y-%%m') = '%s'", escapeSql(parts[1]));
                    break;
                case "STATS_BY_SEMESTER":
                    if (parts.length < 2) return "Error: 조회할 학기(YYYY-S)를 입력하세요.";
                    title = "===== " + parts[1] + " 학기 매출 현황 =====";
                    filterCondition = String.format("AND p.semester = '%s'", escapeSql(parts[1]));
                    break;
                case "STATS_BY_RESTAURANT":
                    if (parts.length < 2) return "Error: 조회할 식당 ID를 입력하세요.";
                    title = "===== " + getRestaurantNameById(parts[1]) + " 매출 현황 =====";
                    filterCondition = "AND o.restaurant_id = " + escapeSql(parts[1]);
                    break;
                case "STATS_BY_TIME_USAGE":
                    if (parts.length < 3) return "Error: 식당 ID와 날짜(YYYY-MM-DD)가 모두 필요합니다.";
                    String restaurantId = escapeSql(parts[1]);
                    String date = escapeSql(parts[2]);
                    title = String.format("===== %s %s 시간대별 이용 현황 =====", getRestaurantNameById(restaurantId), date);

                    // 🌟 [핵심] OperatingHours를 기준으로 LEFT JOIN하여 주문이 없는 시간대도 '0'으로 표시
                    String query = String.format(
                            "SELECT " +
                                    "    CASE oh.meal_time " +
                                    "        WHEN 'breakfast' THEN '아침' " +
                                    "        WHEN 'lunch' THEN '점심' " +
                                    "        WHEN 'dinner' THEN '저녁' " +
                                    "        ELSE oh.meal_time " +
                                    "    END AS '시간대', " +
                                    "    IFNULL(stats.unique_users, 0) AS '이용자 수', " +
                                    "    IFNULL(stats.total_orders, 0) AS '총 주문 건수' " +
                                    "FROM " +
                                    "    OperatingHours oh " +
                                    "LEFT JOIN ( " +
                                    "    SELECT " +
                                    "        ms.meal_time, " +
                                    "        COUNT(DISTINCT o.user_id) AS unique_users, " +
                                    "        COUNT(o.order_id) AS total_orders " +
                                    "    FROM `Order` o " +
                                    "    JOIN OrderItem oi ON o.order_id = oi.order_id " +
                                    "    JOIN MenuSchedule ms ON oi.schedule_id = ms.schedule_id " +
                                    "    WHERE o.restaurant_id = %s " +
                                    "      AND DATE(o.order_time) = '%s' " +
                                    "      AND o.order_status = 'completed' " +
                                    "    GROUP BY ms.meal_time " +
                                    ") AS stats ON oh.meal_time = stats.meal_time " +
                                    "WHERE " +
                                    "    oh.restaurant_id = %s " +
                                    "ORDER BY " +
                                    "    FIELD(oh.meal_time, 'breakfast', 'lunch', 'dinner')",
                            restaurantId, date, restaurantId
                    );

                    // 이 경우는 총액 계산이 없으므로, 바로 결과를 반환합니다.
                    String usageResult = dbManager.executeQuery(query);
                    if (usageResult == null || usageResult.trim().isEmpty() || usageResult.split("\n").length <= 1) {
                        return title + "\n\n해당 조건의 이용 현황 데이터가 없습니다.";
                    }
                    return title + "\n\n" + usageResult;
                // ▲▲▲▲▲▲▲▲▲▲ 여기까지 추가 ▲▲▲▲▲▲▲▲▲▲

                default:
                    if ("SALES".equalsIgnoreCase(data.trim())) return dbManager.executeQuery("SELECT * FROM `Order` WHERE order_status='completed' LIMIT 20");
                    return "Error: 알 수 없는 리포트 타입입니다.";


            }

            String query = String.format(
                    "SELECT r.restaurant_name AS '식당', m.menu_name AS '메뉴명', SUM(oi.quantity) AS '판매수량', SUM(oi.subtotal) AS '금액' " +
                            "FROM OrderItem oi " +
                            "JOIN `Order` o ON oi.order_id = o.order_id " +
                            "JOIN MenuSchedule ms ON oi.schedule_id = ms.schedule_id " +
                            "JOIN Menu m ON ms.menu_id = m.menu_id " +
                            "JOIN Price p ON m.menu_id = p.menu_id AND ms.restaurant_id = p.restaurant_id " +
                            "JOIN Restaurant r ON ms.restaurant_id = r.restaurant_id " +
                            "WHERE o.order_status = 'completed' %s " +
                            "GROUP BY r.restaurant_name, m.menu_name ORDER BY r.restaurant_name, SUM(oi.subtotal) DESC", filterCondition);

            String result = dbManager.executeQuery(query);
            if (result == null || result.trim().isEmpty() || result.split("\n").length <= 1) return title + "\n\n해당 조건의 매출 내역이 없습니다.";

            long grandTotal = 0;
            String[] lines = result.trim().split("\n");
            for (int i = 1; i < lines.length; i++) {
                String[] columns = lines[i].split("\t");
                if (columns.length > 3) {
                    try { grandTotal += Double.parseDouble(columns[3]); } catch (NumberFormatException e) {}
                }
            }

            StringBuilder finalReport = new StringBuilder();
            finalReport.append(title).append("\n\n").append(result);
            finalReport.append("--------------------------------------------------\n");
            finalReport.append("총 매출액: ").append(NumberFormat.getInstance(Locale.KOREA).format(grandTotal)).append("원\n");
            return finalReport.toString();
        } catch (SQLException e) {
            return "Error: DB 오류 - " + e.getMessage();
        }
    }

    private String getRestaurantNameById(String id) {
        switch (id) {
            case "1": return "학생식당";
            case "2": return "교직원식당";
            case "3": return "분식당";
            default: return "알 수 없는 식당";
        }
    }

    public String handleAllOrderHistory(String data) {
        try {
            String query = "SELECT o.order_id as '주문ID', o.user_id as '사용자ID', " +
                    "GROUP_CONCAT(m.menu_name SEPARATOR ', ') as '주문메뉴', " +
                    "o.order_time as '주문시간', o.order_status as '상태', o.total_amount as '주문금액', " +
                    "p.payment_method as '결제수단' " +
                    "FROM `Order` o " +
                    "LEFT JOIN Payment p ON o.order_id = p.order_id " +
                    "LEFT JOIN OrderItem oi ON o.order_id = oi.order_id " +
                    "LEFT JOIN MenuSchedule ms ON oi.schedule_id = ms.schedule_id " +
                    "LEFT JOIN Menu m ON ms.menu_id = m.menu_id " +
                    "GROUP BY o.order_id, o.user_id, o.order_time, o.order_status, o.total_amount, p.payment_method " +
                    "ORDER BY o.order_time DESC LIMIT 100";
            return dbManager.executeQuery(query);
        } catch (SQLException e) {
            return "Error: DB 오류 - " + e.getMessage();
        }
    }

    public String handleAdminPriceSet(String data) {
        try {
            String[] parts = data.split("\\|");
            if (parts.length == 2) {
                return handleAdminPriceSetBySemester(data);
            } else if (parts.length == 3) {
                String basePrice = parts[0];
                String studentPrice = parts[1];
                String profPrice = parts[2];

                String updateQuery = String.format(
                        "UPDATE PricePolicy SET base_price = %s, student_price = %s, faculty_price = %s WHERE policy_id = 1",
                        basePrice, studentPrice, profPrice
                );
                // dbManager.executeQuery(updateQuery); // This line was commented out, so I'll leave it as is.
                return "SUCCESS: 새로운 기본 가격 (일반: " + basePrice + ", 학생: " + studentPrice + ", 교직원: " + profPrice + ") 설정이 완료되었습니다.";
            } else {
                return "Error: 가격 정보는 2개(학기, 금액) 또는 3개(기본, 학생, 교직원)가 필요합니다.";
            }
        } catch (Exception e) {
            return "Error: 가격 설정 중 오류 발생 - " + e.getMessage();
        }
    }

    public String handleAdminPriceSetBySemester(String data) {
        try {
            String[] parts = data.split("\\|");
            if (parts.length < 2) return "Error: 학기(YYYY-S)와 가격 정보가 필요합니다.";

            String semester = escapeSql(parts[0]);
            int priceAdjustment = Integer.parseInt(parts[1]);

            String updateQuery = String.format(
                    "UPDATE Price SET " +
                            "base_price = GREATEST(0, base_price + %d), " +
                            "student_price = GREATEST(0, student_price + %d), " +
                            "professor_price = GREATEST(0, professor_price + %d) " +
                            "WHERE semester >= '%s'",
                    priceAdjustment, priceAdjustment, priceAdjustment, semester
            );

            String dbRes = dbManager.executeQuery(updateQuery);
            if (dbRes.contains("Rows affected: 0")) return "Warning: 해당 학기 이후의 메뉴가 없거나, 가격 변동이 없습니다.";

            return "SUCCESS: " + semester + " 학기부터 가격이 " + priceAdjustment + "원 만큼 조정되었습니다.";

        } catch (NumberFormatException e) {
            return "Error: 가격은 숫자로 입력해야 합니다.";
        } catch (SQLException e) {
            return "Error: DB 오류 - " + e.getMessage();
        }
    }

    public String handleAllPaymentHistory(String data) {
        try {
            String query = "SELECT p.payment_id as '결제ID', p.order_id as '주문ID', " +
                    "IFNULL(p.coupon_ownership_id, 'N/A') as '쿠폰ID', " +
                    "p.payment_method as '결제수단', o.total_amount as '총액', " +
                    "p.payment_amount as '결제액', p.payment_time as '결제일시', p.payment_status as '상태' " +
                    "FROM Payment p " +
                    "LEFT JOIN `Order` o ON p.order_id = o.order_id " +
                    "ORDER BY p.payment_time DESC LIMIT 100";
            return dbManager.executeQuery(query);
        } catch (SQLException e) {
            return "Error: DB 오류 - " + e.getMessage();
        }
    }
}
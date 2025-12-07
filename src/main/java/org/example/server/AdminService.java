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

    // CSV 업로드: 시간,날짜,메뉴명,기본가,학생가,교직원가,학기 (여러 줄은 ; 로 구분)
    private String handleCsvUpload(String restId, String csvData) throws SQLException {
        String[] rows = csvData.split(";");
        int successCount = 0;
        StringBuilder errors = new StringBuilder();

        for (String row : rows) {
            String[] cols = row.trim().split(",");
            if (cols.length < 7) {
                errors.append("데이터 부족: ").append(row).append("\n");
                continue;
            }
            try {
                String time = cols[0].trim();
                String date = cols[1].trim();
                String menuName = cols[2].trim();
                String basePrice = cols[3].trim();
                String studentPrice = cols[4].trim();
                String profPrice = cols[5].trim();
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
            if ("SALES".equalsIgnoreCase(data.trim())) {
                return dbManager.executeQuery("SELECT * FROM `Order` WHERE order_status='completed' LIMIT 20");
            }
            return "REPORT DATA (준비중)";
        } catch (SQLException e) {
            return "Error";
        }
    }
}


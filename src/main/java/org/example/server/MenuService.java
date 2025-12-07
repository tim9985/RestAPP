package org.example.server;

import java.io.*;
import java.sql.SQLException;
import java.util.Map;

public class MenuService {
    private final DbManager dbManager;

    public MenuService(DbManager dbManager) {
        this.dbManager = dbManager;
    }

    public String handleMenuList(String data) {
        try {
            Map<String, String> params = ServiceUtils.parseData(data);
            String token = params.get("TOKEN");
            if (token == null || !token.startsWith("TOKEN-")) return "Error: 인증 토큰 필요";

            String[] tokenParts = token.split("-");
            String userRole = (tokenParts.length >= 2) ? tokenParts[1] : "";

            String restaurantType = params.get("RESTAURANT");
            String date = params.get("DATE");
            String mealTime = params.get("TIME");

            if (restaurantType == null || date == null || mealTime == null) {
                return "Error: RESTAURANT, DATE, TIME 필드 필요";
            }

            if ("FACULTY".equalsIgnoreCase(userRole) && "STUDENT".equalsIgnoreCase(restaurantType)) {
                return "Error: 권한 없음 (교직원은 학생식당 조회 불가)";
            }

            String priceColumns;
            if ("ADMIN".equalsIgnoreCase(userRole)) {
                priceColumns = "CONCAT(FORMAT(p.base_price, 0), '원') as '기본가', " +
                        "CONCAT(FORMAT(p.student_price, 0), '원') as '학생가', " +
                        "CONCAT(FORMAT(p.professor_price, 0), '원') as '교직원가'";
            } else if ("FACULTY".equalsIgnoreCase(userRole)) {
                priceColumns = "CONCAT(FORMAT(p.professor_price, 0), '원') as '가격'";
            } else {
                priceColumns = "CONCAT(FORMAT(p.student_price, 0), '원') as '가격'";
            }

            String queryBase = String.format(
                    "SELECT ms.schedule_id as 'ID', ms.serving_date as '날짜', ms.meal_time as '시간', " +
                            "m.menu_name as '메뉴명', %s " +
                            "FROM Restaurant r " +
                            "JOIN MenuSchedule ms ON r.restaurant_id = ms.restaurant_id " +
                            "JOIN Menu m ON ms.menu_id = m.menu_id " +
                            "JOIN Price p ON m.menu_id = p.menu_id AND r.restaurant_id = p.restaurant_id " +
                            "WHERE r.restaurant_type = '%s' AND ms.serving_date = '%s' ",
                    priceColumns, restaurantType.toLowerCase(), date
            );

            if (!"ALL".equalsIgnoreCase(mealTime)) {
                queryBase += String.format("AND ms.meal_time = '%s' ", mealTime.toLowerCase());
            }
            queryBase += "ORDER BY ms.meal_time, m.menu_name";

            String result = dbManager.executeQuery(queryBase);
            return (result == null || result.trim().isEmpty()) ? "안내: 해당 날짜에 식단이 없습니다." : result;

        } catch (SQLException e) {
            return "Error: " + e.getMessage();
        }
    }

    public byte[] handleImageDownload(String data) {
        String menuId = data.trim();
        if(menuId.contains(":")) {
            Map<String, String> params = ServiceUtils.parseData(data);
            menuId = params.getOrDefault("MENU", menuId);
        }
        try {
            String result = dbManager.executeQuery(String.format("SELECT image_path FROM MenuImage WHERE menu_id = %s", menuId));
            String[] lines = result.trim().split("\n");
            if (lines.length < 2) return new byte[0];

            File file = new File(lines[1].trim());
            if (file.exists()) {
                try (FileInputStream fis = new FileInputStream(file)) { return fis.readAllBytes(); }
            }
        } catch (Exception e) { e.printStackTrace(); }
        return new byte[0];
    }
}


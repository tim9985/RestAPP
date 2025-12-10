package org.example.server;

import java.io.*;
import java.sql.SQLException;
import java.util.Map;

public class MenuService {
    private final DbManager dbManager;

    public MenuService(DbManager dbManager) {
        this.dbManager = dbManager;
    }

    private String formatMealTime(String mealTime) {
        if (mealTime == null) return mealTime;
        switch (mealTime.toLowerCase()) {
            case "breakfast": return "아침(07:00~09:00)";
            case "lunch": return "점심(11:00~14:00)";
            case "dinner": return "저녁(17:00~19:00)";
            default: return mealTime;
        }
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

            String restaurantTypeLower = restaurantType.toLowerCase();

            String timeColumn = "CASE " +
                    "WHEN ms.meal_time = 'breakfast' THEN '아침(07:00~09:00)' " +
                    "WHEN ms.meal_time = 'lunch' THEN '점심(11:00~14:00)' " +
                    "WHEN ms.meal_time = 'dinner' THEN '저녁(17:00~19:00)' " +
                    "ELSE ms.meal_time END as '시간'";

            if ("student".equals(restaurantTypeLower) || "faculty".equals(restaurantTypeLower)) {
                String menuNameColumn = "CONCAT(m.menu_name, '(', GROUP_CONCAT(mi.item_name ORDER BY mi.item_id SEPARATOR ', '), ')') as '메뉴명'";

                String queryBase = String.format(
                        "SELECT ms.schedule_id as 'ID', ms.serving_date as '날짜', %s, " +
                                "%s, %s " +
                                "FROM Restaurant r " +
                                "JOIN MenuSchedule ms ON r.restaurant_id = ms.restaurant_id " +
                                "JOIN Menu m ON ms.menu_id = m.menu_id " +
                                "JOIN MenuComposition mc ON m.menu_id = mc.menu_id " +
                                "JOIN MenuItem mi ON mc.item_id = mi.item_id " +
                                "JOIN Price p ON m.menu_id = p.menu_id AND ms.restaurant_id = p.restaurant_id " +
                                "WHERE r.restaurant_type = '%s' AND ms.serving_date = '%s' AND ms.is_available = 1 ",
                        timeColumn, menuNameColumn, priceColumns, restaurantTypeLower, date
                );

                if (!"ALL".equalsIgnoreCase(mealTime)) {
                    queryBase += String.format("AND ms.meal_time = '%s' ", mealTime.toLowerCase());
                }

                queryBase += "GROUP BY ms.schedule_id, ms.serving_date, ms.meal_time, m.menu_name, p.base_price, p.student_price, p.professor_price";
                queryBase += " ORDER BY ms.meal_time, m.menu_name";

                String result = dbManager.executeQuery(queryBase);
                return (result == null || result.trim().isEmpty()) ? "안내: 해당 날짜에 식단이 없습니다." : result;
            }

            else {
                String queryBase = String.format(
                        "SELECT ms.schedule_id as 'ID', ms.serving_date as '날짜', %s, " +
                                "m.menu_name as '메뉴명', %s " +
                                "FROM Restaurant r " +
                                "JOIN MenuSchedule ms ON r.restaurant_id = ms.restaurant_id " +
                                "JOIN Menu m ON ms.menu_id = m.menu_id " +
                                "JOIN Price p ON m.menu_id = p.menu_id AND r.restaurant_id = p.restaurant_id " +
                                "WHERE r.restaurant_type = '%s' AND ms.serving_date = '%s' AND ms.is_available = 1  ",
                        timeColumn, priceColumns, restaurantTypeLower, date
                );

                if (!"ALL".equalsIgnoreCase(mealTime)) {
                    queryBase += String.format("AND ms.meal_time = '%s' ", mealTime.toLowerCase());
                }
                queryBase += "ORDER BY ms.meal_time, m.menu_name";

                String result = dbManager.executeQuery(queryBase);
                return (result == null || result.trim().isEmpty()) ? "안내: 해당 날짜에 식단이 없습니다." : result;
            }

        } catch (SQLException e) {
            return "Error: " + e.getMessage();
        }
    }

    /**
     * 🌟 [이미지 기능 추가] 메뉴 ID에 해당하는 이미지 데이터를 DB에서 직접 조회하여 반환합니다.
     * @param data "MENU:[menuId]" 형식의 문자열
     * @return 이미지 데이터 바이트 배열, 없으면 빈 배열
     */
    public byte[] handleImageDownload(String data) {
        String menuId = data.trim();
        if (menuId.contains(":")) {
            Map<String, String> params = ServiceUtils.parseData(data);
            menuId = params.getOrDefault("MENU", menuId);
        }

        try {
            String query = String.format("SELECT image_data FROM MenuImage WHERE menu_id = %s", menuId);
            byte[] imageData = dbManager.executeBlobQuery(query);
            return imageData != null ? imageData : new byte[0];
        } catch (Exception e) {
            e.printStackTrace();
            return new byte[0];
        }
    }
}

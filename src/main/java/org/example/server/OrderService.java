package org.example.server;

import java.sql.SQLException;
import java.util.Map;

public class OrderService {
    private final DbManager dbManager;

    public OrderService(DbManager dbManager) {
        this.dbManager = dbManager;
    }

    // ============================================================
    // 1. 주문 생성 (권한별 가격 적용)
    // ============================================================
    public String handleOrder(String data) {
        try {
            Map<String, String> params = ServiceUtils.parseData(data);
            String token = params.get("TOKEN");

            if (token == null || !token.startsWith("TOKEN-")) {
                return "Error: 로그인 필요";
            }

            String[] tokenParts = token.split("-");
            String userRole = (tokenParts.length >= 2) ? tokenParts[1] : "STUDENT";
            String userId = (tokenParts.length >= 3) ? tokenParts[2] : "0";

            String scheduleId = params.get("SCHEDULE");
            String quantityStr = params.get("QTY");

            if (scheduleId == null || quantityStr == null) {
                return "Error: SCHEDULE, QTY 필요";
            }

            int qty = Integer.parseInt(quantityStr);

            String targetPriceCol = ("FACULTY".equalsIgnoreCase(userRole) || "ADMIN".equalsIgnoreCase(userRole))
                    ? "p.professor_price" : "p.student_price";

            String checkQuery = String.format(
                    "SELECT COALESCE(%s, p.base_price) as unit_price, ms.restaurant_id " +
                            "FROM MenuSchedule ms " +
                            "JOIN Price p ON ms.menu_id = p.menu_id AND ms.restaurant_id = p.restaurant_id " +
                            "WHERE ms.schedule_id = %s",
                    targetPriceCol, scheduleId);

            String checkResult = dbManager.executeQuery(checkQuery);
            String[] lines = checkResult.trim().split("\n");

            if (lines.length < 2) {
                return "Error: 메뉴 정보를 찾을 수 없습니다.";
            }

            String[] values = lines[1].split("\t");
            double unitPrice = Double.parseDouble(values[0]);
            int restId = Integer.parseInt(values[1]);
            double totalAmount = unitPrice * qty;

            String insertOrderQuery = String.format(
                    "INSERT INTO `Order` (user_id, restaurant_id, order_time, total_amount, order_status) " +
                            "VALUES (%s, %d, NOW(), %.2f, 'pending')",
                    userId, restId, totalAmount);

            int orderId = dbManager.executeInsertAndGetId(insertOrderQuery);

            if (orderId == -1) {
                return "Error: 주문 생성 실패";
            }

            String insertItemQuery = String.format(
                    "INSERT INTO OrderItem (order_id, schedule_id, quantity, unit_price, subtotal) " +
                            "VALUES (%d, %s, %d, %.2f, %.2f)",
                    orderId, scheduleId, qty, unitPrice, totalAmount);

            dbManager.executeInsertAndGetId(insertItemQuery);

            return String.format("ORDER_SUCCESS ORDER_ID:%d TOTAL_AMOUNT:%.0f", orderId, totalAmount);

        } catch (Exception e) {
            return "Error: " + e.getMessage();
        }
    }

    // ============================================================
    // 2. 결제 처리 분기
    // ============================================================
    public String handlePayment(String data) {
        Map<String, String> params = ServiceUtils.parseData(data);
        String method = params.get("METHOD");

        if (method == null) return "Error: 결제 방식(METHOD) 누락";

        try {
            switch (method.toUpperCase()) {
                case "CARD": return processCard(params);
                case "COUPON": return processCoupon(params);
                case "MIXED": return processMixed(params);
                case "SELECT": return getOrderStatus(params);
                default: return "Error: 지원하지 않는 결제 방식입니다.";
            }
        } catch (SQLException e) {
            return "Error: 결제 처리 중 DB 오류 (" + e.getMessage() + ")";
        }
    }

    private String processCard(Map<String, String> params) throws SQLException {
        if (!params.containsKey("TOKEN")) return "Error: 로그인 필요";
        String orderId = params.get("ORDER");
        if (orderId == null) return "Error: 주문 ID 누락";

        String insertPaymentQuery = String.format(
                "INSERT INTO Payment (order_id, payment_method, payment_amount, payment_time, payment_status) " +
                        "SELECT %s, 'card', total_amount, NOW(), 'completed' FROM `Order` WHERE order_id = %s",
                orderId, orderId);

        dbManager.executeInsertAndGetId(insertPaymentQuery);
        dbManager.executeQuery("UPDATE `Order` SET order_status = 'completed' WHERE order_id = " + orderId);

        return "PAYMENT_COMPLETE ORDER_ID:" + orderId + " MESSAGE:카드 결제 완료";
    }

    private String processCoupon(Map<String, String> params) throws SQLException {
        if (!params.containsKey("TOKEN")) return "Error: 로그인 필요";
        String[] tokenParts = params.get("TOKEN").split("-");
        String userId = (tokenParts.length >= 3) ? tokenParts[2] : "0";

        String orderId = params.get("ORDER");
        String couponId = params.get("COUPON");

        if (orderId == null || couponId == null) return "Error: ORDER, COUPON 정보 누락";

        String orderRes = dbManager.executeQuery("SELECT total_amount FROM `Order` WHERE order_id = " + orderId);
        String[] oLines = orderRes.trim().split("\n");
        if (oLines.length < 2) return "Error: 주문 정보 없음";
        double orderAmount = Double.parseDouble(oLines[1].trim());

        String coupRes = dbManager.executeQuery(String.format(
                "SELECT quantity FROM UserCoupon WHERE coupon_ownership_id = %s AND user_id = %s",
                couponId, userId));
        String[] cLines = coupRes.trim().split("\n");
        if (cLines.length < 2) return "Error: 쿠폰 정보 없음";
        double couponBalance = Double.parseDouble(cLines[1].trim());

        if (couponBalance < orderAmount) return "Error: 쿠폰 잔액 부족";

        dbManager.executeQuery(String.format(
                "UPDATE UserCoupon SET quantity = %.2f WHERE coupon_ownership_id = %s",
                couponBalance - orderAmount, couponId));

        dbManager.executeInsertAndGetId(String.format(
                "INSERT INTO Payment (order_id, coupon_ownership_id, payment_method, payment_amount, payment_time, payment_status) " +
                        "VALUES (%s, %s, 'coupon', %.2f, NOW(), 'completed')",
                orderId, couponId, orderAmount));

        dbManager.executeQuery("UPDATE `Order` SET order_status = 'completed' WHERE order_id = " + orderId);

        return String.format("PAYMENT_COMPLETE ORDER_ID:%s 쿠폰결제:%.0f원 남은잔액:%.0f원", orderId, orderAmount, couponBalance - orderAmount);
    }

    private String processMixed(Map<String, String> params) throws SQLException {
        if (!params.containsKey("TOKEN")) return "Error: 로그인 필요";
        String[] tokenParts = params.get("TOKEN").split("-");
        String userId = (tokenParts.length >= 3) ? tokenParts[2] : "0";

        String orderId = params.get("ORDER");
        String couponId = params.get("COUPON");

        if (orderId == null || couponId == null) return "Error: 정보 누락";

        String orderRes = dbManager.executeQuery("SELECT total_amount FROM `Order` WHERE order_id = " + orderId);
        String[] oLines = orderRes.trim().split("\n");
        if (oLines.length < 2) return "Error: 주문 정보 없음";
        double orderAmount = Double.parseDouble(oLines[1].trim());

        String coupRes = dbManager.executeQuery(String.format(
                "SELECT quantity FROM UserCoupon WHERE coupon_ownership_id = %s AND user_id = %s",
                couponId, userId));
        String[] cLines = coupRes.trim().split("\n");
        if (cLines.length < 2) return "Error: 쿠폰 정보 없음";
        double couponBalance = Double.parseDouble(cLines[1].trim());

        double couponUsed = Math.min(couponBalance, orderAmount);
        double cardAmount = orderAmount - couponUsed;
        double newBalance = couponBalance - couponUsed;

        dbManager.executeQuery(String.format(
                "UPDATE UserCoupon SET quantity = %.2f WHERE coupon_ownership_id = %s",
                newBalance, couponId));

        dbManager.executeInsertAndGetId(String.format(
                "INSERT INTO Payment (order_id, coupon_ownership_id, payment_method, payment_amount, additional_charge, payment_time, payment_status) " +
                        "VALUES (%s, %s, 'mixed', %.2f, %.2f, NOW(), 'completed')",
                orderId, couponId, couponUsed, cardAmount));

        dbManager.executeQuery("UPDATE `Order` SET order_status = 'completed' WHERE order_id = " + orderId);

        return String.format("PAYMENT_COMPLETE ORDER_ID:%s 쿠폰:%.0f원 카드:%.0f원 남은잔액:%.0f원", orderId, couponUsed, cardAmount, newBalance);
    }

    private String getOrderStatus(Map<String, String> params) throws SQLException {
        String orderId = params.get("ORDER");
        if (orderId == null) return "Error: ORDER ID 필요";

        String query = String.format(
                "SELECT o.order_status, o.total_amount, p.payment_status, p.payment_method, p.payment_amount " +
                        "FROM `Order` o LEFT JOIN Payment p ON o.order_id = p.order_id " +
                        "WHERE o.order_id = '%s'", orderId);

        String result = dbManager.executeQuery(query);
        return (result == null || result.trim().isEmpty()) ? "안내: 주문 내역 없음" : "[주문 상세 정보]\n" + result;
    }

    // ============================================================
    // 3. 기록 조회
    // ============================================================
    public String handleOrderHistory(String userId) {
        try {
            return dbManager.executeQuery(
                    "SELECT * FROM `Order` WHERE user_id=" + userId + " ORDER BY order_time DESC LIMIT 10");
        } catch (SQLException e) {
            return "Error: " + e.getMessage();
        }
    }

    public String handlePaymentHistory(String userId) {
        try {
            return dbManager.executeQuery(
                    "SELECT * FROM Payment p JOIN `Order` o ON p.order_id=o.order_id WHERE o.user_id=" + userId);
        } catch (SQLException e) {
            return "Error: " + e.getMessage();
        }
    }

    // ============================================================
    // 4. 주문 취소
    // ============================================================
    public String cancelOrder(String data) {
        try {
            Map<String, String> params = ServiceUtils.parseData(data);
            String orderId = params.get("ORDER");
            if (orderId == null) return "Error: ORDER ID 필요";

            // 주문 상태 확인
            String checkQuery = "SELECT order_status FROM `Order` WHERE order_id = " + orderId;
            String result = dbManager.executeQuery(checkQuery);
            String[] lines = result.trim().split("\n");
            if (lines.length < 2) return "Error: 주문을 찾을 수 없습니다.";

            String status = lines[1].trim();
            if ("completed".equalsIgnoreCase(status)) {
                return "Error: 이미 완료된 주문은 취소할 수 없습니다.";
            }

            // 주문 취소 (상태 변경)
            dbManager.executeQuery("UPDATE `Order` SET order_status = 'cancelled' WHERE order_id = " + orderId);

            // OrderItem 삭제 (선택적)
            dbManager.executeQuery("DELETE FROM OrderItem WHERE order_id = " + orderId);

            return "SUCCESS: 주문 취소 완료 ORDER_ID:" + orderId;
        } catch (SQLException e) {
            return "Error: " + e.getMessage();
        }
    }
}


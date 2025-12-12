package org.example.server;

import java.sql.SQLException;
import java.util.Map;

public class OrderService {
    private final DbManager dbManager;

    public OrderService(DbManager dbManager) {
        this.dbManager = dbManager;
    }

    // ============================================================
    // 1. 주문 생성 (권한별 가격 적용 + 날짜 검증)
    // ============================================================
    public String handleOrder(String data) {
        try {
            // 1. 데이터 파싱
            Map<String, String> params = ServiceUtils.parseData(data);
            String token = params.get("TOKEN");

            if (token == null || !token.startsWith("TOKEN-")) {
                return "Error: 로그인 필요";
            }

            // 2. 토큰에서 사용자 정보 추출
            String[] tokenParts = token.split("-");
            String userRole = (tokenParts.length >= 2) ? tokenParts[1] : "STUDENT";
            String userId = (tokenParts.length >= 3) ? tokenParts[2] : "0";

            String scheduleId = params.get("SCHEDULE");
            String quantityStr = params.get("QTY");

            if (scheduleId == null || quantityStr == null) {
                return "Error: SCHEDULE, QTY 필요";
            }

            int qty = Integer.parseInt(quantityStr);

            // 3. 권한별 가격 컬럼 선택
            String targetPriceCol = ("FACULTY".equalsIgnoreCase(userRole) || "ADMIN".equalsIgnoreCase(userRole))
                    ? "p.professor_price" : "p.student_price";

            // 4. 가격 및 유효성 조회 쿼리 (날짜 검증 추가)
            String checkQuery = String.format(
                    "SELECT COALESCE(%s, p.base_price) as unit_price, ms.restaurant_id " +
                            "FROM MenuSchedule ms " +
                            "JOIN Price p ON ms.menu_id = p.menu_id AND ms.restaurant_id = p.restaurant_id " +
                            // ▼▼▼▼▼▼▼▼▼▼ 이 JOIN 구문을 추가하세요 ▼▼▼▼▼▼▼▼▼▼
                            "JOIN OperatingHours oh ON ms.restaurant_id = oh.restaurant_id AND ms.meal_time = oh.meal_time " +
                            // ▲▲▲▲▲▲▲▲▲▲ 여기까지 추가 ▲▲▲▲▲▲▲▲▲▲
                            "WHERE ms.schedule_id = %s AND ms.serving_date = CURDATE() AND ms.is_available = 1",
                    targetPriceCol, scheduleId);

            String checkResult = dbManager.executeQuery(checkQuery);
            String[] lines = checkResult.trim().split("\n");

            if (lines.length < 2) {
                return "Error: 해당 메뉴는 금일 제공되지 않거나 존재하지 않습니다.";
            }

            // 5. 총 금액 계산
            String[] values = lines[1].split("\t");
            double unitPrice = Double.parseDouble(values[0]);
            int restId = Integer.parseInt(values[1]);
            double totalAmount = unitPrice * qty;

            // 6. 주문 테이블(Order) 삽입
            String insertOrderQuery = String.format(
                    "INSERT INTO `Order` (user_id, restaurant_id, order_time, total_amount, order_status) " +
                            "VALUES (%s, %d, NOW(), %.2f, 'pending')",
                    userId, restId, totalAmount);

            int orderId = dbManager.executeInsertAndGetId(insertOrderQuery);

            if (orderId == -1) {
                return "Error: 주문 생성 실패";
            }

            // 7. 주문 항목 테이블(OrderItem) 삽입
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
    // 🌟 [추가] 주문 취소 (결제 대기중인 주문 삭제/취소처리)
    // ============================================================
    public String cancelOrder(String data) {
        try {
            Map<String, String> params = ServiceUtils.parseData(data);
            String orderId = params.get("ORDER");

            if (orderId == null) return "Error: 주문 ID 누락";

            // 상태를 'cancelled'로 변경 (이미 결제된 주문은 건드리지 않음)
            // executeQueryUpdate 같은 메서드가 없다면 executeQuery로 대체하거나 DbManager 수정 필요
            // 여기서는 DbManager.executeQuery()가 UPDATE문도 처리한다고 가정 (rows affected 반환)
            String result = dbManager.executeQuery(String.format(
                    "UPDATE `Order` SET order_status = 'cancelled' " +
                            "WHERE order_id = %s AND order_status = 'pending'", orderId));

            // 결과 메시지 확인 (성공 시 "Query OK..." 반환됨)
            if (result.contains("Query OK") || result.contains("Rows affected")) {
                return "ORDER_CANCEL_SUCCESS 주문이 취소되었습니다.";
            } else {
                return "Error: 취소할 수 없는 주문입니다.";
            }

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

    // ------------------------------------------------------------
    // 2-1. 카드 결제
    // ------------------------------------------------------------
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

    // ------------------------------------------------------------
    // 2-2. 쿠폰 결제 (장수 차감)
    // ------------------------------------------------------------
    private String processCoupon(Map<String, String> params) throws SQLException {
        if (!params.containsKey("TOKEN")) return "Error: 로그인 필요";
        String[] tokenParts = params.get("TOKEN").split("-");
        String userId = (tokenParts.length >= 3) ? tokenParts[2] : "0";

        String orderId = params.get("ORDER");
        String couponId = params.get("COUPON");

        if (orderId == null || couponId == null) return "Error: ORDER, COUPON 정보 누락";

        // 1. 주문 금액 조회
        String orderRes = dbManager.executeQuery("SELECT total_amount FROM `Order` WHERE order_id = " + orderId);
        String[] oLines = orderRes.trim().split("\n");
        if (oLines.length < 2) return "Error: 주문 정보 없음";
        double orderAmount = Double.parseDouble(oLines[1].trim());

        // 2. 쿠폰 정보 조회 (보유 장수 + 액면가)
        String query = String.format(
                "SELECT uc.quantity, cp.coupon_price " +
                        "FROM UserCoupon uc JOIN CouponPolicy cp ON uc.policy_id = cp.policy_id " +
                        "WHERE uc.coupon_ownership_id = %s AND uc.user_id = %s AND uc.check_valid = 1 AND uc.expire_date >= CURDATE()",
                couponId, userId);

        String[] result = dbManager.executeQuery(query).trim().split("\n");
        if (result.length < 2) return "Error: 쿠폰 정보 없음 (ID 불일치 또는 미보유)";

        String[] values = result[1].split("\t");
        int sheetCount = (int) Double.parseDouble(values[0]); // 남은 장수
        double faceValue = Double.parseDouble(values[1]);     // 1장당 가격

        // 3. 검증
        if (sheetCount < 1) return "Error: 쿠폰 장수가 부족합니다 (0장)";
        if (faceValue < orderAmount) return "Error: 쿠폰 금액이 부족합니다 (" + (int)faceValue + "원권 < " + (int)orderAmount + "원)";

        // 4. 차감
        dbManager.executeQuery("UPDATE UserCoupon SET quantity = quantity - 1 WHERE coupon_ownership_id = " + couponId);

        // 5. 결제 기록
        dbManager.executeInsertAndGetId(String.format(
                "INSERT INTO Payment (order_id, coupon_ownership_id, payment_method, payment_amount, payment_time, payment_status) " +
                        "VALUES (%s, %s, 'coupon', %.2f, NOW(), 'completed')",
                orderId, couponId, orderAmount));

        dbManager.executeQuery("UPDATE `Order` SET order_status = 'completed' WHERE order_id = " + orderId);

        return String.format("PAYMENT_COMPLETE 쿠폰 1장 사용 (잔여: %d장)", sheetCount - 1);
    }

    // ------------------------------------------------------------
    // 2-3. 복합 결제 (쿠폰 1장 + 카드)
    // ------------------------------------------------------------
    private String processMixed(Map<String, String> params) throws SQLException {
        if (!params.containsKey("TOKEN")) return "Error: 로그인 필요";
        String[] tokenParts = params.get("TOKEN").split("-");
        String userId = (tokenParts.length >= 3) ? tokenParts[2] : "0";

        String orderId = params.get("ORDER");
        String couponId = params.get("COUPON");

        if (orderId == null || couponId == null) return "Error: 정보 누락";

        // 1. 주문 금액 조회
        double orderAmount = Double.parseDouble(dbManager.executeQuery("SELECT total_amount FROM `Order` WHERE order_id="+orderId).trim().split("\n")[1]);

        // 2. 쿠폰 정보 조회
        String query = String.format(
                "SELECT uc.quantity, cp.coupon_price " +
                        "FROM UserCoupon uc JOIN CouponPolicy cp ON uc.policy_id = cp.policy_id " +
                        "WHERE uc.coupon_ownership_id = %s AND uc.user_id = %s AND uc.check_valid = 1 AND uc.expire_date >= CURDATE()",
                couponId, userId);

        String[] result = dbManager.executeQuery(query).trim().split("\n");
        if (result.length < 2) return "Error: 쿠폰 정보 없음";

        String[] values = result[1].split("\t");
        int sheetCount = (int) Double.parseDouble(values[0]);
        double faceValue = Double.parseDouble(values[1]);

        if (sheetCount < 1) return "Error: 쿠폰 장수가 부족합니다";

        // 3. 금액 계산
        double couponUsed = faceValue;
        double cardAmount = orderAmount - faceValue;

        // 4. 차감
        dbManager.executeQuery("UPDATE UserCoupon SET quantity = quantity - 1 WHERE coupon_ownership_id = " + couponId);

        // 5. 기록
        if (cardAmount <= 0) {
            // 쿠폰 금액이 주문 금액보다 크거나 같을 경우, 쿠폰으로 전액 결제 (추가 결제액 0)
            // 🌟 [수정] payment_method를 'coupon'으로 명시하고, additional_charge를 0으로 기록
            dbManager.executeInsertAndGetId(String.format(
                    "INSERT INTO Payment (order_id, coupon_ownership_id, payment_method, payment_amount, additional_charge, payment_time, payment_status) " +
                            "VALUES (%s, %s, 'coupon', %.2f, 0, NOW(), 'completed')",
                    orderId, couponId, orderAmount));
            dbManager.executeQuery("UPDATE `Order` SET order_status='completed' WHERE order_id=" + orderId);
            return String.format("PAYMENT_COMPLETE 쿠폰 1장으로 전액 결제 완료 (잔여: %d장)", sheetCount - 1);
        }  else {
            // 복합 결제
            dbManager.executeInsertAndGetId(String.format(
                    "INSERT INTO Payment (order_id, coupon_ownership_id, payment_method, payment_amount, additional_charge, payment_time, payment_status) " +
                            "VALUES (%s, %s, 'mixed', %.2f, %.2f, NOW(), 'completed')",
                    orderId, couponId, couponUsed, cardAmount));
            dbManager.executeQuery("UPDATE `Order` SET order_status='completed' WHERE order_id=" + orderId);
            return String.format("PAYMENT_COMPLETE 복합결제 (쿠폰 1장 + 카드 %.0f원)", cardAmount);
        }
    }

    // ------------------------------------------------------------
    // 2-4. 결제/주문 상태 조회
    // ------------------------------------------------------------
    private String getOrderStatus(Map<String, String> params) throws SQLException {
        String orderId = params.get("ORDER");
        if (orderId == null) return "Error: ORDER ID 필요";

        // 🌟 [수정] 복합 결제 시 추가 결제액(additional_charge)을 '비고'로 보여주는 쿼리
        String query = String.format(
                "SELECT " +
                        "    o.order_status as '주문상태', " +
                        "    CASE p.payment_method " +
                        "        WHEN 'card' THEN '카드' " +
                        "        WHEN 'coupon' THEN '쿠폰' " +
                        "        WHEN 'mixed' THEN '복합(쿠폰+카드)' " +
                        "        ELSE '미결제' " +
                        "    END as '결제수단', " +
                        "    CONCAT(FORMAT(o.total_amount, 0), '원') as '총 주문금액', " +
                        "    CASE " +
                        "        WHEN p.payment_method = 'mixed' THEN CONCAT('(카드 추가결제: ', FORMAT(p.additional_charge, 0), '원)') " +
                        "        ELSE '' " +
                        "    END as '비고', " +
                        "    p.payment_time as '결제일시' " +
                        "FROM `Order` o " +
                        "LEFT JOIN Payment p ON o.order_id = p.order_id " +
                        "WHERE o.order_id = %s", orderId);

        String result = dbManager.executeQuery(query);
        if (result == null || result.trim().isEmpty() || result.split("\n").length <= 1) {
            return "안내: 해당 주문 ID의 내역을 찾을 수 없습니다.";
        }
        return "[결제 상세 정보]\n" + result;
    }

    // ============================================================
    // 3. 기록 조회
    // ============================================================
    // ▼▼▼▼▼▼▼▼▼▼ 이 메소드 전체를 아래 코드로 교체하세요 ▼▼▼▼▼▼▼▼▼▼
    public String handleOrderHistory(String data) {
        try {
            String userId = "";
            if(data.contains("TOKEN")) {
                userId = ServiceUtils.parseData(data).get("TOKEN").split("-")[2];
            } else {
                // 토큰이 없는 비정상적인 경우를 대비
                return "Error: 사용자 정보를 확인할 수 없습니다.";
            }

            // 🌟 [수정] 컬럼명을 한글로 바꾸고, 식당 이름과 주문 상태를 보기 좋게 표시하는 쿼리
            String query = String.format(
                    "SELECT " +
                            "    o.order_id AS '주문번호', " +
                            "    r.restaurant_name AS '식당', " +
                            "    o.order_time AS '주문일시', " +
                            "    CONCAT(FORMAT(o.total_amount, 0), '원') AS '총 금액', " +
                            "    CASE o.order_status " +
                            "        WHEN 'pending' THEN '결제대기' " +
                            "        WHEN 'completed' THEN '완료' " +
                            "        WHEN 'cancelled' THEN '취소' " +
                            "    END AS '주문상태' " +
                            "FROM `Order` o " +
                            "JOIN Restaurant r ON o.restaurant_id = r.restaurant_id " +
                            "WHERE o.user_id = %s " +
                            "ORDER BY o.order_time DESC LIMIT 10", userId);

            String result = dbManager.executeQuery(query);
            if (result == null || result.trim().isEmpty() || result.split("\n").length <= 1) {
                return "[전체 주문 내역]\n\n주문 내역이 없습니다.";
            }
            return "[전체 주문 내역]\n" + result;

        } catch (Exception e) {
            return "Error: " + e.getMessage();
        }
    }

    public String handlePaymentHistory(String userId) {
        try {
            if(userId.contains("TOKEN")) userId = ServiceUtils.parseData(userId).get("TOKEN").split("-")[2];

            // 🌟 [수정] 복합 결제 시 추가 결제액을 함께 보여주는 쿼리
            String query = String.format(
                    "SELECT " +
                            "    p.payment_time as '결제일시', " +
                            "    CASE p.payment_method " +
                            "        WHEN 'card' THEN '카드' " +
                            "        WHEN 'coupon' THEN '쿠폰' " +
                            "        WHEN 'mixed' THEN '복합(쿠폰+카드)' " +
                            "    END as '결제수단', " +
                            "    CONCAT(FORMAT(p.payment_amount, 0), '원') as '결제금액', " +
                            "    CASE " +
                            "        WHEN p.payment_method = 'mixed' THEN CONCAT('(카드 추가결제: ', FORMAT(p.additional_charge, 0), '원)') " +
                            "        ELSE '' " +
                            "    END as '비고' " +
                            "FROM Payment p " +
                            "JOIN `Order` o ON p.order_id = o.order_id " +
                            "WHERE o.user_id = %s " +
                            "ORDER BY p.payment_time DESC LIMIT 10", userId);

            return dbManager.executeQuery(query);
        } catch (Exception e) {
            return "Error: " + e.getMessage();
        }
    }
}
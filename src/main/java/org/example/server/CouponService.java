package org.example.server;

import java.util.Map;

public class CouponService {
    private final DbManager dbManager;

    public CouponService(DbManager dbManager) {
        this.dbManager = dbManager;
    }

    // [구매] 특정 종류(Policy)의 쿠폰을 N장(Count) 구매 -> quantity에 장수 저장
    public String handlePurchase(String data) {
        try {
            Map<String, String> params = ServiceUtils.parseData(data);
            String userId = params.get("TOKEN").split("-")[2];
            String policyId = params.get("POLICY"); // 1, 2, 3, 4
            String count = params.get("COUNT");     // 장수

            if (policyId == null || count == null) return "Error: 쿠폰 종류와 수량이 필요합니다.";

            // 🌟 수정: remaining_amount -> quantity
            String insertQuery = String.format(
                    "INSERT INTO UserCoupon (user_id, policy_id, quantity, purchase_price, purchase_date, check_valid) " +
                            "SELECT %s, %s, %s, (coupon_price * %s), NOW(), 1 FROM CouponPolicy WHERE policy_id = %s",
                    userId, policyId, count, count, policyId);

            int couponId = dbManager.executeInsertAndGetId(insertQuery);
            return "COUPON_PURCHASE_SUCCESS ID:" + couponId;
        } catch (Exception e) { return "Error: " + e.getMessage(); }
    }

    // [조회] 남은 장수 표시
    public String handleBalance(String data) {
        try {
            String userId = ServiceUtils.parseData(data).get("TOKEN").split("-")[2];

            // 🌟 수정: remaining_amount -> quantity
            String query =
                    "SELECT uc.coupon_ownership_id as 'ID', " +
                            "CONCAT(FORMAT(cp.coupon_price, 0), '원권') as '종류', " +
                            "CONCAT(FORMAT(uc.quantity, 0), '장') as '보유수량' " +
                            "FROM UserCoupon uc " +
                            "JOIN CouponPolicy cp ON uc.policy_id = cp.policy_id " +
                            "WHERE uc.user_id = " + userId + " AND uc.quantity > 0";

            return dbManager.executeQuery(query);
        } catch (Exception e) { return "Error"; }
    }

    public String handlePolicy(String data) { return "POLICY SETTING (STUB)"; }
}
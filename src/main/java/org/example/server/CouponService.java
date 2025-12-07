package org.example.server;

import java.util.Map;

public class CouponService {
    private final DbManager dbManager;

    public CouponService(DbManager dbManager) {
        this.dbManager = dbManager;
    }

    public String handlePurchase(String data) {
        try {
            Map<String, String> params = ServiceUtils.parseData(data);
            String userId = params.get("TOKEN").split("-")[2];
            String amount = params.get("AMOUNT");

            int couponId = dbManager.executeInsertAndGetId(String.format(
                    "INSERT INTO UserCoupon (user_id, policy_id, quantity, purchase_price, purchase_date, check_valid) VALUES (%s, 1, %s, %s, NOW(), 1)",
                    userId, amount, amount));
            return "COUPON_PURCHASE_SUCCESS ID:" + couponId;
        } catch (Exception e) { return "Error: " + e.getMessage(); }
    }

    public String handleBalance(String data) {
        try {
            String userId = ServiceUtils.parseData(data).get("TOKEN").split("-")[2];
            return dbManager.executeQuery("SELECT coupon_ownership_id, quantity FROM UserCoupon WHERE user_id=" + userId);
        } catch (Exception e) { return "Error"; }
    }

    public String handlePolicy(String data) { return "POLICY SETTING (STUB)"; }
}


// ▼▼▼▼▼▼▼▼▼▼ 이 메소드 전체를 복사해서 기존 handlePolicy 메소드를 대체하세요 ▼▼▼▼▼▼▼▼▼▼
package org.example.server;

import java.sql.SQLException;
import java.util.Map;

public class CouponService {
    private final DbManager dbManager;

    public CouponService(DbManager dbManager) {
        this.dbManager = dbManager;
    }

    /**
     * 🌟 [수정] 쿠폰 구매 시, 정책의 expire_day를 참조하여 만료일을 계산하고 함께 저장합니다.
     */
    public String handlePurchase(String data) {
        try {
            Map<String, String> params = ServiceUtils.parseData(data);
            String userId = params.get("TOKEN").split("-")[2];
            String policyId = params.get("POLICY"); // 이제 1,2,3,4(순서)가 아니라 실제 DB의 Policy ID가 들어옵니다.
            String count = params.get("COUNT");

            if (policyId == null || count == null) return "Error: 쿠폰 ID와 수량이 필요합니다.";

            // 정책 ID로 직접 조회하되, 반드시 is_active=1 인지 확인하여 비활성 정책 구매 방지
            String insertQuery = String.format(
                    "INSERT INTO UserCoupon (user_id, policy_id, quantity, purchase_price, purchase_date, check_valid, expire_date) " +
                            "SELECT %s, cp.policy_id, %s, (cp.coupon_price * %s), NOW(), 1, DATE_ADD(NOW(), INTERVAL cp.expire_day DAY) " +
                            "FROM CouponPolicy cp " +
                            "WHERE cp.policy_id = %s AND cp.is_active = 1", // ID 일치 + 활성 상태 확인
                    userId, count, count, policyId);

            int couponId = dbManager.executeInsertAndGetId(insertQuery);

            if (couponId == -1) {
                return "Error: 존재하지 않거나 판매가 중단된 쿠폰 정책 ID입니다.";
            }
            return "COUPON_PURCHASE_SUCCESS ID:" + couponId;
        } catch (Exception e) { return "Error: " + e.getMessage(); }
    }
    /**
     * 🌟 [수정] 쿠폰 잔액 조회 시, 활성화된(is_active=1) 쿠폰 정책만 보여줍니다.
     */
    public String handleBalance(String data) {
        try {
            String userId = ServiceUtils.parseData(data).get("TOKEN").split("-")[2];

            String query =
                    "SELECT uc.coupon_ownership_id as 'ID', " +
                            "CONCAT(FORMAT(cp.coupon_price, 0), '원권') as '종류', " +
                            "CONCAT(FORMAT(uc.quantity, 0), '장') as '보유수량', " +
                            "uc.expire_date as '만료일' " + // 만료일 정보 추가
                            "FROM UserCoupon uc " +
                            "JOIN CouponPolicy cp ON uc.policy_id = cp.policy_id " +
                            "WHERE uc.user_id = " + userId + " AND uc.quantity > 0 AND uc.check_valid = 1 AND uc.expire_date >= CURDATE()";

            return dbManager.executeQuery(query);
        } catch (Exception e) {
            return "Error";
        }
    }

    public String getBuyableCoupons(String data) {
        try {
            // is_active = 1 인 것만 조회
            String query = "SELECT policy_id as 'ID', " +
                    "CONCAT(FORMAT(coupon_price, 0), '원') as '가격', " +
                    "CONCAT(expire_day, '일') as '유효기간' " +
                    "FROM CouponPolicy WHERE is_active = 1 ORDER BY coupon_price ASC";

            String result = dbManager.executeQuery(query);
            if (result == null || result.trim().isEmpty() || result.split("\n").length <= 1) {
                return "현재 구매 가능한 쿠폰이 없습니다.";
            }
            return "[구매 가능 쿠폰 목록]\n" + result;
        } catch (Exception e) { return "Error: " + e.getMessage(); }
    }

    /**
     * 🌟 [수정] '목록 조회'와 '신규 추가' 기능을 모두 처리하도록 로직 확장
     *
     * @param data "LIST_POLICIES" 또는 "ADD_POLICY|가격|유효기간" 형식의 문자열
     */
    /**
     * 🌟 [수정] 동일한 정책(가격+기간)이 존재하면 '재활용'하고, 없으면 '신규 생성'하는 로직 적용
     */
    public String handlePolicy(String data) {
        try {
            String[] parts = data.split("\\|");
            String action = parts[0].toUpperCase();

            switch(action) {
                case "LIST_POLICIES":
                    String query = "SELECT policy_id as 'ID', FORMAT(coupon_price, 0) as '가격', expire_day as '유효기간(일)', " +
                            "CASE WHEN is_active = 1 THEN '활성' ELSE '비활성' END as '상태' " +
                            "FROM CouponPolicy ORDER BY is_active DESC, coupon_price ASC";
                    String result = dbManager.executeQuery(query);
                    if (result == null || result.trim().isEmpty() || result.split("\n").length <= 1) {
                        return "등록된 쿠폰 정책이 없습니다.";
                    }
                    return "[쿠폰 정책 목록]\n" + result;

                case "ADD_POLICY":
                    if (parts.length < 3) {
                        return "Error: 잘못된 요청 형식입니다. (ADD_POLICY|가격|유효기간)";
                    }
                    String price = parts[1];
                    String expireDay = parts[2];

                    // 1. 동일한 조건(가격 & 기간)의 정책이 존재하는지 ID 조회
                    String checkQuery = String.format("SELECT policy_id FROM CouponPolicy WHERE coupon_price = %s AND expire_day = %s", price, expireDay);
                    String checkResult = dbManager.executeQuery(checkQuery);

                    // DBManager 응답에서 ID 추출 (헤더 제외하고 숫자만 찾음)
                    String existingId = null;
                    if (checkResult != null) {
                        String[] lines = checkResult.trim().split("\n");
                        for (String line : lines) {
                            if (line.matches("\\d+")) { // 숫자로만 된 줄을 찾음
                                existingId = line;
                                break;
                            }
                        }
                    }

                    // 2. 해당 가격대의 '모든' 정책을 일단 비활성화 (교통정리)
                    String disableAllQuery = String.format("UPDATE CouponPolicy SET is_active = 0 WHERE coupon_price = %s", price);
                    dbManager.executeQuery(disableAllQuery);

                    if (existingId != null) {
                        // [A] 기존 정책 재활용: 찾은 ID를 다시 활성화 (생성일도 갱신하여 최신처럼 보이게 함)
                        String reactivateQuery = String.format("UPDATE CouponPolicy SET is_active = 1, created_at = NOW() WHERE policy_id = %s", existingId);
                        dbManager.executeQuery(reactivateQuery);
                        return "SUCCESS: 기존에 존재하던 정책(ID: " + existingId + ")을 찾아 다시 활성화했습니다.";
                    } else {
                        // [B] 신규 생성: 없으므로 새로 INSERT
                        String insertQuery = String.format("INSERT INTO CouponPolicy (coupon_price, expire_day, is_active, created_at) VALUES (%s, %s, 1, NOW())", price, expireDay);
                        int newPolicyId = dbManager.executeInsertAndGetId(insertQuery);
                        if (newPolicyId != -1) {
                            return "SUCCESS: 새로운 쿠폰 정책이 등록되었습니다 (ID: " + newPolicyId + ").";
                        } else {
                            return "Error: 쿠폰 정책 등록 실패";
                        }
                    }

                default:
                    return "Error: 알 수 없는 쿠폰 관리 요청입니다.";
            }
        } catch (Exception e) {
            return "Error: DB 처리 중 오류 발생 - " + e.getMessage();
        }
    }
}
// ▲▲▲▲▲▲▲▲▲▲ 여기까지 교체 ▲▲▲▲▲▲▲▲▲▲

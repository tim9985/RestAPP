package org.example.server;

import java.util.HashMap;
import java.util.Map;

/**
 * ServiceUtils 클래스
 *
 * [목적]
 * - 서비스 계층에서 공통으로 사용하는 유틸리티 메서드를 제공합니다.
 * - 현재는 문자열 파싱 기능만 포함되어 있습니다.
 *
 * [주요 기능]
 * - 프로토콜 데이터 파싱: "KEY:VALUE KEY2:VALUE2" 형식의 문자열을 Map으로 변환
 *
 * [사용 위치]
 * - AuthService, MenuService, OrderService, AdminService, CouponService 등 모든 서비스 계층
 */
public class ServiceUtils {

    /**
     * parseData 메서드: 프로토콜 데이터 문자열을 파싱하여 Map으로 변환
     *
     * [목적]
     * - TlvPacket의 value 필드에 담긴 "KEY:VALUE" 형식의 문자열을 파싱합니다.
     * - 여러 개의 키-값 쌍이 공백으로 구분되어 있을 때 이를 분리하여 Map에 저장합니다.
     *
     * [입력 형식]
     * - "KEY1:VALUE1 KEY2:VALUE2 KEY3:VALUE3" (공백으로 구분)
     * - 예: "TOKEN:TOKEN-STUDENT-1-1234567890 RESTAURANT:STUDENT DATE:2025-12-11 TIME:ALL"
     *
     * [동작 과정]
     * 1. 입력 문자열을 공백 기준으로 분리 (split("\\s+"))
     * 2. 각 토큰을 ':' 기준으로 KEY와 VALUE로 분리 (split(":", 2))
     * 3. KEY를 대문자로 변환하여 Map에 저장
     * 4. VALUE에 ':' 문자가 포함되어도 올바르게 처리 (split의 두 번째 인자로 2 지정)
     *
     * @param data 파싱할 문자열 (예: "ID:user1 PWD:pass123")
     * @return 파싱된 결과를 담은 Map<String, String>
     *         - Key: 대문자로 변환된 필드명 (예: "ID", "PWD", "TOKEN")
     *         - Value: 해당 필드의 값 (예: "user1", "pass123")
     *         - 입력이 null이거나 비어있으면 빈 Map 반환
     *
     * [사용 예시]
     * <pre>
     * String data = "TOKEN:TOKEN-STUDENT-1 RESTAURANT:STUDENT DATE:2025-12-11";
     * Map<String, String> params = ServiceUtils.parseData(data);
     * String token = params.get("TOKEN");        // "TOKEN-STUDENT-1"
     * String restaurant = params.get("RESTAURANT"); // "STUDENT"
     * String date = params.get("DATE");          // "2025-12-11"
     * </pre>
     *
     * [호출 위치]
     * - AuthService.handleLogin(): 로그인 정보 추출 (ID, PWD)
     * - MenuService.handleMenuList(): 메뉴 조회 조건 추출 (TOKEN, RESTAURANT, DATE, TIME)
     * - OrderService.handleOrder(): 주문 정보 추출 (TOKEN, SCHEDULE, QTY)
     * - OrderService.handlePayment(): 결제 정보 추출 (TOKEN, METHOD, ORDER, COUPON)
     * - CouponService.handlePurchase(): 쿠폰 구매 정보 추출 (TOKEN, POLICY, COUNT)
     * - 기타 모든 서비스에서 요청 데이터 파싱 시 사용
     *
     * [참고]
     * - VALUE에 콜론(:)이 포함된 경우를 대비해 split(":", 2) 사용
     *   → "URL:http://example.com:8080"를 파싱하면
     *      KEY = "URL", VALUE = "http://example.com:8080"로 정상 처리
     * - KEY는 항상 대문자로 변환되므로 대소문자 구분 없이 접근 가능
     *   → params.get("token"), params.get("TOKEN") 모두 동일하게 동작하지 않음
     *   → 반드시 대문자로 조회해야 함: params.get("TOKEN")
     */
    public static Map<String, String> parseData(String data) {
        Map<String, String> params = new HashMap<>();

        // null 또는 빈 문자열 처리: 빈 Map 반환
        if (data == null || data.trim().isEmpty()) {
            return params;
        }

        // 1. 공백 기준으로 문자열 분리 ("\\s+"는 연속된 공백도 하나로 처리)
        String[] pairs = data.split("\\s+");

        // 2. 각 "KEY:VALUE" 쌍을 분리하여 Map에 저장
        for (String pair : pairs) {
            // ':' 기준으로 최대 2개로 분리 (VALUE에 ':'가 있어도 안전)
            String[] parts = pair.split(":", 2);

            if (parts.length == 2) {
                // KEY는 대문자로 변환하여 저장
                params.put(parts[0].toUpperCase(), parts[1]);
            }
            // parts.length가 1이면 (':'가 없는 경우) 무시하고 다음 pair 처리
        }

        return params;
    }
}

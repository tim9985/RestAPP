package org.example;

public class Protocol {

    // ============================================================
    // [0x00 ~ 0x0F] 시스템 및 인증 (System & Auth)
    // ============================================================
    public static final byte TYPE_ERROR             = (byte) 0x00; // 에러 응답 (Value: 에러 메시지 String)
    public static final byte TYPE_LOGIN_REQ         = (byte) 0x01; // 로그인 요청 (Value: "ID PW")
    public static final byte TYPE_LOGIN_RES         = (byte) 0x02; // 로그인 응답 (Value: "SUCCESS [ROLE] [TOKEN]")
    public static final byte TYPE_SUCCESS_RES       = (byte) 0x03; // 단순 성공 응답 (Value: "OK" or 메시지)
    public static final byte TYPE_LOGOUT_REQ        = (byte) 0x04;
    public static final byte TYPE_LOGOUT_RES        = (byte) 0x05;

    // ============================================================
    // [0x10 ~ 0x1F] 사용자 - 메뉴 및 이미지 (User - Menu & Image)
    // ============================================================
    // 1.1 메뉴 조회
    public static final byte TYPE_MENU_LIST_REQ     = (byte) 0x10; // 요청 (Value: "STUDENT" / "FACULTY" / "SNACK")
    public static final byte TYPE_MENU_LIST_RES     = (byte) 0x11; // 응답 (Value: 메뉴 목록 JSON String)

    // 1.2 메뉴 사진 다운로드
    public static final byte TYPE_IMG_DOWN_REQ      = (byte) 0x12; // 요청 (Value: 메뉴ID String)
    public static final byte TYPE_IMG_DOWN_RES      = (byte) 0x13; // 응답 (Value: 이미지 파일 Binary byte[])

    // ============================================================
    // [0x20 ~ 0x2F] 사용자 - 주문 및 결제 (User - Order & Pay)
    // ============================================================
    // 주문 생성 (장바구니 -> 주문)
    public static final byte TYPE_ORDER_REQ         = (byte) 0x20; // 요청 (Value: 주문 정보 JSON)
    public static final byte TYPE_ORDER_RES         = (byte) 0x21; // 응답 (Value: 주문 결과 String)

    // 1.3 결제 방법 선택 (카드/쿠폰)
    public static final byte TYPE_PAYMENT_REQ       = (byte) 0x22; // 요청 (Value: 결제 정보 JSON {"orderId":.., "method":..})
    public static final byte TYPE_PAYMENT_RES       = (byte) 0x23; // 응답 (Value: 결제 결과 String)

    // 1.4 & 2.6 주문 내역 조회
    public static final byte TYPE_ORDER_HIST_REQ    = (byte) 0x24; // 요청 (Value: UserID String)
    public static final byte TYPE_ORDER_HIST_RES    = (byte) 0x25; // 응답 (Value: 주문 내역 목록 String)

    // 1.4 & 2.6 결제 내역 조회
    public static final byte TYPE_PAY_HIST_REQ      = (byte) 0x26; // 요청 (Value: UserID String)
    public static final byte TYPE_PAY_HIST_RES      = (byte) 0x27; // 응답 (Value: 결제 내역 목록 String)

    // ------------------------------------------------------------
    // 🌟 추가: 사용자 범용 요청/응답 (쿠폰 조회/구매, 전체 주문 내역 조회 등)
    // ------------------------------------------------------------
    public static final byte TYPE_GENERAL_REQ       = (byte) 0x28; // 요청 (Value: 액션 타입 + 데이터. 예: "COUPON_LIST TOKEN:...")
    public static final byte TYPE_GENERAL_RES       = (byte) 0x29; // 응답 (Value: 결과 메시지/목록)


    // ------------------------------------------------------------
    // [0x30 ~ 0x4F] 관리자 기능
    // ------------------------------------------------------------
    public static final byte TYPE_ADMIN_REQ         = (byte) 0x30; // 관리자 가이드/기본 요청

    // 2.1 & 2.3 메뉴 등록/수정 및 가격 설정
    public static final byte TYPE_ADMIN_MENU_REQ    = (byte) 0x31; // 요청 (Value: 메뉴/가격 정보 JSON)

    // 2.2 메뉴 사진 업로드 (바이너리 전송)
    public static final byte TYPE_ADMIN_IMG_UPLOAD  = (byte) 0x32; // 요청 (Value: [메뉴ID 4byte] + [이미지 Binary])

    // ============================================================
    // [0x40 ~ 0x4F] 관리자 - 정책 및 통계 (Admin - Policy & Stats)
    // ============================================================
    // 2.4 쿠폰 정책 관리
    public static final byte TYPE_ADMIN_COUPON_REQ  = (byte) 0x40; // 요청 (Value: 쿠폰 정책 JSON)

    // 2.5 결제 처리 (관리자 확인용 - 필요 시 사용)
    public static final byte TYPE_ADMIN_PAY_CHECK   = (byte) 0x41; // 요청

    // 2.7 매출 현황 및 식당별 이용 현황
    public static final byte TYPE_ADMIN_STATS_REQ   = (byte) 0x42; // 요청 (Value: "SALES" / "VISITOR" / "ORDER_LIST")
    public static final byte TYPE_ADMIN_STATS_RES   = (byte) 0x43; // 응답 (Value: 통계 결과 String)

    // 🌟 [추가] 관리자 전체 주문 내역 조회
    public static final byte TYPE_ADMIN_ALL_ORDER_REQ = (byte) 0x44;
    public static final byte TYPE_ADMIN_ALL_ORDER_RES = (byte) 0x45;
    
    // 🌟 [추가] 관리자 전체 결제 내역 조회
    public static final byte TYPE_ADMIN_ALL_PAYMENT_REQ = (byte) 0x46;
    public static final byte TYPE_ADMIN_ALL_PAYMENT_RES = (byte) 0x47;

    // ============================================================
    // 🌟 [0x50 ~ 0x5F] UI 텍스트 관리 (Server-Side UI)
    // ============================================================
    public static final byte TYPE_UI_REQ            = (byte) 0x50; // 요청 (Value: State 번호 String)
    public static final byte TYPE_UI_RES            = (byte) 0x51; // 응답 (Value: 출력할 텍스트 String)
}
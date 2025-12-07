package org.example;

public class Protocol {
    // ============= 요청(Request) 타입 =============
    public static final byte TYPE_LOGIN_REQ         = 1;   // 로그인 요청
    public static final byte TYPE_MENU_LIST_REQ     = 2;   // 메뉴 조회 요청
    public static final byte TYPE_ORDER_REQ         = 3;   // 주문 요청
    public static final byte TYPE_PAYMENT_REQ       = 4;   // 결제 요청
    public static final byte TYPE_ADMIN_MENU_REQ    = 5;   // 관리자 메뉴 관리
    public static final byte TYPE_ADMIN_STATS_REQ   = 6;   // 관리자 통계 요청

    // ============= 응답(Response) 타입 =============
    public static final byte TYPE_LOGIN_RES         = 101; // 로그인 응답
    public static final byte TYPE_MENU_LIST_RES     = 102; // 메뉴 조회 응답
    public static final byte TYPE_ORDER_RES         = 103; // 주문 응답
    public static final byte TYPE_PAYMENT_RES       = 104; // 결제 응답
    public static final byte TYPE_ADMIN_MENU_RES    = 105; // 관리자 메뉴 응답
    public static final byte TYPE_ADMIN_STATS_RES   = 106; // 관리자 통계 응답

    // ============= 기타 =============
    public static final byte TYPE_SUCCESS_RES       = (byte) 200; // 일반 성공
    public static final byte TYPE_ERROR             = (byte) 255; // 오류
}


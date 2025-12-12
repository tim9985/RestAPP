package org.example;

/**
 * Protocol 클래스
 *
 * [목적]
 * - 클라이언트와 서버 간의 통신에 사용되는 모든 프로토콜 타입(메시지 종류)을 정의합니다.
 * - TLV(Type-Length-Value) 패킷 구조에서 'Type' 필드에 해당하는 1바이트 상수들의 집합입니다.
 * - 각 기능별로 0x00~0x5F 영역으로 구분되어 체계적으로 관리됩니다.
 *
 * [구조]
 * - 0x00~0x0F: 시스템 및 인증 관련 (로그인, 로그아웃, 에러 응답 등)
 * - 0x10~0x1F: 사용자 메뉴 조회 및 이미지 다운로드
 * - 0x20~0x2F: 사용자 주문 및 결제 처리
 * - 0x30~0x4F: 관리자 메뉴 관리 및 정책 설정
 * - 0x50~0x5F: UI 텍스트 관리 (서버 주도 UI)
 *
 * [사용 방법]
 * - TlvPacket 객체 생성 시 type 필드에 이 클래스의 상수를 사용합니다.
 * - 예: new TlvPacket(Protocol.TYPE_LOGIN_REQ, "ID:user1 PWD:pass123")
 */
public class Protocol {

    // ============================================================
    // [0x00 ~ 0x0F] 시스템 및 인증 (System & Auth)
    // ============================================================

    /**
     * TYPE_ERROR: 서버에서 오류 발생 시 클라이언트에 전송하는 응답
     * - Value 형식: "Error: [오류 메시지]" (String)
     * - 사용 예: 잘못된 요청, DB 오류, 권한 없음 등
     */
    public static final byte TYPE_ERROR             = (byte) 0x00;

    /**
     * TYPE_LOGIN_REQ: 클라이언트가 서버에 로그인 요청을 보낼 때 사용
     * - Value 형식: "ID:[아이디] PWD:[비밀번호]" (String)
     * - 처리 위치: MiddleServer.java (case TYPE_LOGIN_REQ) → AuthService.handleLogin()
     */
    public static final byte TYPE_LOGIN_REQ         = (byte) 0x01;

    /**
     * TYPE_LOGIN_RES: 서버가 클라이언트에게 로그인 결과를 응답할 때 사용
     * - Value 형식: "LOGIN_SUCCESS ROLE:[권한] TOKEN:[인증토큰]" (String)
     * - 성공 시: 사용자 권한(STUDENT/FACULTY/ADMIN)과 세션 토큰 포함
     * - 실패 시: "LOGIN_FAIL: [사유]" 형식
     */
    public static final byte TYPE_LOGIN_RES         = (byte) 0x02;

    /**
     * TYPE_SUCCESS_RES: 일반적인 성공 응답 (범용)
     * - Value 형식: "SUCCESS: [메시지]" 또는 "OK" (String)
     * - 사용 예: 메뉴 등록 완료, 주문 취소 완료 등
     */
    public static final byte TYPE_SUCCESS_RES       = (byte) 0x03;

    /**
     * TYPE_LOGOUT_REQ: 클라이언트가 로그아웃 요청을 보낼 때 사용
     * - Value 형식: "TOKEN:[인증토큰]" (String)
     * - 처리 위치: AuthService.handleLogout()
     */
    public static final byte TYPE_LOGOUT_REQ        = (byte) 0x04;

    /**
     * TYPE_LOGOUT_RES: 서버가 로그아웃 완료를 응답할 때 사용
     * - Value 형식: "LOGOUT_SUCCESS" (String)
     */
    public static final byte TYPE_LOGOUT_RES        = (byte) 0x05;

    // ============================================================
    // [0x10 ~ 0x1F] 사용자 - 메뉴 및 이미지 (User - Menu & Image)
    // ============================================================

    /**
     * TYPE_MENU_LIST_REQ: 식당 메뉴 목록을 조회하는 요청
     * - Value 형식: "TOKEN:[토큰] RESTAURANT:[식당종류] DATE:[날짜] TIME:[시간대]" (String)
     * - RESTAURANT: STUDENT(학생식당), FACULTY(교직원식당), SNACK(분식당)
     * - TIME: BREAKFAST(아침), LUNCH(점심), DINNER(저녁), ALL(전체)
     * - 처리 위치: MenuService.handleMenuList()
     * - 권한에 따라 보이는 가격이 다름 (학생가, 교직원가, 기본가)
     */
    public static final byte TYPE_MENU_LIST_REQ     = (byte) 0x10;

    /**
     * TYPE_MENU_LIST_RES: 메뉴 목록 조회 결과를 응답
     * - Value 형식: 표 형태의 텍스트 (ID, 날짜, 시간, 메뉴명, 가격 등)
     * - 조회 결과가 없으면 "안내: 해당 날짜에 식단이 없습니다." 반환
     */
    public static final byte TYPE_MENU_LIST_RES     = (byte) 0x11;

    /**
     * TYPE_IMG_DOWN_REQ: 특정 메뉴의 이미지를 다운로드하는 요청
     * - Value 형식: "MENU:[메뉴ID]" (String)
     * - 처리 위치: MenuService.handleImageDownload()
     * - DB의 MenuImage 테이블에서 BLOB 형태로 저장된 이미지 조회
     */
    public static final byte TYPE_IMG_DOWN_REQ      = (byte) 0x12;

    /**
     * TYPE_IMG_DOWN_RES: 메뉴 이미지 데이터를 응답
     * - Value 형식: byte[] (바이너리 이미지 데이터)
     * - 이미지가 없으면 빈 배열(byte[0]) 반환
     * - 클라이언트는 이를 파일로 저장하여 사용
     */
    public static final byte TYPE_IMG_DOWN_RES      = (byte) 0x13;

    // ============================================================
    // [0x20 ~ 0x2F] 사용자 - 주문 및 결제 (User - Order & Pay)
    // ============================================================

    /**
     * TYPE_ORDER_REQ: 새로운 주문을 생성하는 요청
     * - Value 형식: "TOKEN:[토큰] SCHEDULE:[스케줄ID] QTY:[수량]" (String)
     * - 처리 위치: OrderService.handleOrder()
     * - 주문 테이블(Order)과 주문 항목(OrderItem)에 데이터 삽입
     * - 사용자 권한에 따라 학생가 또는 교직원가로 계산
     * - 당일 제공되는 메뉴만 주문 가능 (serving_date = CURDATE() 검증)
     */
    public static final byte TYPE_ORDER_REQ         = (byte) 0x20;

    /**
     * TYPE_ORDER_RES: 주문 생성 결과를 응답
     * - Value 형식: "ORDER_SUCCESS ORDER_ID:[주문ID] TOTAL_AMOUNT:[총금액]" (String)
     * - 실패 시: "Error: [사유]" (예: 메뉴 없음, 날짜 불일치 등)
     */
    public static final byte TYPE_ORDER_RES         = (byte) 0x21;

    /**
     * TYPE_PAYMENT_REQ: 주문에 대한 결제를 처리하는 요청
     * - Value 형식 (카드): "TOKEN:[토큰] METHOD:CARD ORDER:[주문ID]"
     * - Value 형식 (쿠폰): "TOKEN:[토큰] METHOD:COUPON ORDER:[주문ID] COUPON:[쿠폰ID]"
     * - Value 형식 (복합): "TOKEN:[토큰] METHOD:MIXED ORDER:[주문ID] COUPON:[쿠폰ID]"
     * - Value 형식 (조회): "TOKEN:[토큰] METHOD:SELECT ORDER:[주문ID]"
     * - 처리 위치: OrderService.handlePayment()
     * - METHOD에 따라 processCard/processCoupon/processMixed/getOrderStatus 분기
     */
    public static final byte TYPE_PAYMENT_REQ       = (byte) 0x22;

    /**
     * TYPE_PAYMENT_RES: 결제 처리 결과를 응답
     * - Value 형식: "PAYMENT_COMPLETE ORDER_ID:[주문ID] MESSAGE:[메시지]" (String)
     * - 실패 시: "Error: [사유]" (예: 쿠폰 부족, 금액 불일치 등)
     */
    public static final byte TYPE_PAYMENT_RES       = (byte) 0x23;

    /**
     * TYPE_ORDER_HIST_REQ: 사용자의 주문 내역을 조회하는 요청
     * - Value 형식: "TOKEN:[토큰]" (String)
     * - 처리 위치: OrderService.handleOrderHistory()
     * - 최근 10건의 주문 내역 반환 (주문번호, 식당, 일시, 금액, 상태)
     */
    public static final byte TYPE_ORDER_HIST_REQ    = (byte) 0x24;

    /**
     * TYPE_ORDER_HIST_RES: 주문 내역 조회 결과를 응답
     * - Value 형식: 표 형태의 텍스트 (주문번호, 식당, 주문일시, 총금액, 주문상태)
     * - 주문 상태: 결제대기(pending), 완료(completed), 취소(cancelled)
     */
    public static final byte TYPE_ORDER_HIST_RES    = (byte) 0x25;

    /**
     * TYPE_PAY_HIST_REQ: 사용자의 결제 내역을 조회하는 요청
     * - Value 형식: "TOKEN:[토큰]" (String)
     * - 처리 위치: OrderService.handlePaymentHistory()
     * - 최근 10건의 결제 내역 반환 (결제일시, 수단, 금액, 비고)
     */
    public static final byte TYPE_PAY_HIST_REQ      = (byte) 0x26;

    /**
     * TYPE_PAY_HIST_RES: 결제 내역 조회 결과를 응답
     * - Value 형식: 표 형태의 텍스트 (결제일시, 결제수단, 결제금액, 비고)
     * - 복합 결제 시 추가 결제액(additional_charge)이 비고 란에 표시됨
     */
    public static final byte TYPE_PAY_HIST_RES      = (byte) 0x27;

    /**
     * TYPE_GENERAL_REQ: 범용 요청 (여러 기능을 하나의 타입으로 처리)
     * - Value 형식: "[액션키워드] [파라미터들]" (String)
     * - 지원 액션:
     *   - "ORDER_LIST TOKEN:[토큰]": 전체 주문 내역 조회
     *   - "COUPON_LIST TOKEN:[토큰]": 보유 쿠폰 조회
     *   - "GET_BUYABLE_COUPONS": 구매 가능 쿠폰 목록 조회
     *   - "COUPON_BUY TOKEN:[토큰] POLICY:[정책ID] COUNT:[수량]": 쿠폰 구매
     *   - "ORDER_CANCEL ORDER:[주문ID]": 주문 취소 (결제 대기 중인 주문만)
     * - 처리 위치: MiddleServer.java에서 액션에 따라 적절한 서비스로 분기
     */
    public static final byte TYPE_GENERAL_REQ       = (byte) 0x28;

    /**
     * TYPE_GENERAL_RES: 범용 요청에 대한 응답
     * - Value 형식: 액션에 따라 다양한 형태의 텍스트 (String)
     * - 쿠폰 목록, 구매 결과, 주문 취소 결과 등
     */
    public static final byte TYPE_GENERAL_RES       = (byte) 0x29;


    // ------------------------------------------------------------
    // [0x30 ~ 0x4F] 관리자 기능
    // ------------------------------------------------------------

    /**
     * TYPE_ADMIN_REQ: 관리자 메뉴 가이드 또는 기본 관리자 요청
     * - Value 형식: "ADMIN_PRICE SET|[학기]|[인상/인하 금액]" 등
     * - 처리 위치: RequestDispatcher.getAdminGuide() 또는 AdminService.handleAdminPriceSet()
     * - 학기별 가격 조정 기능 지원
     */
    public static final byte TYPE_ADMIN_REQ         = (byte) 0x30;

    /**
     * TYPE_ADMIN_MENU_REQ: 관리자의 메뉴 등록/수정/삭제/조회 요청
     * - Value 형식 (등록): "ADD|[식당ID]|[시간대]|[날짜]|[메뉴명]|[기본가]|[학생가]|[교직원가]|[학기]|[구성품]"
     * - Value 형식 (수정): "UPDATE|[메뉴ID]|[식당ID]|...(등록과 동일 항목)"
     * - Value 형식 (삭제): "DELETE|[메뉴ID]" (실제로는 is_available=0으로 비활성화)
     * - Value 형식 (조회): "LIST_BY_REST|[식당ID]"
     * - Value 형식 (CSV업로드): "UPLOAD|[식당ID]|[CSV데이터]"
     * - Value 형식 (CSV다운로드): "GET_CSV|[식당ID]"
     * - 처리 위치: AdminService.handleMenuUpdate()
     * - 운영 시간 검증 (OperatingHours 테이블 기준)
     */
    public static final byte TYPE_ADMIN_MENU_REQ    = (byte) 0x31;

    /**
     * TYPE_ADMIN_IMG_UPLOAD: 관리자가 메뉴 이미지를 업로드하는 요청
     * - Value 형식: [메뉴ID 4바이트] + [이미지 바이너리 데이터]
     * - 처리 위치: AdminService.handleImageUpload()
     * - MenuImage 테이블에 BLOB으로 저장, 중복 시 기존 이미지 덮어쓰기
     */
    public static final byte TYPE_ADMIN_IMG_UPLOAD  = (byte) 0x32;

    // ============================================================
    // [0x40 ~ 0x4F] 관리자 - 정책 및 통계 (Admin - Policy & Stats)
    // ============================================================

    /**
     * TYPE_ADMIN_COUPON_REQ: 쿠폰 정책 관리 요청
     * - Value 형식 (목록조회): "LIST_POLICIES"
     * - Value 형식 (신규등록): "ADD_POLICY|[가격]|[유효기간(일)]"
     * - 처리 위치: CouponService.handlePolicy()
     * - 동일 가격대의 기존 정책은 비활성화하고, 새 정책을 활성화하는 방식
     */
    public static final byte TYPE_ADMIN_COUPON_REQ  = (byte) 0x40;

    /**
     * TYPE_ADMIN_PAY_CHECK: 관리자가 특정 주문의 결제 상태를 확인하는 요청
     * - Value 형식: "[주문ID]" (String)
     * - 처리 위치: OrderService.handlePayment() → getOrderStatus()
     * - 실무에서는 거의 사용되지 않음 (필요 시 활성화)
     */
    public static final byte TYPE_ADMIN_PAY_CHECK   = (byte) 0x41;

    /**
     * TYPE_ADMIN_STATS_REQ: 관리자가 매출 및 통계를 조회하는 요청
     * - Value 형식 (월별): "STATS_BY_MONTH|[YYYY-MM]"
     * - Value 형식 (학기별): "STATS_BY_SEMESTER|[YYYY-S]"
     * - Value 형식 (식당별): "STATS_BY_RESTAURANT|[식당ID]"
     * - Value 형식 (시간대별): "STATS_BY_TIME_USAGE|[식당ID]|[YYYY-MM-DD]"
     * - Value 형식 (전체매출): "SALES"
     * - 처리 위치: AdminService.handleReport()
     * - 조회 조건에 따라 동적 SQL 생성하여 집계 결과 반환
     */
    public static final byte TYPE_ADMIN_STATS_REQ   = (byte) 0x42;

    /**
     * TYPE_ADMIN_STATS_RES: 매출 및 통계 조회 결과를 응답
     * - Value 형식: 표 형태의 텍스트 (식당, 메뉴명, 판매수량, 금액 등)
     * - 마지막 줄에 총 매출액 표시
     */
    public static final byte TYPE_ADMIN_STATS_RES   = (byte) 0x43;

    /**
     * TYPE_ADMIN_ALL_ORDER_REQ: 관리자가 전체 사용자의 주문 내역을 조회하는 요청
     * - Value 형식: 빈 문자열 또는 "" (String)
     * - 처리 위치: AdminService.handleAllOrderHistory()
     * - 최근 100건의 주문 내역 반환 (주문ID, 사용자ID, 주문메뉴, 시간, 상태, 금액, 결제수단)
     */
    public static final byte TYPE_ADMIN_ALL_ORDER_REQ = (byte) 0x44;

    /**
     * TYPE_ADMIN_ALL_ORDER_RES: 전체 주문 내역 조회 결과를 응답
     * - Value 형식: 표 형태의 텍스트
     */
    public static final byte TYPE_ADMIN_ALL_ORDER_RES = (byte) 0x45;

    /**
     * TYPE_ADMIN_ALL_PAYMENT_REQ: 관리자가 전체 결제 내역을 조회하는 요청
     * - Value 형식: 빈 문자열 또는 "" (String)
     * - 처리 위치: AdminService.handleAllPaymentHistory()
     * - 최근 100건의 결제 내역 반환 (결제ID, 주문ID, 쿠폰ID, 결제수단, 총액, 결제액, 일시, 상태)
     */
    public static final byte TYPE_ADMIN_ALL_PAYMENT_REQ = (byte) 0x46;

    /**
     * TYPE_ADMIN_ALL_PAYMENT_RES: 전체 결제 내역 조회 결과를 응답
     * - Value 형식: 표 형태의 텍스트
     */
    public static final byte TYPE_ADMIN_ALL_PAYMENT_RES = (byte) 0x47;

    // ============================================================
    // [0x50 ~ 0x5F] UI 텍스트 관리 (Server-Side UI)
    // ============================================================

    /**
     * TYPE_UI_REQ: 클라이언트의 현재 메뉴 상태(menuState)에 맞는 안내 텍스트를 요청
     * - Value 형식: "[상태번호]" (String, 예: "1", "50", "124" 등)
     * - 처리 위치: RequestDispatcher.handleUiRequest()
     * - 클라이언트는 사용자 입력을 받기 전에 이 요청을 보내 프롬프트 텍스트를 받아옴
     * - 서버 주도 UI 방식: 클라이언트는 상태만 관리하고, 실제 텍스트는 서버에서 제공
     */
    public static final byte TYPE_UI_REQ            = (byte) 0x50;

    /**
     * TYPE_UI_RES: 상태에 맞는 안내 텍스트를 응답
     * - Value 형식: "📖 [조회] 식당 (1.학생 2.교직원 3.분식) > " 등 (String)
     * - 상태 번호에 따라 각기 다른 프롬프트 메시지 반환
     * - 예시: 상태 1 → 메뉴 조회, 상태 50 → 메뉴 등록 시작 단계
     */
    public static final byte TYPE_UI_RES            = (byte) 0x51;
}
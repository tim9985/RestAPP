package org.example.server;

/**
 * RequestDispatcher 클래스
 *
 * [목적]
 * - MiddleServer로부터 받은 클라이언트 요청을 적절한 서비스로 라우팅(분배)합니다.
 * - 모든 서비스 객체를 생성하고 관리하는 중앙 집중식 디스패처 역할을 수행합니다.
 *
 * [아키텍처]
 * MiddleServer → RequestDispatcher → 서비스 계층 (Auth/Menu/Order/Admin/Coupon) → DbManager
 *
 * [관리하는 서비스]
 * 1. AuthService: 로그인/로그아웃
 * 2. MenuService: 메뉴 조회, 이미지 다운로드
 * 3. OrderService: 주문 생성, 결제, 내역 조회
 * 4. AdminService: 관리자 메뉴 관리, 매출 통계
 * 5. CouponService: 쿠폰 구매, 잔액 조회, 정책 관리
 */
public class RequestDispatcher {
    /** authService: 사용자 인증 처리 */
    private final AuthService authService;

    /** menuService: 메뉴 관련 처리 */
    private final MenuService menuService;

    /** orderService: 주문 및 결제 처리 */
    private final OrderService orderService;

    /** adminService: 관리자 기능 처리 */
    private final AdminService adminService;

    /** couponService: 쿠폰 관련 처리 */
    private final CouponService couponService;

    /**
     * 생성자: 모든 서비스 객체 초기화
     * - 하나의 DbManager를 생성하여 모든 서비스에서 공유
     * - 각 서비스에 DbManager를 의존성 주입
     */
    public RequestDispatcher() {
        DbManager dbManager = new DbManager();
        this.authService = new AuthService(dbManager);
        this.menuService = new MenuService(dbManager);
        this.orderService = new OrderService(dbManager);
        this.adminService = new AdminService(dbManager);
        this.couponService = new CouponService(dbManager);
    }

    // ============================================================
    // 인증 관련 메서드
    // ============================================================

    /** handleLogin: 로그인 요청을 AuthService로 전달 */
    public String handleLogin(String data) { return authService.handleLogin(data); }

    /** handleLogout: 로그아웃 요청을 AuthService로 전달 */
    public String handleLogout(String data) { return authService.handleLogout(data); }

    // ============================================================
    // 메뉴 관련 메서드
    // ============================================================

    /** handleMenuList: 메뉴 목록 조회 요청을 MenuService로 전달 */
    public String handleMenuList(String data) { return menuService.handleMenuList(data); }

    /** handleImageDownload: 이미지 다운로드 요청을 MenuService로 전달 */
    public byte[] handleImageDownload(String data) { return menuService.handleImageDownload(data); }

    // ============================================================
    // 주문 및 결제 관련 메서드
    // ============================================================

    /** handleOrder: 주문 생성 요청을 OrderService로 전달 */
    public String handleOrder(String data) { return orderService.handleOrder(data); }

    /** handlePayment: 결제 처리 요청을 OrderService로 전달 */
    public String handlePayment(String data) { return orderService.handlePayment(data); }

    /** handleOrderHistory: 주문 내역 조회 요청을 OrderService로 전달 */
    public String handleOrderHistory(String data) { return orderService.handleOrderHistory(data); }

    /** handlePaymentHistory: 결제 내역 조회 요청을 OrderService로 전달 */
    public String handlePaymentHistory(String data) { return orderService.handlePaymentHistory(data); }

    /** handleOrderCancel: 주문 취소 요청을 OrderService로 전달 */
    public String handleOrderCancel(String data) { return orderService.cancelOrder(data); }

    // ============================================================
    // 쿠폰 관련 메서드
    // ============================================================

    /** handleCouponPurchase: 쿠폰 구매 요청을 CouponService로 전달 */
    public String handleCouponPurchase(String data) { return couponService.handlePurchase(data); }

    /** handleCouponBalance: 쿠폰 잔액 조회 요청을 CouponService로 전달 */
    public String handleCouponBalance(String data) { return couponService.handleBalance(data); }

    /** handleBuyableCoupons: 구매 가능 쿠폰 목록 조회 요청을 CouponService로 전달 */
    public String handleBuyableCoupons(String data) { return couponService.getBuyableCoupons(data); }

    /** handleCouponPolicy: 쿠폰 정책 관리 요청을 CouponService로 전달 (관리자 전용) */
    public String handleCouponPolicy(String data) { return couponService.handlePolicy(data); }

    // ============================================================
    // 관리자 기능 메서드
    // ============================================================

    /** getAdminGuide: 관리자 메뉴 가이드 텍스트 반환 */
    public String getAdminGuide() { return adminService.getAdminGuide(); }

    /** handleAdminMenuUpdate: 관리자 메뉴 관리 요청을 AdminService로 전달 */
    public String handleAdminMenuUpdate(String data) { return adminService.handleMenuUpdate(data); }

    /** handleAdminImageUpload: 관리자 이미지 업로드 요청을 AdminService로 전달 */
    public String handleAdminImageUpload(byte[] data) { return adminService.handleImageUpload(data); }

    /** handleAdminReport: 관리자 매출/통계 조회 요청을 AdminService로 전달 */
    public String handleAdminReport(String data) { return adminService.handleReport(data); }

    /** handleAdminPriceSet: 관리자 가격 설정 요청을 AdminService로 전달 */
    public String handleAdminPriceSet(String data) { return adminService.handleAdminPriceSet(data); }

    /** handleAdminAllOrderHistory: 전체 주문 내역 조회 요청을 AdminService로 전달 (관리자 전용) */
    public String handleAdminAllOrderHistory(String data) { return adminService.handleAllOrderHistory(data); }

    /** handleAdminAllPaymentHistory: 전체 결제 내역 조회 요청을 AdminService로 전달 (관리자 전용) */
    public String handleAdminAllPaymentHistory(String data) { return adminService.handleAllPaymentHistory(data); }

    // ============================================================
    // UI 텍스트 관리 (서버 주도 UI)
    // ============================================================

    /**
     * handleUiRequest: 클라이언트 상태에 맞는 UI 텍스트 반환
     *
     * [개념: 서버 주도 UI]
     * - 클라이언트는 상태 번호만 관리하고, 실제 프롬프트 텍스트는 서버에서 제공
     * - 클라이언트가 사용자 입력을 받기 전에 서버에 요청 → 서버가 안내 텍스트 반환
     *
     * [장점]
     * - UI 수정 시 클라이언트 재배포 불필요
     * - 서버 코드만 수정하면 모든 클라이언트에 즉시 반영
     *
     * [상태 구분]
     * - 1-5: 사용자 기능 (메뉴 조회, 주문, 결제, 쿠폰)
     * - 10-13: 관리자 메인 섹션
     * - 50-58: 관리자 메뉴 등록 흐름 (9단계)
     * - 60-96: 관리자 기타 작업 (CSV, 이미지 업로드, 메뉴 수정/삭제)
     * - 121-135: 관리자 가격 설정, 통계 조회
     *
     * @param stateCode 클라이언트의 현재 상태 번호 (예: "1", "50")
     * @return 해당 상태에 맞는 안내 텍스트 (예: "📖 [조회] 식당 > ")
     */
    public String handleUiRequest(String stateCode) {
        int state;
        try {
            state = Integer.parseInt(stateCode);
        } catch (NumberFormatException e) {
            return ""; // 파싱 실패 시 빈 문자열
        }

        switch (state) {
            case 1: return "📖 [조회] 식당 (1.학생 2.교직원 3.분식) > ";
            case 2: return "🛒 [주문] 식당 (1.학생 2.교직원 3.분식) > ";
            case 3: return "📝 [주문] 메뉴ID 수량 (예: 101 2, 0:취소) > ";
            case 4: return "💳 [결제] 1.카드 2.쿠폰 3.복합 0.주문취소 > ";
            case 5: return "🎁 [결제] 위 목록에서 쿠폰 ID 입력 (0:뒤로가기) > ";
            case 6: return "🎟️ [쿠폰] 1.내 쿠폰 조회 2.쿠폰 구매 0.뒤로 > ";
            case 14: return "전체 주문 내역을 조회합니다. >";
            case 15: return "🖼️ 이미지 다운로드할 메뉴 ID 입력 (0: 건너뛰기) > ";
            case 61: return "🔢 목록에서 구매할 '쿠폰 ID'를 입력하세요 (0:취소) > ";
            case 62: return "🔢 몇 장 구매하시겠습니까? (숫자) > ";

            case 10: return "\n=== 관리자 메인 ===\n1. 메뉴 관리\n2. 학기별 가격 및 쿠폰 관리\n3. 매출 및 통계\n4. 전체 주문내역 조회\n5. 전체 결제 조회\n0. 나가기\n⚙️ 선택 > ";
            case 11: return "\n--- 메뉴 관리 ---\n1. 메뉴 등록 (수동)\n2. 메뉴 수정 (식당선택->ID입력->항목선택)\n3. 메뉴 삭제\n4. CSV 일괄 업로드\n5. CSV 다운로드\n6. 메뉴 이미지 업로드\n0. 뒤로가기\n📝 선택 > ";
            case 12: return "💰 [관리] 1.학기별 가격 설정 2.쿠폰 관리 0.뒤로 > ";

            case 121: return "✏️ [가격 설정] 새 기본 가격 > ";
            case 122: return "✏️ [가격 설정] 새 학생 가격 > ";
            case 123: return "✏️ [가격 설정] 새 교직원 가격 > ";
            case 124: return "🎓 [가격 설정] 적용 시작 학기 (예: 2024-2) > ";
            case 125: return "💰 [가격 설정] 인상/인하 가격 (예: 1000, -500) > ";

            // ▼▼▼▼▼▼▼▼▼▼ 이 case 13 한 줄을 아래 코드로 교체하세요 ▼▼▼▼▼▼▼▼▼▼
            case 13: return "\n--- 매출/통계 ---\n1. 기간별 조회\n2. 식당별 조회\n3. 시간대별 이용 현황\n0. 뒤로가기\n📈 선택 > ";
            case 130: return "\n--- 기간별 조회 선택 ---\n1. 월별 조회\n2. 학기별 조회\n0. 뒤로가기\n📅 선택 > ";
            case 131: return "📅 [월별 조회] 조회할 월 입력 (예: 2024-05) > ";
            case 132: return "🏢 [식당별 조회] 식당 선택 (1.학생 2.교직원 3.분식) > ";
            case 133: return "🎓 [학기별 조회] 조회할 학기 입력 (예: 2024-1) > ";
            case 134: return "🏢 [시간대 현황] 조회할 식당 선택 (1.학생 2.교직원 3.분식) > ";
            case 135: return "📅 [시간대 현황] 조회할 날짜 입력 (YYYY-MM-DD) > ";


            case 72: return "\n--- 쿠폰 관리 ---\n1. 신규 정책 등록\n2. 쿠폰 정책 목록\n0. 뒤로가기\n🎟️ 선택 > ";
            case 73: return "💵 [신규 쿠폰] 쿠폰 가격 입력 (숫자만) > ";
            case 74: return "⏳ [신규 쿠폰] 유효 기간(일) 입력 (예: 30) > ";

            case 50: return "📝 [등록 1] 식당ID (1.학생 2.교직원 3.분식) > ";

            case 51: return "📝 [등록 2] 시간대 (BREAKFAST/LUNCH/DINNER) > ";

            case 52: return "📝 [등록 3] 날짜 (YYYY-MM-DD) > ";
            case 53: return "📝 [등록 4] 메뉴명 > ";
            case 54: return "📝 [등록 5] 기본 가격 > ";
            case 55: return "📝 [등록 6] 학생 가격 > ";
            case 56: return "📝 [등록 7] 교직원 가격 > ";
            case 57: return "📝 [등록 8] 학기 (예: 2025-2) > ";
            case 58: return "📝 [등록 9] 세부 구성품 목록 (예: 밥,국,김치) > ";

            case 800: return "✏️ [수정] 식당을 선택하세요 (1.학생 2.교직원 3.분식 0.취소) > ";
            case 80: return "✏️ [수정] 수정할 메뉴 ID를 위 목록에서 보고 입력하세요 > ";
            case 89: return "\n🔧 [수정 항목 선택]\n1. 전체 수정\n2. 이름 수정\n3. 가격 수정\n4. 날짜 수정\n5. 시간대 수정\n6. 상세 구성품 수정\n0. 취소\n선택 > ";

            case 840: return "✏️ 새 메뉴명 > ";
            case 841: return "✏️ 새 상세 구성품 목록 (예: 밥,국,김치) > ";
            case 830: return "✏️ 새 날짜 (YYYY-MM-DD) > ";
            case 820: return "✏️ 새 시간대 (BREAKFAST/LUNCH/DINNER) > ";
            case 850: return "✏️ 새 기본 가격 > ";
            case 860: return "✏️ 새 학생 가격 > ";
            case 870: return "✏️ 새 교직원 가격 > ";

            case 81: return "✏️ [전체 1] 식당ID > ";
            case 82: return "✏️ [전체 2] 시간대 > ";
            case 83: return "✏️ [전체 3] 날짜 > ";
            case 84: return "✏️ [전체 4] 메뉴명 > ";
            case 85: return "✏️ [전체 5] 기본가 > ";
            case 86: return "✏️ [전체 6] 학생가 > ";
            case 87: return "✏️ [전체 7] 교직원가 > ";
            case 88: return "✏️ [전체 8] 학기 > ";
            case 881: return "✏️ [전체 9] 새 상세 구성품 목록 (예: 밥,국,김치) > ";

            case 90: return "🗑️ [삭제] 메뉴 목록을 조회할 식당을 선택하세요 (1.학생 2.교직원 3.분식) > ";
            case 91: return "🗑️ [삭제] 위 목록에서 삭제할 메뉴의 ID를 입력하세요 (0:취소) > ";

            case 60: return "📤 [CSV업로드] 식당 (1.학생 2.교직원 3.분식 0.취소) > ";
            case 65: return "📤 [CSV업로드] 데이터/경로 입력 > ";
            case 70: return "📥 [CSV다운로드] 식당 (1.학생 2.교직원 3.분식 0.취소) > ";
            case 71: return "📥 [CSV다운로드] 저장할 파일명 (예: menu.csv) > ";
            case 95: return "🖼️ [이미지업로드] 메뉴 ID 입력 > ";
            case 96: return "🖼️ [이미지업로드] 이미지 파일 경로 (예: C:/path/image.jpg) > ";

            default: return "입력 > ";
        }
    }
}
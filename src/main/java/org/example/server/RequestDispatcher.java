package org.example.server;

public class RequestDispatcher {

    // 각 서비스 인스턴스
    private final AuthService authService;
    private final MenuService menuService;
    private final OrderService orderService;
    private final AdminService adminService;
    private final CouponService couponService;

    public RequestDispatcher() {
        // DB 매니저 생성 후 각 서비스에 주입
        DbManager dbManager = new DbManager();

        this.authService = new AuthService(dbManager);
        this.menuService = new MenuService(dbManager);
        this.orderService = new OrderService(dbManager);
        this.adminService = new AdminService(dbManager);
        this.couponService = new CouponService(dbManager);
    }

    // --- 1. 인증 ---
    public String handleLogin(String data) { return authService.handleLogin(data); }

    // --- 2. 메뉴 ---
    public String handleMenuList(String data) { return menuService.handleMenuList(data); }
    public byte[] handleImageDownload(String data) { return menuService.handleImageDownload(data); }

    // --- 3. 주문/결제 ---
    public String handleOrder(String data) { return orderService.handleOrder(data); }
    public String handlePayment(String data) { return orderService.handlePayment(data); }
    public String handleOrderHistory(String data) { return orderService.handleOrderHistory(data); }
    public String handlePaymentHistory(String data) { return orderService.handlePaymentHistory(data); }
    public String handleOrderCancel(String data) { return orderService.cancelOrder(data); }

    // --- 4. 관리자 ---
    public String getAdminGuide() { return adminService.getAdminGuide(); }
    public String handleAdminMenuUpdate(String data) { return adminService.handleMenuUpdate(data); }
    public String handleAdminImageUpload(byte[] data) { return adminService.handleImageUpload(data); }
    public String handleAdminReport(String data) { return adminService.handleReport(data); }
    public String handleCouponPolicy(String data) { return couponService.handlePolicy(data); }

    // --- 5. 쿠폰 ---
    public String handleCouponPurchase(String data) { return couponService.handlePurchase(data); }
    public String handleCouponBalance(String data) { return couponService.handleBalance(data); }
}


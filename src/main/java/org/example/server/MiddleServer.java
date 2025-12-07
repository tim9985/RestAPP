package org.example.server;

import org.example.Protocol;
import org.example.TlvPacket;

import java.io.*;
import java.net.*;

public class MiddleServer {

    private static final int LISTEN_PORT = 6000;
    private static final RequestDispatcher dispatcher = new RequestDispatcher();

    public static void main(String[] args) {
        ServerSocket listenSocket = null;

        try {
            InetAddress ir = InetAddress.getByName("0.0.0.0");
            listenSocket = new ServerSocket(LISTEN_PORT, 50, ir);

            System.out.println("Middle Server Listen: " + listenSocket.getInetAddress() + ", " + listenSocket.getLocalPort());
            System.out.println("Waiting for client connections...");

            while (true) {
                Socket commSocket = listenSocket.accept();
                System.out.println("Client Connected: " + commSocket.getInetAddress());
                new Thread(() -> handleClient(commSocket)).start();
            }
        } catch (IOException e) {
            System.err.println("Server Main Error: " + e);
        } finally {
            if (listenSocket != null) try { listenSocket.close(); } catch (IOException e) {}
        }
    }

    private static void handleClient(Socket commSocket) {
        try (
                DataInputStream dis = new DataInputStream(commSocket.getInputStream());
                DataOutputStream dos = new DataOutputStream(commSocket.getOutputStream())
        ) {
            System.out.println("[" + Thread.currentThread().getName() + "] Service Started");

            while (true) {
                try {
                    TlvPacket request = TlvPacket.receive(dis);

                    switch (request.type) {
                        // ============================================================
                        // [1] 인증 (AuthService 연동)
                        // ============================================================
                        case Protocol.TYPE_LOGIN_REQ: // 0x01
                            String loginInfo = request.getValueAsString();
                            System.out.println("로그인 요청: " + loginInfo);
                            String loginResult = dispatcher.handleLogin(loginInfo);
                            new TlvPacket(Protocol.TYPE_LOGIN_RES, loginResult).send(dos);
                            break;

                        // ============================================================
                        // [2] 메뉴 및 이미지 (MenuService 연동)
                        // ============================================================
                        case Protocol.TYPE_MENU_LIST_REQ: // 0x10
                            String menuData = request.getValueAsString();
                            System.out.println("메뉴 조회: " + menuData);
                            String menuResult = dispatcher.handleMenuList(menuData);
                            new TlvPacket(Protocol.TYPE_MENU_LIST_RES, menuResult).send(dos);
                            break;

                        case Protocol.TYPE_IMG_DOWN_REQ: // 0x12
                            byte[] imgData = dispatcher.handleImageDownload(request.getValueAsString());
                            new TlvPacket(Protocol.TYPE_IMG_DOWN_RES, imgData).send(dos);
                            break;

                        // ============================================================
                        // [3] 주문 및 결제 (OrderService 연동)
                        // ============================================================
                        case Protocol.TYPE_ORDER_REQ: // 0x20
                            String orderResult = dispatcher.handleOrder(request.getValueAsString());
                            new TlvPacket(Protocol.TYPE_ORDER_RES, orderResult).send(dos);
                            break;

                        case Protocol.TYPE_PAYMENT_REQ: // 0x22
                            String payResult = dispatcher.handlePayment(request.getValueAsString());
                            new TlvPacket(Protocol.TYPE_PAYMENT_RES, payResult).send(dos);
                            break;

                        case Protocol.TYPE_ORDER_HIST_REQ: // 0x24 (ID만 올 때)
                            String orderHist = dispatcher.handleOrderHistory(request.getValueAsString());
                            new TlvPacket(Protocol.TYPE_ORDER_HIST_RES, orderHist).send(dos);
                            break;

                        case Protocol.TYPE_PAY_HIST_REQ: // 0x26 (ID만 올 때)
                            String payHist = dispatcher.handlePaymentHistory(request.getValueAsString());
                            new TlvPacket(Protocol.TYPE_PAY_HIST_RES, payHist).send(dos);
                            break;

                        // 🌟 [중요] 범용 요청 (0x28) - 클라이언트의 [전체내역], [쿠폰관리] 처리
                        case Protocol.TYPE_GENERAL_REQ:
                            String genData = request.getValueAsString();
                            String genRes;

                            // 내용에 따라 적절한 서비스로 라우팅
                            if (genData.contains("ORDER_LIST")) {
                                genRes = dispatcher.handleOrderHistory(genData);
                            } else if (genData.contains("ORDER_CANCEL")) {
                                genRes = dispatcher.handleOrderCancel(genData);
                            } else if (genData.contains("COUPON_LIST")) {
                                genRes = dispatcher.handleCouponBalance(genData);
                            } else if (genData.contains("COUPON_BUY")) {
                                genRes = dispatcher.handleCouponPurchase(genData);
                            } else {
                                genRes = "Error: 알 수 없는 범용 요청 (" + genData + ")";
                            }
                            new TlvPacket(Protocol.TYPE_GENERAL_RES, genRes).send(dos);
                            break;

                        // ============================================================
                        // [4] 관리자 기능 (AdminService 연동)
                        // ============================================================
                        case Protocol.TYPE_ADMIN_REQ: // 0x30 (가이드)
                            new TlvPacket(Protocol.TYPE_SUCCESS_RES, dispatcher.getAdminGuide()).send(dos);
                            break;

                        case Protocol.TYPE_ADMIN_MENU_REQ: // 0x31 (메뉴등록)
                            String admResult = dispatcher.handleAdminMenuUpdate(request.getValueAsString());
                            new TlvPacket(Protocol.TYPE_SUCCESS_RES, admResult).send(dos);
                            break;

                        case Protocol.TYPE_ADMIN_IMG_UPLOAD: // 0x32
                            System.out.println("관리자 이미지 업로드");
                            String uploadRes = dispatcher.handleAdminImageUpload(request.value);
                            new TlvPacket(Protocol.TYPE_SUCCESS_RES, uploadRes).send(dos);
                            break;

                        case Protocol.TYPE_ADMIN_COUPON_REQ: // 0x40 (정책)
                            String couponPolRes = dispatcher.handleCouponPolicy(request.getValueAsString());
                            new TlvPacket(Protocol.TYPE_SUCCESS_RES, couponPolRes).send(dos);
                            break;

                        case Protocol.TYPE_ADMIN_PAY_CHECK: // 0x41
                            String payCheckData = "METHOD:SELECT ORDER:" + request.getValueAsString();
                            String payCheckRes = dispatcher.handlePayment(payCheckData);
                            new TlvPacket(Protocol.TYPE_SUCCESS_RES, payCheckRes).send(dos);
                            break;

                        case Protocol.TYPE_ADMIN_STATS_REQ: // 0x42
                            String statsResult = dispatcher.handleAdminReport(request.getValueAsString());
                            new TlvPacket(Protocol.TYPE_ADMIN_STATS_RES, statsResult).send(dos);
                            break;

                        // ============================================================
                        // [에러 처리]
                        // ============================================================
                        default:
                            String err = "Error: 지원하지 않는 요청 타입 (0x" + String.format("%02X", request.type) + ")";
                            System.out.println("⚠️ " + err);
                            new TlvPacket(Protocol.TYPE_ERROR, err).send(dos);
                            break;
                    }
                } catch (EOFException e) {
                    System.out.println("Client Disconnected (Normal EOF)");
                    break;
                } catch (Exception e) {
                    System.err.println("🚨 Server Logic Error: " + e.getMessage());
                    e.printStackTrace();
                    try {
                        new TlvPacket(Protocol.TYPE_ERROR, "Server Error: " + e.getMessage()).send(dos);
                    } catch (IOException ioEx) { break; }
                }
            }
        } catch (IOException e) {
            System.err.println("Connection Error: " + e.getMessage());
        } finally {
            try {
                if (commSocket != null && !commSocket.isClosed()) commSocket.close();
            } catch (IOException e) { }
            System.out.println("Socket Closed");
        }
    }
}


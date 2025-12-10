package org.example.server;

import org.example.Protocol;
import org.example.TlvPacket;

import java.io.*;
import java.net.*;

public class MiddleServer {

    private static final int LISTEN_PORT = 6000;
    private static final RequestDispatcher dispatcher = new RequestDispatcher();

    public static void main(String []args) {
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

                    String resultMsg = null;
                    byte successType = Protocol.TYPE_SUCCESS_RES;
                    boolean isBinary = false;

                    switch (request.type) {
                        case Protocol.TYPE_UI_REQ:
                            resultMsg = dispatcher.handleUiRequest(request.getValueAsString());
                            successType = Protocol.TYPE_UI_RES;
                            break;

                        case Protocol.TYPE_LOGIN_REQ:
                            resultMsg = dispatcher.handleLogin(request.getValueAsString());
                            successType = Protocol.TYPE_LOGIN_RES;
                            break;

                        case Protocol.TYPE_LOGOUT_REQ:
                            resultMsg = dispatcher.handleLogout(request.getValueAsString());
                            successType = Protocol.TYPE_LOGOUT_RES;
                            break;

                        case Protocol.TYPE_MENU_LIST_REQ:
                            resultMsg = dispatcher.handleMenuList(request.getValueAsString());
                            successType = Protocol.TYPE_MENU_LIST_RES;
                            break;

                        case Protocol.TYPE_IMG_DOWN_REQ:
                            byte[] imgData = dispatcher.handleImageDownload(request.getValueAsString());
                            new TlvPacket(Protocol.TYPE_IMG_DOWN_RES, imgData).send(dos);
                            isBinary = true;
                            break;

                        case Protocol.TYPE_ORDER_REQ:
                            resultMsg = dispatcher.handleOrder(request.getValueAsString());
                            successType = Protocol.TYPE_ORDER_RES;
                            break;

                        case Protocol.TYPE_PAYMENT_REQ:
                            resultMsg = dispatcher.handlePayment(request.getValueAsString());
                            successType = Protocol.TYPE_PAYMENT_RES;
                            break;

                        case Protocol.TYPE_ORDER_HIST_REQ:
                            resultMsg = dispatcher.handleOrderHistory(request.getValueAsString());
                            successType = Protocol.TYPE_ORDER_HIST_RES;
                            break;

                        case Protocol.TYPE_PAY_HIST_REQ:
                            resultMsg = dispatcher.handlePaymentHistory(request.getValueAsString());
                            successType = Protocol.TYPE_PAY_HIST_RES;
                            break;

                        case Protocol.TYPE_GENERAL_REQ:
                            String genData = request.getValueAsString();
                            if (genData.contains("ORDER_LIST")) {
                                resultMsg = dispatcher.handleOrderHistory(genData);
                            } else if (genData.contains("COUPON_LIST")) {
                                resultMsg = dispatcher.handleCouponBalance(genData);
                            } else if (genData.contains("GET_BUYABLE_COUPONS")) {
                                resultMsg = dispatcher.handleBuyableCoupons(genData);
                            }else if (genData.contains("COUPON_BUY")) {
                                resultMsg = dispatcher.handleCouponPurchase(genData);
                            } else if (genData.contains("ORDER_CANCEL")) {
                                resultMsg = dispatcher.handleOrderCancel(genData);
                            } else {
                                resultMsg = "Error: 알 수 없는 범용 요청";
                            }
                            successType = Protocol.TYPE_GENERAL_RES;
                            break;

                        case Protocol.TYPE_ADMIN_REQ:
                            String reqData = request.getValueAsString();
                            if (reqData != null && reqData.startsWith("ADMIN_PRICE SET")) {
                                resultMsg = dispatcher.handleAdminPriceSet(reqData.substring("ADMIN_PRICE SET|".length()));
                                successType = Protocol.TYPE_SUCCESS_RES;
                            } else {
                                resultMsg = dispatcher.getAdminGuide();
                                successType = Protocol.TYPE_GENERAL_RES;
                            }
                            break;

                        case Protocol.TYPE_ADMIN_MENU_REQ:
                            resultMsg = dispatcher.handleAdminMenuUpdate(request.getValueAsString());
                            successType = Protocol.TYPE_SUCCESS_RES;
                            break;

                        case Protocol.TYPE_ADMIN_IMG_UPLOAD:
                            resultMsg = dispatcher.handleAdminImageUpload(request.value);
                            successType = Protocol.TYPE_SUCCESS_RES;
                            break;

                        case Protocol.TYPE_ADMIN_COUPON_REQ:
                            resultMsg = dispatcher.handleCouponPolicy(request.getValueAsString());
                            successType = Protocol.TYPE_SUCCESS_RES;
                            break;

                        case Protocol.TYPE_ADMIN_PAY_CHECK:
                            resultMsg = dispatcher.handlePayment("METHOD:SELECT ORDER:" + request.getValueAsString());
                            successType = Protocol.TYPE_SUCCESS_RES;
                            break;

                        case Protocol.TYPE_ADMIN_STATS_REQ:
                            resultMsg = dispatcher.handleAdminReport(request.getValueAsString());
                            successType = Protocol.TYPE_ADMIN_STATS_RES;
                            break;

                        case Protocol.TYPE_ADMIN_ALL_ORDER_REQ:
                            resultMsg = dispatcher.handleAdminAllOrderHistory(request.getValueAsString());
                            successType = Protocol.TYPE_ADMIN_ALL_ORDER_RES;
                            break;
                            
                        case Protocol.TYPE_ADMIN_ALL_PAYMENT_REQ:
                            resultMsg = dispatcher.handleAdminAllPaymentHistory(request.getValueAsString());
                            successType = Protocol.TYPE_ADMIN_ALL_PAYMENT_RES;
                            break;

                        default:
                            resultMsg = "Error: 지원하지 않는 요청 타입 (0x" + String.format("%02X", request.type) + ")";
                            successType = Protocol.TYPE_ERROR;
                            break;
                    }

                    if (!isBinary) {
                        sendResponse(dos, resultMsg, successType);
                    }

                } catch (EOFException e) {
                    System.out.println("Client Disconnected (Normal EOF)");
                    break;
                } catch (Exception e) {
                    System.err.println("🚨 Server Logic Error: " + e.getMessage());
                    e.printStackTrace();
                    try {
                        new TlvPacket(Protocol.TYPE_ERROR, "Server Error: " + e.getMessage()).send(dos);
                    } catch (IOException ioEx) {
                        break;
                    }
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

    private static void sendResponse(DataOutputStream dos, String msg, byte successType) throws IOException {
        if (msg == null) msg = "";

        if (msg.startsWith("Error")) {
            System.out.println("   ↳ [Error Sent] " + msg);
            new TlvPacket(Protocol.TYPE_ERROR, msg).send(dos);
        } else {
            new TlvPacket(successType, msg).send(dos);
        }
    }
}
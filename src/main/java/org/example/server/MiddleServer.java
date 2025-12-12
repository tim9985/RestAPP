package org.example.server;

import org.example.Protocol;
import org.example.TlvPacket;

import java.io.*;
import java.net.*;

/**
 * MiddleServer 클래스
 *
 * [목적]
 * - 식당 관리 시스템의 중앙 서버 역할을 수행합니다.
 * - 다중 클라이언트의 동시 접속을 지원하는 멀티스레드 TCP 소켓 서버입니다.
 * - 클라이언트의 모든 요청을 받아 적절한 서비스로 라우팅합니다.
 *
 * [서버 구조]
 * ┌─────────────┐
 * │MiddleServer │ ← 6000 포트에서 클라이언트 연결 대기
 * └──────┬──────┘
 *        │ accept() → 클라이언트 연결 시
 *        ├→ Thread 1 (handleClient) ← 클라이언트 1
 *        ├→ Thread 2 (handleClient) ← 클라이언트 2
 *        └→ Thread N (handleClient) ← 클라이언트 N
 *
 * [통신 프로토콜]
 * - TLV(Type-Length-Value) 프로토콜 사용
 * - 클라이언트 → 서버: TlvPacket 전송
 * - 서버 → 클라이언트: TlvPacket 응답
 *
 * [멀티스레드 처리]
 * - 각 클라이언트마다 별도의 스레드가 생성되어 독립적으로 요청 처리
 * - 여러 사용자가 동시에 메뉴 조회, 주문, 결제 등을 수행 가능
 *
 * [실행 방법]
 * ./gradlew run --args="org.example.MiddleServer"
 */
public class MiddleServer {

    /**
     * LISTEN_PORT: 서버가 클라이언트 연결을 대기하는 포트 번호
     * - 6000번 포트 사용
     * - 클라이언트는 이 포트로 연결 요청을 보내야 함
     */
    private static final int LISTEN_PORT = 6000;

    /**
     * dispatcher: 요청을 적절한 서비스로 분배하는 디스패처
     * - 모든 클라이언트 스레드가 공유하는 단일 인스턴스
     * - AuthService, MenuService, OrderService 등을 내부에서 관리
     */
    private static final RequestDispatcher dispatcher = new RequestDispatcher();

    /**
     * main 메서드: 서버 프로그램의 시작점
     *
     * [동작 흐름]
     * 1. ServerSocket 생성 (6000번 포트)
     * 2. 무한 루프로 클라이언트 연결 대기
     * 3. 클라이언트 연결 시 → 새 스레드 생성 → handleClient() 메서드 실행
     * 4. 메인 스레드는 다시 다음 클라이언트 연결 대기
     *
     * @param args 커맨드 라인 인자 (사용하지 않음)
     */
    public static void main(String []args) {
        ServerSocket listenSocket = null;

        try {
            // 1. 모든 네트워크 인터페이스(0.0.0.0)에서 연결 수락
            InetAddress ir = InetAddress.getByName("0.0.0.0");

            // 2. ServerSocket 생성
            //    - LISTEN_PORT: 포트 번호 (6000)
            //    - 50: 백로그 큐 크기 (최대 50개의 대기 중인 연결 허용)
            //    - ir: 바인딩할 IP 주소
            listenSocket = new ServerSocket(LISTEN_PORT, 50, ir);

            // 3. 서버 시작 메시지 출력
            System.out.println("Middle Server Listen: " + listenSocket.getInetAddress() + ", " + listenSocket.getLocalPort());
            System.out.println("Waiting for client connections...");

            // 4. 무한 루프: 계속해서 클라이언트 연결 대기
            while (true) {
                // 5. 클라이언트 연결 대기 (블로킹)
                //    - 클라이언트가 연결할 때까지 이 줄에서 대기
                Socket commSocket = listenSocket.accept();

                // 6. 클라이언트 연결 성공 메시지 출력
                System.out.println("Client Connected: " + commSocket.getInetAddress());

                // 7. 새 스레드를 생성하여 클라이언트 처리
                //    - 람다식으로 handleClient() 메서드를 스레드에서 실행
                //    - 메인 스레드는 즉시 다음 연결 대기로 돌아감
                new Thread(() -> handleClient(commSocket)).start();
            }
        } catch (IOException e) {
            System.err.println("Server Main Error: " + e);
        } finally {
            // 8. 서버 종료 시 소켓 정리
            if (listenSocket != null) try { listenSocket.close(); } catch (IOException e) {}
        }
    }

    /**
     * handleClient 메서드: 개별 클라이언트의 요청을 처리하는 메서드
     *
     * [역할]
     * - 각 클라이언트마다 별도의 스레드에서 실행됨
     * - 클라이언트가 연결을 끊을 때까지 반복적으로 요청을 받고 응답을 보냄
     *
     * [처리 흐름]
     * 1. 클라이언트 소켓에서 입출력 스트림 생성
     * 2. 무한 루프로 클라이언트 요청 대기
     * 3. TlvPacket 수신 → 타입 확인 → switch-case로 분기 → 서비스 호출
     * 4. 서비스 실행 결과 → TlvPacket으로 포장 → 클라이언트에 응답
     * 5. 예외 발생 시 에러 메시지 전송
     * 6. 클라이언트 연결 종료 시 루프 종료 및 소켓 정리
     *
     * @param commSocket 클라이언트와 통신하는 소켓
     */
    private static void handleClient(Socket commSocket) {
        try (
                // try-with-resources: 자동으로 스트림 정리
                DataInputStream dis = new DataInputStream(commSocket.getInputStream());
                DataOutputStream dos = new DataOutputStream(commSocket.getOutputStream())
        ) {
            System.out.println("[" + Thread.currentThread().getName() + "] Service Started");

            // 무한 루프: 클라이언트가 연결을 끊을 때까지 요청 처리
            while (true) {
                try {
                    // ===== 1단계: 클라이언트로부터 요청 패킷 수신 =====
                    TlvPacket request = TlvPacket.receive(dis);

                    // 응답 준비용 변수
                    String resultMsg = null;           // 응답 메시지
                    byte successType = Protocol.TYPE_SUCCESS_RES;  // 기본 응답 타입
                    boolean isBinary = false;          // 바이너리 응답 여부 (이미지 등)

                    // ===== 2단계: 요청 타입에 따라 적절한 서비스 호출 =====
                    switch (request.type) {
                        // UI 텍스트 요청: 클라이언트 상태에 맞는 프롬프트 반환
                        case Protocol.TYPE_UI_REQ:
                            resultMsg = dispatcher.handleUiRequest(request.getValueAsString());
                            successType = Protocol.TYPE_UI_RES;
                            break;

                        // 로그인 요청: AuthService에서 ID/PW 검증 → 토큰 발급
                        case Protocol.TYPE_LOGIN_REQ:
                            resultMsg = dispatcher.handleLogin(request.getValueAsString());
                            successType = Protocol.TYPE_LOGIN_RES;
                            break;

                        // 로그아웃 요청
                        case Protocol.TYPE_LOGOUT_REQ:
                            resultMsg = dispatcher.handleLogout(request.getValueAsString());
                            successType = Protocol.TYPE_LOGOUT_RES;
                            break;

                        // 메뉴 목록 조회: MenuService에서 DB 쿼리 실행
                        case Protocol.TYPE_MENU_LIST_REQ:
                            resultMsg = dispatcher.handleMenuList(request.getValueAsString());
                            successType = Protocol.TYPE_MENU_LIST_RES;
                            break;

                        // 이미지 다운로드: 바이너리 데이터를 직접 전송 (별도 처리)
                        case Protocol.TYPE_IMG_DOWN_REQ:
                            byte[] imgData = dispatcher.handleImageDownload(request.getValueAsString());
                            new TlvPacket(Protocol.TYPE_IMG_DOWN_RES, imgData).send(dos);
                            isBinary = true;  // 바이너리 응답 플래그 설정
                            break;

                        // 주문 생성: OrderService에서 Order 및 OrderItem 테이블 삽입
                        case Protocol.TYPE_ORDER_REQ:
                            resultMsg = dispatcher.handleOrder(request.getValueAsString());
                            successType = Protocol.TYPE_ORDER_RES;
                            break;

                        // 결제 처리: 카드/쿠폰/복합 결제 분기 처리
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

                    // ===== 3단계: 응답 전송 (바이너리가 아닌 경우) =====
                    if (!isBinary) {
                        sendResponse(dos, resultMsg, successType);
                    }

                } catch (EOFException e) {
                    // 클라이언트가 정상적으로 연결을 종료한 경우
                    System.out.println("Client Disconnected (Normal EOF)");
                    break;
                } catch (Exception e) {
                    // 서버 로직 처리 중 예외 발생 (DB 오류, 파싱 오류 등)
                    System.err.println("🚨 Server Logic Error: " + e.getMessage());
                    e.printStackTrace();

                    // 클라이언트에 에러 메시지 전송 시도
                    try {
                        new TlvPacket(Protocol.TYPE_ERROR, "Server Error: " + e.getMessage()).send(dos);
                    } catch (IOException ioEx) {
                        // 에러 전송마저 실패하면 연결 종료
                        break;
                    }
                }
            }
        } catch (IOException e) {
            // 소켓 연결 오류 (네트워크 단절, 타임아웃 등)
            System.err.println("Connection Error: " + e.getMessage());
        } finally {
            // 소켓 정리: 클라이언트 처리 종료 시 반드시 실행
            try {
                if (commSocket != null && !commSocket.isClosed()) commSocket.close();
            } catch (IOException e) { }
            System.out.println("Socket Closed");
        }
    }

    /**
     * sendResponse 메서드: 처리 결과를 클라이언트에 응답
     *
     * [역할]
     * - 서비스 실행 결과를 TlvPacket으로 포장하여 전송
     * - "Error"로 시작하는 메시지는 TYPE_ERROR로 전송
     * - 그 외는 지정된 successType으로 전송
     *
     * @param dos         응답을 보낼 출력 스트림
     * @param msg         응답 메시지 (서비스 실행 결과)
     * @param successType 성공 시 사용할 프로토콜 타입
     * @throws IOException 네트워크 오류 시 발생
     */
    private static void sendResponse(DataOutputStream dos, String msg, byte successType) throws IOException {
        // null 메시지는 빈 문자열로 처리
        if (msg == null) msg = "";

        // "Error"로 시작하면 에러 응답, 아니면 성공 응답
        if (msg.startsWith("Error")) {
            System.out.println("   ↳ [Error Sent] " + msg);
            new TlvPacket(Protocol.TYPE_ERROR, msg).send(dos);
        } else {
            new TlvPacket(successType, msg).send(dos);
        }
    }
}
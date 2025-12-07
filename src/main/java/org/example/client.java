package org.example;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.Scanner;

public class client {

    // 서버 접속 정보
    private static final String MIDDLE_SERVER_HOST = "172.30.95.179";
    private static final int MIDDLE_SERVER_PORT = 18467;

    private static Socket cliSocket = null;

    // 🌟 변경: 텍스트 스트림 -> 데이터(바이트) 스트림
    private static DataInputStream dis = null;
    private static DataOutputStream dos = null;

    // 상태 관리 변수들
    private static boolean isLoggedIn = false;
    private static String authToken = null;
    private static String userRole = null;

    private static int menuState = 0;
    private static String currentAdminAction = null;

    // 메뉴/가격 관리용 임시 변수
    private static String tempRestId, tempMealTime, tempDate, tempMenuName, tempBasePrice, tempStudentPrice;
    private static String tempPriceRestId, tempMenuId, tempNewBasePrice, tempNewStudentPrice;

    public static void main(String[] args) {
        // UTF-8 콘솔 출력 설정
        try {
            System.setOut(new PrintStream(System.out, true, StandardCharsets.UTF_8));
        } catch (Exception e) {
            // Ignore
        }

        Scanner scanner = new Scanner(System.in, StandardCharsets.UTF_8);

        // 서버 연결 시도
        connectToServer();

        while (true) {
            try {
                // 연결 끊김 확인 및 재연결
                if (cliSocket == null || cliSocket.isClosed()) {
                    System.out.println("🔄 서버 재연결 시도 중...");
                    Thread.sleep(3000);
                    if (!connectToServer()) continue;
                }

                // 프롬프트 출력 (현재 상태에 따라 다름)
                printPrompt();

                String userInput;
                if (scanner.hasNextLine()) {
                    userInput = scanner.nextLine().trim();
                } else {
                    break;
                }

                if (userInput.isEmpty()) continue;
                if (userInput.equalsIgnoreCase("quit")) {
                    System.out.println("👋 종료합니다.");
                    break;
                }

                // 🌟 핵심: 사용자 입력을 TLV 패킷으로 변환
                TlvPacket requestPacket = createRequestPacket(userInput, scanner);

                // 전송할 패킷이 있다면 전송 후 응답 대기
                if (requestPacket != null) {
                    if (dos != null) {
                        requestPacket.send(dos); // 패킷 전송
                    } else {
                        throw new SocketException("연결 없음");
                    }

                    // 🌟 핵심: 서버로부터 TLV 응답 수신 및 처리
                    processServerResponse(dis);
                }

            } catch (SocketException e) {
                System.err.println("\n❌ 서버 연결이 끊어졌습니다.");
                cleanup();
            } catch (IOException e) {
                System.err.println("\n⚠️ 통신 오류: " + e.getMessage());
                cleanup();
            } catch (InterruptedException e) {
                break;
            }
        }
        cleanup();
        scanner.close();
    }

    // ===============================================================
    // 1. 네트워크 연결 및 해제
    // ===============================================================
    private static boolean connectToServer() {
        try {
            cleanup();
            System.out.print("⏳ 서버(" + MIDDLE_SERVER_HOST + ":" + MIDDLE_SERVER_PORT + ") 연결 중... ");
            cliSocket = new Socket();
            cliSocket.connect(new InetSocketAddress(MIDDLE_SERVER_HOST, MIDDLE_SERVER_PORT), 3000);
            cliSocket.setSoTimeout(10000); // 10초 타임아웃

            // 🌟 스트림 초기화 (DataStream 사용)
            dis = new DataInputStream(cliSocket.getInputStream());
            dos = new DataOutputStream(cliSocket.getOutputStream());

            System.out.println("✅ 연결 성공!");
            return true;
        } catch (IOException e) {
            System.out.println("❌ 실패 (" + e.getMessage() + ")");
            return false;
        }
    }

    private static void cleanup() {
        try {
            if (dos != null) dos.close();
            if (dis != null) dis.close();
            if (cliSocket != null && !cliSocket.isClosed()) cliSocket.close();
        } catch (IOException e) { }
        cliSocket = null;
        dos = null;
        dis = null;
        // 로그인 정보 초기화 (선택 사항)
        // isLoggedIn = false;
    }

    // ===============================================================
    // 2. 요청 패킷 생성 (사용자 입력 -> TlvPacket)
    // ===============================================================
    private static TlvPacket createRequestPacket(String input, Scanner scanner) {
        // [비로그인 상태] 로그인 요청 처리
        if (!isLoggedIn) {
            String[] parts = input.split("\\s+");
            if (parts.length == 2) {
                // 프로토콜: TYPE_LOGIN_REQ, 값: "ID:xxx PWD:xxx"
                String payload = String.format("ID:%s PWD:%s", parts[0], parts[1]);
                return new TlvPacket(Protocol.TYPE_LOGIN_REQ, payload);
            }
            System.out.println("⚠️ 아이디와 비밀번호를 입력하세요 (예: student1 1234)");
            return null; // 패킷 생성 안 함 (내부 처리)
        }

        // [메인 메뉴]
        if (menuState == 0) {
            switch (input) {
                case "1": // 메뉴 조회 (식당 선택 단계로 이동)
                    menuState = 1;
                    return null;
                case "2": // 주문 하기 (식당 선택 단계로 이동)
                    menuState = 2;
                    return null;
                case "3": // 결제 확인
                    System.out.print("  ↳ 💳 조회할 주문 ID 입력: ");
                    String ordId = scanner.nextLine();
                    // 결제 상태 확인은 PAYMENT_REQ 중 SELECT 방식 사용
                    return new TlvPacket(Protocol.TYPE_PAYMENT_REQ,
                            String.format("METHOD:SELECT ORDER:%s", ordId));
                case "4": // 관리자 메뉴 진입
                    if ("ADMIN".equalsIgnoreCase(userRole)) {
                        menuState = 4;
                    } else {
                        System.out.println("⚠️ 관리자 권한이 필요합니다.");
                    }
                    return null;
                default:
                    System.out.println("⚠️ 잘못된 입력입니다.");
                    return null;
            }
        }

        // [1. 메뉴 조회] 식당 선택
        else if (menuState == 1) {
            menuState = 0; // 조회 후 메인으로 복귀
            String restaurant = getRestaurantType(input);
            if (restaurant != null) {
                // MiddleServer는 단순히 식당 타입(STUDENT 등)만 받아서 처리함
                return new TlvPacket(Protocol.TYPE_MENU_LIST_REQ, restaurant);
            }
            return null;
        }

        // [2. 주문] 식당 선택
        else if (menuState == 2) {
            String restaurant = getRestaurantType(input);
            if (restaurant != null) {
                // 일단 메뉴를 보여주고 주문 입력 단계로 이동
                menuState = 3;
                return new TlvPacket(Protocol.TYPE_MENU_LIST_REQ, restaurant);
            }
            menuState = 0;
            return null;
        }

        // [3. 주문] 메뉴 ID 및 수량 입력
        else if (menuState == 3) {
            menuState = 0; // 완료 후 메인으로
            String[] parts = input.split("\\s+");
            if (parts.length < 2) {
                System.out.println("⚠️ 형식 오류 (예: 101 2)");
                return null;
            }
            // RequestDispatcher.handleOrder는 TOKEN, SCHEDULE, QTY를 필요로 함
            String payload = String.format("TOKEN:%s SCHEDULE:%s QTY:%s", authToken, parts[0], parts[1]);
            return new TlvPacket(Protocol.TYPE_ORDER_REQ, payload);
        }

        // [4. 관리자 메인]
        else if (menuState == 4) {
            switch (input) {
                case "1": menuState = 5; currentAdminAction = null; return null;
                case "2": menuState = 6; currentAdminAction = null; return null;
                case "3": menuState = 7; currentAdminAction = null; return null;
                case "0": menuState = 0; return null;
                default: System.out.println("⚠️ 잘못된 선택"); return null;
            }
        }

        // [5. 관리자 - 메뉴 관리]
        else if (menuState == 5) {
            if (currentAdminAction == null) {
                switch (input) {
                    case "1": // 추가
                        currentAdminAction = "ADD";
                        tempRestId = null;
                        return null;
                    case "2": // 전체 조회
                        menuState = 4;
                        return new TlvPacket(Protocol.TYPE_ADMIN_MENU_REQ, "LIST");
                    case "3": // 식당별 조회
                        currentAdminAction = "LIST_BY_REST";
                        return null;
                    case "4": // 삭제
                        currentAdminAction = "DELETE";
                        return null;
                    case "0": menuState = 4; return null;
                }
            } else if ("ADD".equals(currentAdminAction)) {
                return handleMenuAddFlow(input);
            } else if ("LIST_BY_REST".equals(currentAdminAction)) {
                String restId = getRestaurantId(input);
                if (restId == null) return null;
                menuState = 4; currentAdminAction = null;
                // MiddleServer의 handleAdminMenuUpdate는 USER 정보를 요구할 수 있으므로 추가
                return new TlvPacket(Protocol.TYPE_ADMIN_MENU_REQ, "USER:admin|LIST|" + restId);
            } else if ("DELETE".equals(currentAdminAction)) {
                menuState = 4; currentAdminAction = null;
                return new TlvPacket(Protocol.TYPE_ADMIN_MENU_REQ, "USER:admin|DELETE|" + input);
            }
        }

        // [6. 관리자 - 가격 관리]
        else if (menuState == 6) {
             if (currentAdminAction == null) {
                switch (input) {
                    case "1": currentAdminAction = "VIEW"; return null;
                    case "2": currentAdminAction = "UPDATE"; tempPriceRestId = null; return null;
                    case "0": menuState = 4; return null;
                }
             } else if ("VIEW".equals(currentAdminAction)) {
                 String restId = getRestaurantId(input);
                 if (restId == null) return null;
                 menuState = 4; currentAdminAction = null;
                 // 가격 조회는 구현상 ADMIN_MENU_REQ를 쓰거나 별도 구현 필요.
                 // 여기서는 RequestDispatcher에 맞게 ADMIN_MENU_REQ 내 LIST 로직 활용 가능 여부 확인 필요.
                 // *참고*: RequestDispatcher handleAdminMenuUpdate에 가격 조회 로직이 명확치 않음.
                 // 임시로 메뉴 조회와 동일하게 처리
                 return new TlvPacket(Protocol.TYPE_ADMIN_MENU_REQ, "LIST");
             } else if ("UPDATE".equals(currentAdminAction)) {
                 return handlePriceUpdateFlow(input);
             }
        }

        // [7. 관리자 - 보고서]
        else if (menuState == 7) {
            menuState = 4;
            if (input.equals("1")) return new TlvPacket(Protocol.TYPE_ADMIN_STATS_REQ, "ORDER_LIST");
            if (input.equals("2")) return new TlvPacket(Protocol.TYPE_ADMIN_STATS_REQ, "SALES");
            return null;
        }

        // [메뉴 추가/가격 수정 세부 플로우]
        if (menuState >= 51 && menuState <= 56) return handleMenuAddFlow(input);
        if (menuState >= 61 && menuState <= 64) return handlePriceUpdateFlow(input);

        return null;
    }

    // ===============================================================
    // 3. 응답 처리 (서버 -> 클라이언트)
    // ===============================================================
    private static void processServerResponse(DataInputStream dis) throws IOException {
        // 🌟 TLV 패킷 수신
        TlvPacket response = TlvPacket.receive(dis);
        String msg = response.getValueAsString();

        // 🌟 타입에 따른 분기 처리
        switch (response.type) {
            case Protocol.TYPE_LOGIN_RES:
                if (msg.contains("LOGIN_SUCCESS")) {
                    isLoggedIn = true;
                    // 토큰 및 권한 파싱
                    parseLoginInfo(msg);
                    System.out.println("\n🎉 로그인 성공!");
                } else {
                    System.out.println("\n❌ 로그인 실패: " + msg);
                }
                break;

            case Protocol.TYPE_MENU_LIST_RES:
                System.out.println("\n" + msg);
                break;

            case Protocol.TYPE_ORDER_RES:
                System.out.println("\n✅ 주문 결과: " + msg);
                break;

            case Protocol.TYPE_PAYMENT_RES:
                System.out.println("\n💳 결제/조회 결과: " + msg);
                break;

            case Protocol.TYPE_ADMIN_STATS_RES:
                System.out.println("\n📊 통계 보고서:\n" + msg);
                break;

            case Protocol.TYPE_SUCCESS_RES:
                System.out.println("\n✅ 처리 완료: " + msg);
                break;

            case Protocol.TYPE_ERROR:
                System.out.println("\n❌ 오류 발생: " + msg);
                // 오류 발생 시 메뉴 상태 초기화가 필요할 수 있음
                if (menuState >= 3) {
                    menuState = 0;
                    currentAdminAction = null;
                }
                break;

            default:
                System.out.println("\n알 수 없는 응답(Type: " + response.type + "): " + msg);
                break;
        }
    }

    // ===============================================================
    // 유틸리티 메서드
    // ===============================================================

    private static void parseLoginInfo(String msg) {
        // 예: "LOGIN_SUCCESS ROLE:ADMIN TOKEN:TOKEN-ADMIN-..."
        if (msg.contains("ROLE:")) {
            String[] parts = msg.split("ROLE:");
            if (parts.length > 1) userRole = parts[1].trim().split("\\s+")[0];
        }
        if (msg.contains("TOKEN:")) {
            String[] parts = msg.split("TOKEN:");
            if (parts.length > 1) authToken = parts[1].trim().split("\\s+")[0];
        }
    }

    private static String getRestaurantType(String input) {
        switch (input) {
            case "1": return "STUDENT";
            case "2": return "FACULTY";
            case "3": return "SNACK";
            case "0": System.out.println("취소됨"); return null;
            default: System.out.println("잘못된 입력"); return null;
        }
    }

    private static String getRestaurantId(String input) {
        if (input.matches("[1-3]")) return input;
        System.out.println("⚠️ 1, 2, 3 중 선택하세요");
        return null;
    }

    // 메뉴 추가 흐름 제어
    private static TlvPacket handleMenuAddFlow(String input) {
        switch (menuState) {
            case 5: // 식당 선택
                tempRestId = getRestaurantId(input);
                if (tempRestId == null) return null;
                menuState = 51; return null;
            case 51: // 시간대
                if (!input.matches("(?i)BREAKFAST|LUNCH|DINNER")) {
                    System.out.println("⚠️ BREAKFAST, LUNCH, DINNER 중 입력"); return null;
                }
                tempMealTime = input.toUpperCase(); menuState = 52; return null;
            case 52: // 날짜
                if (!input.matches("\\d{4}-\\d{2}-\\d{2}")) {
                    System.out.println("⚠️ 형식: YYYY-MM-DD"); return null;
                }
                tempDate = input; menuState = 53; return null;
            case 53: // 이름
                tempMenuName = input; menuState = 54; return null;
            case 54: // 기본가
                if (!input.matches("\\d+")) { System.out.println("숫자만 입력"); return null; }
                tempBasePrice = input; menuState = 55; return null;
            case 55: // 학생가
                if (!input.matches("\\d+")) { System.out.println("숫자만 입력"); return null; }
                tempStudentPrice = input; menuState = 56; return null;
            case 56: // 교직원가 (최종 전송)
                if (!input.matches("\\d+")) { System.out.println("숫자만 입력"); return null; }
                String profPrice = input;
                menuState = 4; currentAdminAction = null;
                // RequestDispatcher 포맷에 맞춤: USER:admin|ADD|...
                String payload = String.format("USER:admin|ADD|%s|%s|%s|%s|%s|%s|%s",
                        tempRestId, tempMealTime, tempDate, tempMenuName,
                        tempBasePrice, tempStudentPrice, profPrice);
                return new TlvPacket(Protocol.TYPE_ADMIN_MENU_REQ, payload);
        }
        return null;
    }

    // 가격 수정 흐름 제어
    private static TlvPacket handlePriceUpdateFlow(String input) {
        switch (menuState) {
            case 6: // 식당
                tempPriceRestId = getRestaurantId(input);
                if (tempPriceRestId == null) return null;
                menuState = 61; return null;
            case 61: // 메뉴ID
                if (!input.matches("\\d+")) { System.out.println("숫자만"); return null; }
                tempMenuId = input; menuState = 62; return null;
            case 62: // 기본가
                if (!input.matches("\\d+")) { System.out.println("숫자만"); return null; }
                tempNewBasePrice = input; menuState = 63; return null;
            case 63: // 학생가
                if (!input.matches("\\d+")) { System.out.println("숫자만"); return null; }
                tempNewStudentPrice = input; menuState = 64; return null;
            case 64: // 교직원가 (최종)
                if (!input.matches("\\d+")) { System.out.println("숫자만"); return null; }
                String profPrice = input;
                menuState = 4; currentAdminAction = null;
                // RequestDispatcher는 가격 수정 로직이 명확지 않으나 ADMIN_MENU_REQ 로직과 유사하게 전송 가정
                // "USER:admin|UPDATE|..." (서버에 UPDATE 로직이 구현되어 있어야 함)
                String payload = String.format("USER:admin|UPDATE|%s|%s|%s|%s|%s",
                        tempPriceRestId, tempMenuId, tempNewBasePrice,
                        tempNewStudentPrice, profPrice);
                return new TlvPacket(Protocol.TYPE_ADMIN_MENU_REQ, payload);
        }
        return null;
    }

    private static void printPrompt() {
        System.out.println();
        if (cliSocket == null || cliSocket.isClosed()) {
            System.out.print("🚫 [No Connection] > ");
        } else if (!isLoggedIn) {
            System.out.print("🔒 [Login] 아이디와 비밀번호 (예: student1 1234) > ");
        } else {
            // 메뉴 상태에 따른 프롬프트
            switch (menuState) {
                case 0:
                    System.out.printf("👤 [%s] 1.메뉴조회 2.주문 3.결제확인", userRole);
                    if ("ADMIN".equalsIgnoreCase(userRole)) System.out.print(" 4.관리자메뉴");
                    System.out.print(" > ");
                    break;
                case 1: System.out.print("📖 [조회할 식당] 1.학생 2.교직원 3.분식 0.취소 > "); break;
                case 2: System.out.print("🛒 [주문할 식당] 1.학생 2.교직원 3.분식 0.취소 > "); break;
                case 3: System.out.print("📝 [주문 입력] 메뉴ID 수량 (예: 101 2) > "); break;
                case 4:
                    System.out.println("\n=== 관리자 메뉴 ===");
                    System.out.println("1. 메뉴 관리  2. 가격 관리  3. 통계 보고서  0. 뒤로");
                    System.out.print("⚙️ 선택 > ");
                    break;
                case 5:
                    if (currentAdminAction == null) System.out.print("📝 [메뉴관리] 1.등록 2.전체조회 3.식당별조회 4.삭제 0.뒤로 > ");
                    else if ("ADD".equals(currentAdminAction)) System.out.print("식당 선택 (1.학생 2.교직원 3.분식) > ");
                    else if ("LIST_BY_REST".equals(currentAdminAction)) System.out.print("조회할 식당 선택 > ");
                    else if ("DELETE".equals(currentAdminAction)) System.out.print("삭제할 메뉴 ID > ");
                    break;
                case 6:
                     if (currentAdminAction == null) System.out.print("💰 [가격관리] 1.조회 2.수정 0.뒤로 > ");
                     else if ("VIEW".equals(currentAdminAction)) System.out.print("조회할 식당 선택 > ");
                     else if ("UPDATE".equals(currentAdminAction)) System.out.print("수정할 식당 선택 > ");
                     break;
                case 7:
                    System.out.println("\n=== 통계 보고서 ===");
                    System.out.println("1. 주문 목록  2. 매출 통계");
                    System.out.print("📊 선택 > ");
                    break;
                // 세부 입력 단계 프롬프트들
                case 51: System.out.print("시간대 (BREAKFAST/LUNCH/DINNER) > "); break;
                case 52: System.out.print("날짜 (YYYY-MM-DD) > "); break;
                case 53: System.out.print("메뉴명 > "); break;
                case 54: System.out.print("기본가 > "); break;
                case 55: System.out.print("학생가 > "); break;
                case 56: System.out.print("교직원가 > "); break;
                case 61: System.out.print("수정할 메뉴 ID > "); break;
                case 62: System.out.print("새 기본가 > "); break;
                case 63: System.out.print("새 학생가 > "); break;
                case 64: System.out.print("새 교직원가 > "); break;
            }
        }
    }
}


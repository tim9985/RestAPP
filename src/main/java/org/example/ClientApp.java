package org.example;

import java.io.*;
import java.net.*;
import java.time.LocalDate;
import java.util.Scanner;

public class ClientApp {

    // 🌟 [설정] 서버 주소
    private static final String MIDDLE_SERVER_HOST = "172.30.95.179";
    private static final int MIDDLE_SERVER_PORT = 6000;

    private static Socket cliSocket = null;
    private static DataInputStream dis = null;
    private static DataOutputStream dos = null;

    private static boolean isLoggedIn = false;
    private static String authToken = null;
    private static String userRole = null;

    // 🌟 [State Machine]
    // 0: 메인
    // 1: 조회(식당선택), 2: 주문(식당선택), 3: 주문(메뉴/수량), 4: 결제(수단선택), 5: 결제(쿠폰입력), 6: 사용자 쿠폰관리
    // 15-17: 이미지 다운로드
    // 21: 주문 날짜 선택
    // 10: 관리자 메인
    // 11: 관리자-메뉴관리, 12: 관리자-가격/쿠폰, 13: 관리자-리포트
    // 50+: 관리자-메뉴등록 (50:식당 ~ 57:학기)
    // 60-61: CSV 업로드, 70-71: CSV 다운로드
    private static int menuState = 0;

    // 임시 저장 변수
    private static String currentAdminAction = null;
    private static String tempOrderId = null;
    private static String tempPayMethod = null;

    // 메뉴 등록용 임시 변수
    private static String tempRestId, tempMealTime, tempDate, tempMenuName, tempBasePrice, tempStudentPrice, tempProfPrice;
    private static String tempCsvFileName = null;
    private static String tempMenuId = null;
    private static String tempImageFileName = null;

    public static void main(String[] args) {
        Scanner scanner = new Scanner(System.in);
        connectToServer();

        while (true) {
            try {
                if (cliSocket == null || cliSocket.isClosed()) {
                    System.out.println("🔄 서버 재연결 시도...");
                    Thread.sleep(3000);
                    if (!connectToServer()) continue;
                }

                printPrompt();

                String userInput;
                if (scanner.hasNextLine()) userInput = scanner.nextLine().trim();
                else break;

                if (userInput.isEmpty()) continue;
                if (userInput.equalsIgnoreCase("quit")) {
                    System.out.println("👋 종료합니다.");
                    break;
                }

                TlvPacket request = createRequestPacket(userInput, scanner);

                if (request != null) {
                    if (dos != null) {
                        request.send(dos);
                        processServerResponse(dis);
                    } else {
                        throw new SocketException("연결 끊김");
                    }
                }

            } catch (SocketException e) {
                System.out.println("❌ 서버 연결 오류: " + e.getMessage());
                cleanup();
            } catch (Exception e) {
                System.out.println("⚠️ 클라이언트 오류 (재시도하세요): " + e.getMessage());
            }
        }
        cleanup();
        scanner.close();
    }

    private static boolean connectToServer() {
        try {
            cleanup();
            cliSocket = new Socket();
            cliSocket.connect(new InetSocketAddress(MIDDLE_SERVER_HOST, MIDDLE_SERVER_PORT), 3000);
            cliSocket.setSoTimeout(10000);
            dis = new DataInputStream(cliSocket.getInputStream());
            dos = new DataOutputStream(cliSocket.getOutputStream());
            System.out.println("✅ 서버 연결됨");
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private static void cleanup() {
        try {
            if (dos != null) dos.close();
            if (dis != null) dis.close();
            if (cliSocket != null) cliSocket.close();
        } catch (IOException e) {}
        cliSocket = null;
        isLoggedIn = false;
    }

    // 🌟 화면(State)에 따른 프롬프트 출력
    private static void printPrompt() {
        System.out.println();
        if (!isLoggedIn) {
            System.out.print("🔒 로그인 (ID PWD) > ");
            return;
        }

        switch (menuState) {
            case 0:
                System.out.print("👤 [" + userRole + "] 1.메뉴조회 2.주문 3.결제확인");
                if ("ADMIN".equalsIgnoreCase(userRole)) System.out.print(" 4.관리자");
                else System.out.print(" 4.전체내역 5.쿠폰관리");
                System.out.print(" > ");
                break;

            case 1: System.out.print("📖 [조회] 식당 (1.학생 2.교직원 3.분식 0.취소) > "); break;
            case 2: System.out.print("🛒 [주문] 식당 (1.학생 2.교직원 3.분식 0.취소) > "); break;
            case 15: System.out.print("🖼️ 이미지 다운로드 하시겠습니까? (y/n) > "); break;
            case 16: System.out.print("🖼️ [이미지] 메뉴 ID 입력 (0.취소) > "); break;
            case 17: System.out.print("🖼️ [이미지] 저장할 파일명 (Enter=기본값) > "); break;
            case 21: System.out.print("📅 [주문] 날짜 (1.오늘 또는 YYYY-MM-DD 입력, 0.취소) > "); break;
            case 3: System.out.print("📝 [주문] 메뉴ID 수량 (예: 101 2, 0.취소) > "); break;
            case 4: System.out.print("💳 [결제] 1.카드 2.쿠폰 3.복합 0.취소 > "); break;
            case 5: System.out.print("🎁 [결제] 쿠폰 ID 입력 > "); break;
            case 6: System.out.print("🎟️ [쿠폰] 1.조회 2.구매 0.뒤로 > "); break;

            // 관리자
            case 10: System.out.print("⚙️ [관리자] 1.메뉴관리 2.가격/쿠폰 3.리포트 0.메인 > "); break;
            case 11: System.out.print("📝 [메뉴] 1.수동등록 2.CSV업로드 3.CSV다운로드 0.뒤로 > "); break;
            case 12: System.out.print("💰 [가격] 1.설정 2.쿠폰정책 0.뒤로 > "); break;
            case 13: System.out.print("📈 [리포트] 1.주문 2.매출 0.뒤로 > "); break;

            // CSV 업로드/다운로드
            case 60: System.out.print("📤 [CSV업로드] 식당 (1.학생 2.교직원 3.분식 0.취소) > "); break;
            case 61: System.out.print("📤 [CSV업로드] CSV 데이터 또는 파일경로 (.txt/.csv) > "); break;
            case 70: System.out.print("📥 [CSV다운로드] 식당 (1.학생 2.교직원 3.분식 0.취소) > "); break;
            case 71: System.out.print("📥 [CSV다운로드] 저장할 파일명 (예: menu.csv) > "); break;

            // 메뉴 등록 단계
            case 50: System.out.print("📝 [1/8] 식당ID (1.학생 2.교직원 3.분식) > "); break;
            case 51: System.out.print("📝 [2/8] 시간대 (BREAKFAST/LUNCH/DINNER) > "); break;
            case 52: System.out.print("📝 [3/8] 날짜 (YYYY-MM-DD) > "); break;
            case 53: System.out.print("📝 [4/8] 메뉴명 > "); break;
            case 54: System.out.print("📝 [5/8] 기본 가격 (숫자) > "); break;
            case 55: System.out.print("📝 [6/8] 학생 가격 (숫자) > "); break;
            case 56: System.out.print("📝 [7/8] 교직원 가격 (숫자) > "); break;
            case 57: System.out.print("📝 [8/8] 학기 입력 (예: 2025-2) > "); break;

            default: System.out.print("입력 > ");
        }
    }

    // 🌟 입력 처리 및 패킷 생성
    private static TlvPacket createRequestPacket(String input, Scanner scanner) {
        if (!isLoggedIn) {
            String[] parts = input.split("\\s+");
            if (parts.length == 2) return new TlvPacket(Protocol.TYPE_LOGIN_REQ, "ID:" + parts[0] + " PWD:" + parts[1]);
            System.out.println("⚠️ ID와 비밀번호를 공백으로 구분하여 입력하세요.");
            return null;
        }

        // [0. 메인]
        if (menuState == 0) {
            switch (input) {
                case "1": menuState = 1; return null;
                case "2": menuState = 2; return null;
                case "3":
                    System.out.print("   ↳ 💳 조회할 주문 ID: ");
                    if(scanner.hasNextLine()) {
                        String orderId = scanner.nextLine();
                        return new TlvPacket(Protocol.TYPE_PAYMENT_REQ, "METHOD:SELECT ORDER:" + orderId);
                    }
                    return null;
                case "4":
                    if ("ADMIN".equalsIgnoreCase(userRole)) menuState = 10;
                    else return new TlvPacket(Protocol.TYPE_GENERAL_REQ, "ORDER_LIST TOKEN:" + authToken);
                    return null;
                case "5":
                    if (!"ADMIN".equalsIgnoreCase(userRole)) { menuState = 6; return null; }
                    return null;
                default: System.out.println("⚠️ 잘못된 선택입니다."); return null;
            }
        }

        // [1. 조회] & [2. 주문(식당선택)]
        else if (menuState == 1 || menuState == 2) {
            String rest = getRestaurantType(input);
            if (rest == null) {
                if(input.equals("0")) menuState = 0;
                else System.out.println("⚠️ 1, 2, 3 중에서 선택하세요.");
                return null;
            }
            tempRestId = rest;

            if (menuState == 1) {
                // 조회: 오늘 날짜로 바로 조회
                String payload = String.format("TOKEN:%s RESTAURANT:%s DATE:%s TIME:ALL",
                        authToken, rest, LocalDate.now());
                menuState = 15; // 이미지 다운로드 여부
                return new TlvPacket(Protocol.TYPE_MENU_LIST_REQ, payload);
            } else {
                // 주문: 날짜 선택 단계로
                menuState = 21;
                return null;
            }
        }

        // [15. 메뉴 조회 후 이미지 다운로드 여부]
        else if (menuState == 15) {
            if (input.equalsIgnoreCase("y")) {
                menuState = 16;
                return null;
            } else {
                menuState = 0;
                return null;
            }
        }

        // [16. 이미지 다운로드 - 메뉴ID 입력]
        else if (menuState == 16) {
            if (input.equals("0")) {
                menuState = 0;
                return null;
            }
            tempMenuId = input;
            menuState = 17;
            return null;
        }

        // [17. 이미지 다운로드 - 파일명 입력]
        else if (menuState == 17) {
            String fileName = input.trim();
            if (fileName.isEmpty()) {
                fileName = "menu_" + tempMenuId + ".jpg";
            }
            if (!fileName.endsWith(".jpg") && !fileName.endsWith(".png") && !fileName.endsWith(".jpeg")) {
                fileName += ".jpg";
            }
            tempImageFileName = fileName;
            menuState = 0;
            return new TlvPacket(Protocol.TYPE_IMG_DOWN_REQ, "MENU:" + tempMenuId);
        }

        // [21. 주문 - 날짜 선택]
        else if (menuState == 21) {
            String date;
            if (input.equals("0")) {
                menuState = 0;
                return null;
            } else if (input.equals("1")) {
                date = LocalDate.now().toString();
            } else if (input.matches("\\d{4}-\\d{2}-\\d{2}")) {
                date = input;
            } else {
                System.out.println("⚠️ 1(오늘) 또는 날짜(YYYY-MM-DD) 형식으로 입력하세요.");
                return null;
            }
            tempDate = date;

            String payload = String.format("TOKEN:%s RESTAURANT:%s DATE:%s TIME:ALL",
                    authToken, tempRestId, date);
            menuState = 3;
            return new TlvPacket(Protocol.TYPE_MENU_LIST_REQ, payload);
        }

        // [3. 주문(메뉴선택)]
        else if (menuState == 3) {
            if ("0".equals(input)) {
                menuState = 0;
                System.out.println("주문 취소됨");
                return null;
            }
            String[] parts = input.split("\\s+");
            if (parts.length < 2) { System.out.println("⚠️ 메뉴ID와 수량을 공백으로 구분해 입력하세요."); return null; }
            return new TlvPacket(Protocol.TYPE_ORDER_REQ,
                    String.format("TOKEN:%s SCHEDULE:%s QTY:%s", authToken, parts[0], parts[1]));
        }

        // [4~6] 결제/쿠폰
        else if (menuState == 4) {
            switch (input) {
                case "1": menuState = 0; return new TlvPacket(Protocol.TYPE_PAYMENT_REQ, String.format("TOKEN:%s METHOD:CARD ORDER:%s", authToken, tempOrderId));
                case "2": tempPayMethod = "COUPON"; menuState = 5; return null;
                case "3": tempPayMethod = "MIXED"; menuState = 5; return null;
                case "0": menuState = 0; return null;
            }
        }
        else if (menuState == 5) {
            menuState = 0;
            return new TlvPacket(Protocol.TYPE_PAYMENT_REQ, String.format("TOKEN:%s METHOD:%s ORDER:%s COUPON:%s", authToken, tempPayMethod, tempOrderId, input));
        }
        else if (menuState == 6) {
            if ("1".equals(input)) return new TlvPacket(Protocol.TYPE_GENERAL_REQ, "COUPON_LIST TOKEN:" + authToken);
            if ("2".equals(input)) {
                System.out.print("   ↳ 구매 수량: ");
                String qty = scanner.nextLine();
                return new TlvPacket(Protocol.TYPE_GENERAL_REQ, "COUPON_BUY TOKEN:" + authToken + " QUANTITY:" + qty);
            }
            if ("0".equals(input)) { menuState = 0; return null; }
        }

        // --- 관리자 기능 ---
        else if (menuState >= 10) {
            return handleAdminFlow(input);
        }

        return null;
    }

    // 🌟 관리자 로직
    private static TlvPacket handleAdminFlow(String input) {
        if (menuState == 10) {
            switch (input) {
                case "1": menuState = 11; currentAdminAction = null; return null;
                case "2": menuState = 12; return null;
                case "3": menuState = 13; return null;
                case "0": menuState = 0; return null;
                default: System.out.println("⚠️ 잘못된 입력"); return null;
            }
        }
        else if (menuState == 11) {
            switch(input) {
                case "1": menuState = 50; return null;
                case "2": menuState = 60; return null;
                case "3": menuState = 70; return null;
                case "0": menuState = 10; return null;
                default: System.out.println("⚠️ 잘못된 입력"); return null;
            }
        }
        // [60. CSV 업로드] 식당 선택
        else if (menuState == 60) {
            if (!input.matches("[1-3]")) {
                if ("0".equals(input)) { menuState = 11; return null; }
                System.out.println("⚠️ 1, 2, 3 중 선택하세요.");
                return null;
            }
            tempRestId = input;
            menuState = 61;
            return null;
        }
        // [61. CSV 업로드] CSV 데이터 입력
        else if (menuState == 61) {
            if (input.trim().isEmpty()) {
                System.out.println("⚠️ CSV 데이터를 입력하세요.");
                return null;
            }

            String csvData = input;
            // 파일 경로면 파일에서 읽기
            if (input.endsWith(".txt") || input.endsWith(".csv")) {
                try {
                    java.io.File file = new java.io.File(input);
                    if (file.exists()) {
                        csvData = new String(java.nio.file.Files.readAllBytes(file.toPath())).trim();
                        System.out.println("📄 파일에서 읽음: " + csvData);
                    } else {
                        System.out.println("⚠️ 파일을 찾을 수 없음: " + input);
                        return null;
                    }
                } catch (Exception e) {
                    System.out.println("⚠️ 파일 읽기 오류: " + e.getMessage());
                    return null;
                }
            }

            String payload = String.format("UPLOAD|%s|%s", tempRestId, csvData);
            menuState = 11;
            return new TlvPacket(Protocol.TYPE_ADMIN_MENU_REQ, payload);
        }
        // [70. CSV 다운로드] 식당 선택
        else if (menuState == 70) {
            if (!input.matches("[1-3]")) {
                if ("0".equals(input)) { menuState = 11; return null; }
                System.out.println("⚠️ 1, 2, 3 중 선택하세요.");
                return null;
            }
            tempRestId = input;
            menuState = 71;
            return null;
        }
        // [71. CSV 다운로드] 파일명 입력
        else if (menuState == 71) {
            String fileName = input.trim();
            if (fileName.isEmpty()) {
                System.out.println("⚠️ 파일명을 입력하세요.");
                return null;
            }
            if (!fileName.endsWith(".csv") && !fileName.endsWith(".txt")) {
                fileName += ".csv";
            }
            tempCsvFileName = fileName;

            String payload = String.format("GET_CSV|%s", tempRestId);
            menuState = 11;
            return new TlvPacket(Protocol.TYPE_ADMIN_MENU_REQ, payload);
        }
        else if (menuState == 12) {
            menuState = 10;
            if("1".equals(input)) return new TlvPacket(Protocol.TYPE_ADMIN_REQ, "ADMIN_PRICE SET");
            if("2".equals(input)) return new TlvPacket(Protocol.TYPE_ADMIN_COUPON_REQ, "POLICY_CHECK");
            return null;
        }
        else if (menuState == 13) {
            menuState = 10;
            if("1".equals(input)) return new TlvPacket(Protocol.TYPE_ADMIN_STATS_REQ, "ORDER");
            if("2".equals(input)) return new TlvPacket(Protocol.TYPE_ADMIN_STATS_REQ, "SALES");
            return null;
        }

        // 🌟 [50+. 메뉴 등록 폼]
        else if (menuState >= 50 && menuState <= 57) {
            if (menuState == 50) {
                if(!input.matches("[1-3]")) { System.out.println("⚠️ 1, 2, 3 중 입력하세요."); return null; }
                tempRestId = input; menuState = 51; return null;
            }
            if (menuState == 51) {
                if(!input.matches("(?i)BREAKFAST|LUNCH|DINNER")) { System.out.println("⚠️ BREAKFAST, LUNCH, DINNER 중 입력하세요."); return null; }
                tempMealTime = input.toLowerCase(); menuState = 52; return null;
            }
            if (menuState == 52) {
                if(!input.matches("\\d{4}-\\d{2}-\\d{2}")) { System.out.println("⚠️ 날짜 형식(YYYY-MM-DD)을 확인하세요."); return null; }
                tempDate = input; menuState = 53; return null;
            }
            if (menuState == 53) {
                if(input.trim().isEmpty()) { System.out.println("⚠️ 메뉴명을 입력하세요."); return null; }
                tempMenuName = input; menuState = 54; return null;
            }
            if (menuState == 54) {
                if(!input.matches("\\d+")) { System.out.println("⚠️ 숫자만 입력하세요."); return null; }
                tempBasePrice = input; menuState = 55; return null;
            }
            if (menuState == 55) {
                if(!input.matches("\\d+")) { System.out.println("⚠️ 숫자만 입력하세요."); return null; }
                tempStudentPrice = input; menuState = 56; return null;
            }
            if (menuState == 56) {
                if(!input.matches("\\d+")) { System.out.println("⚠️ 숫자만 입력하세요."); return null; }
                tempProfPrice = input; menuState = 57; return null;
            }
            if (menuState == 57) {
                if(input.trim().isEmpty()) { System.out.println("⚠️ 학기를 입력하세요."); return null; }
                String semester = input.trim();

                String payload = String.format("ADD|%s|%s|%s|%s|%s|%s|%s|%s",
                        tempRestId, tempMealTime, tempDate, tempMenuName,
                        tempBasePrice, tempStudentPrice, tempProfPrice, semester);

                menuState = 11;
                return new TlvPacket(Protocol.TYPE_ADMIN_MENU_REQ, payload);
            }
        }

        return null;
    }

    private static void processServerResponse(DataInputStream dis) throws IOException {
        TlvPacket res = TlvPacket.receive(dis);
        String msg = res.getValueAsString();

        switch (res.type) {
            case Protocol.TYPE_LOGIN_RES:
                if (msg.contains("LOGIN_SUCCESS")) {
                    isLoggedIn = true;
                    if (msg.contains("ROLE:")) userRole = msg.split("ROLE:")[1].split("\\s+")[0];
                    if (msg.contains("TOKEN:")) authToken = msg.split("TOKEN:")[1].split("\\s+")[0];
                    System.out.println("\n🎉 로그인 성공!");
                } else System.out.println("❌ " + msg);
                break;

            case Protocol.TYPE_ORDER_RES:
                if (msg.contains("ORDER_SUCCESS")) {
                    System.out.println("✅ " + msg);
                    try {
                        tempOrderId = msg.split("ORDER_ID:")[1].split("\\s+")[0];
                        menuState = 4;
                    } catch(Exception e) { menuState = 0; }
                } else {
                    System.out.println("❌ " + msg);
                    menuState = 0;
                }
                break;

            // 이미지 다운로드 응답
            case Protocol.TYPE_IMG_DOWN_RES:
                if (res.value != null && res.value.length > 0) {
                    try {
                        java.nio.file.Files.write(java.nio.file.Path.of(tempImageFileName), res.value);
                        System.out.println("✅ 이미지 저장 완료: " + tempImageFileName + " (" + res.value.length + " bytes)");
                    } catch (Exception e) {
                        System.out.println("⚠️ 이미지 저장 실패: " + e.getMessage());
                    }
                } else {
                    System.out.println("⚠️ 이미지 데이터가 없습니다. (해당 메뉴에 이미지가 등록되지 않음)");
                }
                tempImageFileName = null;
                tempMenuId = null;
                break;

            case Protocol.TYPE_MENU_LIST_RES:
            case Protocol.TYPE_PAYMENT_RES:
            case Protocol.TYPE_SUCCESS_RES:
            case Protocol.TYPE_ADMIN_STATS_RES:
            case Protocol.TYPE_GENERAL_RES:
                // CSV 다운로드 응답이면 파일로 저장
                if (msg.startsWith("[CSV]") && tempCsvFileName != null) {
                    try {
                        String csvContent = msg.substring(msg.indexOf("\n") + 1);
                        java.nio.file.Files.writeString(java.nio.file.Path.of(tempCsvFileName), csvContent);
                        System.out.println("✅ 파일 저장 완료: " + tempCsvFileName);
                        System.out.println("📄 내용:\n" + csvContent);
                    } catch (Exception e) {
                        System.out.println("⚠️ 파일 저장 실패: " + e.getMessage());
                        System.out.println(msg);
                    }
                    tempCsvFileName = null;
                } else {
                    System.out.println("\n" + msg);
                }
                break;

            case Protocol.TYPE_ERROR:
                System.out.println("❌ 오류: " + msg);
                if(menuState < 50 && menuState >= 2) menuState = 0;
                else if (menuState >= 50) menuState = 11;
                break;
        }
    }

    private static String getRestaurantType(String input) {
        if ("1".equals(input)) return "STUDENT";
        if ("2".equals(input)) return "FACULTY";
        if ("3".equals(input)) return "SNACK";
        return null;
    }
}


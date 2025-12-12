package org.example;

import java.io.*;
import java.net.*;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Scanner;
import java.util.Set;

public class ClientApp {

    private static final String MIDDLE_SERVER_HOST = "0.tcp.jp.ngrok.io";
    private static final int MIDDLE_SERVER_PORT = 17362;

    private static Socket cliSocket = null;
    private static DataInputStream dis = null;
    private static DataOutputStream dos = null;

    private static boolean isLoggedIn = false;
    private static String authToken = null;
    private static String userRole = null;

    private static int menuState = 0;

    private static String currentAdminAction = null;
    private static String tempOrderId = null;
    private static String tempPayMethod = null;

    private static String tempMenuId;
    private static String tempRestId, tempMealTime, tempDate, tempMenuName, tempBasePrice, tempStudentPrice, tempProfPrice, tempSemester;
    private static String tempCsvFileName = null;

    private static Set<String> validMenuIds = new HashSet<>();

    public static void main(String args[]) {
        Scanner scanner = new Scanner(System.in);
        connectToServer();

        while (true) {
            try {
                if (cliSocket == null || cliSocket.isClosed()) {
                    System.out.println("🔄 서버 재연결...");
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
                    } else throw new SocketException("연결 끊김");
                }

            } catch (Exception e) {
                System.out.println("⚠️ 오류: " + e.getMessage());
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
        } catch (IOException e) { return false; }
    }

    private static void cleanup() {
        try {
            if (dos != null) dos.close();
            if (cliSocket != null) cliSocket.close();
        } catch (IOException e) {}
        cliSocket = null;
        isLoggedIn = false;
        validMenuIds.clear();
    }

    private static void printPrompt() {
        System.out.println();
        if (!isLoggedIn) {
            System.out.print("👤 1.로그인 0.종료 > "); // 로그인/종료 메뉴 추가
            return;
        }
        if (!isLoggedIn) { System.out.print("🔒 로그인 (ID PWD) > "); return; }

        //[12/10일자 menuState==0 - 로그아웃 기능 추가하도록 수정--------------------------------------------------
        if (menuState == 0) {
            // ▼▼▼ 이 줄을 수정합니다. ▼▼▼
            System.out.print("👤 [" + userRole + "] 1.메뉴조회 2.주문 3.결제확인" +
                    ("ADMIN".equals(userRole) ? " 4.관리자" : " 4.전체내역 5.쿠폰관리") + " 0.로그아웃 > "); // 🌟 0.로그아웃 추가
            return;
        }

        if (menuState == 15) {
            System.out.print("🖼️ 이미지 다운로드할 메뉴 ID 입력 (0: 건너뛰기) > ");
            return;
        }

        if (menuState == 70) {
            System.out.print("📥 [CSV다운로드] 식당 (1.학생 2.교직원 3.분식 0.취소) > ");
            return;
        }
        if (menuState == 71) {
            System.out.print("📥 [CSV다운로드] 저장할 파일명 (예: menu.csv) > ");
            return;
        }
        if (menuState == 91) {
            System.out.print("🗑️ 삭제할 메뉴의 ID를 입력하세요 (0: 취소) > ");
            return;
        }
        if (menuState == 89) {
            System.out.println("🔧 [수정 항목 선택]");
            System.out.println("1. 전체 수정");
            System.out.println("2. 이름 수정");
            System.out.println("3. 가격 수정");
            System.out.println("4. 날짜 수정");
            System.out.println("5. 시간대 수정");
            if (!"3".equals(tempRestId)) {
                System.out.println("6. 상세 구성품 수정");
            }
            System.out.println("0. 취소");
            System.out.print("선택 > ");
            return;
        }

        try {
            new TlvPacket(Protocol.TYPE_UI_REQ, String.valueOf(menuState)).send(dos);
            TlvPacket res = TlvPacket.receive(dis);

            if (res.type == Protocol.TYPE_UI_RES) {
                String text = res.getValueAsString();
                if (text.contains("\n")) System.out.print(text);
                else System.out.print(text);
            } else {
                System.out.print("입력 > ");
            }
        } catch (IOException e) {
            System.out.print("통신 오류 > ");
        }
    }

    private static TlvPacket createRequestPacket(String input, Scanner scanner) {
        if (!isLoggedIn) {
            switch (input) {
                case "1": // 1.로그인 선택
                    System.out.print("🔒 ID PWD 입력 > ");
                    String loginInput = scanner.nextLine().trim();
                    String[] parts = loginInput.split("\\s+");
                    if (parts.length == 2) {
                        return new TlvPacket(Protocol.TYPE_LOGIN_REQ, "ID:" + parts[0] + " PWD:" + parts[1]);
                    }
                    System.out.println("⚠️ ID 암호 형식 오류.");
                    return null;
                case "0": // 0.종료 선택
                    System.out.println("👋 종료합니다.");
                    System.exit(0); // 프로그램 종료
                    return null;
                default:
                    System.out.println("⚠️ 잘못된 선택입니다. (1: 로그인, 0: 종료)");
                    return null;
            }
        }

        if (menuState == 0) {
            switch (input) {
                case "1": menuState = 1; return null;
                case "2": menuState = 2; return null;
                case "3":
                    System.out.print("주문ID: ");
                    if(scanner.hasNextLine()) return new TlvPacket(Protocol.TYPE_PAYMENT_REQ, "METHOD:SELECT ORDER:" + scanner.nextLine());
                    return null;
                case "4":
                    if ("ADMIN".equalsIgnoreCase(userRole)) { menuState = 10; return null; }
                    else return new TlvPacket(Protocol.TYPE_GENERAL_REQ, "ORDER_LIST TOKEN:" + authToken);
                case "5":
                    if (!"ADMIN".equalsIgnoreCase(userRole)) { menuState = 6; return null; }
                    return null;
                case "0": // 🌟 로그아웃 처리 추가
                    logout();
                    return null;
                default: System.out.println("⚠️ 잘못된 선택입니다."); return null;
            }
        }

        else if (menuState == 1 || menuState == 2) {
            String rest = getRestaurantType(input);
            if (rest == null) { if("0".equals(input)) menuState=0; return null; }
            String payload = String.format("TOKEN:%s RESTAURANT:%s DATE:%s TIME:ALL STATUS:AVAILABLE", authToken, rest, LocalDate.now().toString());
            TlvPacket pkt = new TlvPacket(Protocol.TYPE_MENU_LIST_REQ, payload);
            if (menuState == 1) menuState = 15;
            else menuState = 3;
            return pkt;
        }

        else if (menuState == 15) {
            if ("0".equals(input)) { menuState = 0; return null; }
            if (!input.matches("\\d+")) { System.out.println("⚠️ 숫자만 입력하세요."); return null; }
            tempMenuId = input;
            menuState = 0;
            return new TlvPacket(Protocol.TYPE_IMG_DOWN_REQ, "MENU:" + input);
        }

        else if (menuState == 3) {
            if ("0".equals(input)) { menuState = 0; return null; }
            String[] parts = input.split("\\s+");
            if (parts.length < 2) { System.out.println("⚠️ 메뉴ID 수량 입력 (0:취소)"); return null; }
            if (!validMenuIds.contains(parts[0])) { System.out.println("❌ 없는 메뉴ID"); return null; }
            return new TlvPacket(Protocol.TYPE_ORDER_REQ, String.format("TOKEN:%s SCHEDULE:%s QTY:%s", authToken, parts[0], parts[1]));
        }

        else if (menuState == 4) {
            switch (input) {
                case "1":
                    menuState = 0;
                    return new TlvPacket(Protocol.TYPE_PAYMENT_REQ, String.format("TOKEN:%s METHOD:CARD ORDER:%s", authToken, tempOrderId));
                case "2":
                    tempPayMethod = "COUPON"; menuState = 5;
                    System.out.println("🎫 쿠폰 목록 조회 중...");
                    return new TlvPacket(Protocol.TYPE_GENERAL_REQ, "COUPON_LIST TOKEN:" + authToken);
                case "3":
                    tempPayMethod = "MIXED"; menuState = 5;
                    System.out.println("🎫 쿠폰 목록 조회 중...");
                    return new TlvPacket(Protocol.TYPE_GENERAL_REQ, "COUPON_LIST TOKEN:" + authToken);
                case "0":
                    System.out.println("🔄 취소 중...");
                    menuState = 0;
                    return new TlvPacket(Protocol.TYPE_GENERAL_REQ, "ORDER_CANCEL ORDER:" + tempOrderId);
                default: System.out.println("⚠️ 선택 오류"); return null;
            }
        }

        else if (menuState == 5) {
            if ("0".equals(input)) { menuState = 4; tempPayMethod = null; return null; }
            return new TlvPacket(Protocol.TYPE_PAYMENT_REQ, String.format("TOKEN:%s METHOD:%s ORDER:%s COUPON:%s", authToken, tempPayMethod, tempOrderId, input));
        }

        else if (menuState == 6) {
            if ("1".equals(input)) return new TlvPacket(Protocol.TYPE_GENERAL_REQ, "COUPON_LIST TOKEN:" + authToken);
            if ("2".equals(input)) {
                System.out.println("🔄 구매 가능 목록 조회 중...");
                // 61번 상태로 가기 전에 목록을 요청하는 패킷을 보냄 (응답을 받으면 61번 상태가 됨)
                // TYPE_GENERAL_REQ에 새로운 키워드를 실어 보냅니다.
                // 주의: 서버의 handleRequest(Dispatcher)가 'GET_BUYABLE_COUPONS'를 처리하도록 해야 함.
                // 만약 RequestDispatcher에 별도 분기가 없다면, 아래 로직을 위해
                // RequestDispatcher에 case 처리를 추가하거나, 기존 handleCouponBalance 등을 재활용해야 합니다.
                // 여기서는 가장 간단하게 새로운 커맨드를 보낸다고 가정합니다.
                return new TlvPacket(Protocol.TYPE_GENERAL_REQ, "GET_BUYABLE_COUPONS");
            }
            if ("0".equals(input)) { menuState = 0; return null; }
        }

        else if (menuState == 61) {
            // ❌ 기존 코드: 1~4까지만 입력 가능하도록 제한되어 있어, 새로운 쿠폰 ID(5 이상) 입력 시 작동 안 함
            if ("0".equals(input)) {
                menuState = 6; // 이전 단계(쿠폰 관리 메인)로 돌아감
                return null;
            }

            // 🌟 [수정 코드] 숫자라면 무엇이든 입력 가능하도록 변경 (\d+)
            if (!input.matches("\\d+")) {
                System.out.println("⚠️ 올바른 숫자 ID를 입력하세요.");
                return null;
            }

            tempRestId = input;
            menuState = 62;     // 수량 입력 단계로 이동
            return null;        // null을 리턴해야 메인 루프가 다시 돌면서 62번 UI(수량 질문)를 출력함
        }
        else if (menuState == 62) {
            if ("0".equals(input)) {
                menuState = 61; // 이전 단계(쿠폰 종류 선택)로 돌아감
                return null;
            }
            if (!input.matches("\\d+")) return null;

            menuState = 6; // 완료 후 쿠폰 메인으로
            // POLICY 파라미터에 위에서 입력받은 ID를 넣어서 보냄
            return new TlvPacket(Protocol.TYPE_GENERAL_REQ, String.format("COUPON_BUY TOKEN:%s POLICY:%s COUNT:%s", authToken, tempRestId, input));
        }

        else if (menuState >= 10) return handleAdminFlow(input);

        return null;
    }

    private static TlvPacket handleAdminFlow(String input) {
        if (menuState == 10) {
            switch(input) {
                case "1": menuState = 11; return null;
                case "2": menuState = 12; return null;
                case "3": menuState = 13; return null;
                case "4": return new TlvPacket(Protocol.TYPE_ADMIN_ALL_ORDER_REQ, "");
                case "5": return new TlvPacket(Protocol.TYPE_ADMIN_ALL_PAYMENT_REQ, "");
                case "0": menuState = 0; return null;
            }
        }
        else if (menuState == 11) {
            switch(input) {
                case "1": currentAdminAction="SET"; menuState=50; return null;
                case "2": currentAdminAction="UPDATE"; menuState=800; return null;
                // ▼▼▼▼▼▼▼▼▼▼ 이 부분을 90으로 수정하세요 ▼▼▼▼▼▼▼▼▼▼
                case "3": currentAdminAction="DELETE"; menuState=90; return null;
                // ▲▲▲▲▲▲▲▲▲▲ 여기까지 수정 ▲▲▲▲▲▲▲▲▲▲
                case "4": currentAdminAction="UPLOAD"; menuState=60; return null;
                case "5": currentAdminAction="GET_CSV"; menuState=70; return null;
                case "6": currentAdminAction="IMG_UPLOAD"; menuState=95; return null;
                case "0": menuState=10; return null;
            }
        }
        else if (menuState == 12) {
            switch(input) {
                case "1": menuState = 124; return null; // 학기별 가격 설정 시작
                case "2": menuState = 72 ; return null;
                case "0": menuState = 10; return null;
            }
        }
        else if (menuState == 124) { // 학기 입력
            tempSemester = input;
            menuState = 125;
            return null;
        }
        else if (menuState == 125) { // 인상/인하 가격 입력
            menuState = 10;
            return new TlvPacket(Protocol.TYPE_ADMIN_REQ, String.format("ADMIN_PRICE SET|%s|%s", tempSemester, input));
        }
        else if (menuState == 121) { tempBasePrice = input; menuState = 122; return null; }
        else if (menuState == 122) { tempStudentPrice = input; menuState = 123; return null; }
        else if (menuState == 123) {
            menuState = 10;
            return new TlvPacket(Protocol.TYPE_ADMIN_REQ, String.format("ADMIN_PRICE SET|%s|%s|%s", tempBasePrice, tempStudentPrice, input));
        }

        else if (menuState == 13) {
            switch(input) {
                case "1": menuState = 130; return null; // 기간별 조회
                case "2": menuState = 132; return null; // 식당별 조회
                case "3": menuState = 134; return null; // 🌟 시간대별 이용 현황
                case "4": // 전체 주문 내역 (기존)
                    menuState = 10;
                    return new TlvPacket(Protocol.TYPE_ADMIN_STATS_REQ, "SALES");
                case "0": menuState = 10; return null;
            }
        }
        else if (menuState == 130) {
            switch(input) {
                case "1": menuState = 131; return null;
                case "2": menuState = 133; return null;
                case "0": menuState = 13; return null;
            }
        }
        else if (menuState == 131) { // 월별 조회
            menuState = 10;
            return new TlvPacket(Protocol.TYPE_ADMIN_STATS_REQ, "STATS_BY_MONTH|" + input);
        }
        else if (menuState == 132) { // 식당별 조회
            if (!input.matches("[1-3]")) { System.out.println("⚠️ 1~3 사이의 숫자를 입력하세요."); return null; }
            menuState = 10;
            return new TlvPacket(Protocol.TYPE_ADMIN_STATS_REQ, "STATS_BY_RESTAURANT|" + input);
        }
        else if (menuState == 133) { // 학기별 조회
            menuState = 10;
            return new TlvPacket(Protocol.TYPE_ADMIN_STATS_REQ, "STATS_BY_SEMESTER|" + input);
        }
        // 🌟 [추가] 시간대별 이용 현황 입력 흐름
        else if (menuState == 134) { // 식당 선택
            if (!input.matches("[1-3]")) { System.out.println("⚠️ 1~3 사이의 숫자를 입력하세요."); return null; }
            tempRestId = input; // 식당 ID 임시 저장
            menuState = 135;    // 날짜 입력 단계로
            return null;
        }
        else if (menuState == 135) { // 날짜 입력 후 서버 요청
            String date = input;
            menuState = 10; // 완료 후 관리자 메인으로
            return new TlvPacket(Protocol.TYPE_ADMIN_STATS_REQ, "STATS_BY_TIME_USAGE|" + tempRestId + "|" + date);
        }
        // ▲▲▲▲▲▲▲▲▲▲ 여기까지 교체 ▲▲▲▲▲▲▲▲▲▲
        // 2. 쿠폰 관리 메뉴 (72) - 신규 등록 or 목록 조회
        else if (menuState == 72) {
            switch(input) {
                case "1": // 신규 정책 등록 -> 가격 입력 단계로 이동
                    menuState = 73;
                    return null;
                case "2": // 쿠폰 정책 목록 조회
                    // 상태는 72(쿠폰관리 메뉴)로 유지하여 목록 출력 후 다시 메뉴를 볼 수 있게 함
                    return new TlvPacket(Protocol.TYPE_ADMIN_COUPON_REQ, "LIST_POLICIES");
                case "0": // 뒤로가기
                    menuState = 12;
                    return null;
            }
        }

        // 3. 신규 등록: 가격 입력 (73)
        else if (menuState == 73) {
            if ("0".equals(input)) { menuState = 72; return null; } // 취소
            if (!input.matches("\\d+")) { System.out.println("⚠️ 숫자만 입력하세요."); return null; }

            tempBasePrice = input; // 가격을 임시 변수에 저장
            menuState = 74;        // 유효기간 입력 단계로 이동
            return null;
        }

        // 4. 신규 등록: 유효기간 입력 및 서버 전송 (74)
        else if (menuState == 74) {
            if ("0".equals(input)) { menuState = 72; return null; } // 취소
            if (!input.matches("\\d+")) { System.out.println("⚠️ 숫자만 입력하세요."); return null; }

            String expireDay = input;
            menuState = 72; // 등록 완료 후 쿠폰 관리 메뉴로 복귀

            // 서버로 [ADD_POLICY | 가격 | 유효기간] 전송
            return new TlvPacket(Protocol.TYPE_ADMIN_COUPON_REQ,
                    "ADD_POLICY|" + tempBasePrice + "|" + expireDay);
        }

        if (menuState == 800) {
            if (!input.matches("[1-3]")) { if("0".equals(input)) { menuState=11; return null; } System.out.println("⚠️ 1~3 선택"); return null; }
            tempRestId = input;
            currentAdminAction = "UPDATE_SHOW_LIST";
            return new TlvPacket(Protocol.TYPE_ADMIN_MENU_REQ, "LIST_BY_REST|" + input + "|STATUS:AVAILABLE");
        }
        if (menuState == 80) {
            if ("0".equals(input)) {
                menuState = 11;
                return null;
            }
            if (!validMenuIds.contains(input)) {
                System.out.println("❌ 없는 메뉴ID입니다. 목록에서 ID를 확인해주세요.");
                menuState = 800;
                return null;
            }
            tempMenuId = input;
            menuState = 89;
            return null;
        }
        if (menuState == 89) {
            if ("6".equals(input) && "3".equals(tempRestId)) {
                System.out.println("⚠️ 분식 메뉴는 상세 구성품을 수정할 수 없습니다.");
                return null;
            }
            switch(input) {
                case "1": menuState = 81; return null;
                case "2": menuState = 840; return null;
                case "3": menuState = 850; return null;
                case "4": menuState = 830; return null;
                case "5": menuState = 820; return null;
                case "6": menuState = 841; return null;
                case "0": menuState = 11; return null;
                default: System.out.println("⚠️ 잘못된 선택"); return null;
            }
        }

        if (menuState == 841) {
            menuState = 11;
            return new TlvPacket(Protocol.TYPE_ADMIN_MENU_REQ, "UPDATE_COMPOSITION|" + tempMenuId + "|" + input);
        }
        if (menuState == 840) { menuState=11; return new TlvPacket(Protocol.TYPE_ADMIN_MENU_REQ, "UPDATE_NAME|"+tempMenuId+"|"+input); }
        if (menuState == 830) { menuState=11; return new TlvPacket(Protocol.TYPE_ADMIN_MENU_REQ, "UPDATE_DATE|"+tempMenuId+"|"+input); }
        if (menuState == 820) { menuState=11; return new TlvPacket(Protocol.TYPE_ADMIN_MENU_REQ, "UPDATE_TIME|"+tempMenuId+"|"+input.toUpperCase()); }

        if (menuState == 850) { tempBasePrice = input; menuState = 860; return null; }
        if (menuState == 860) { tempStudentPrice = input; menuState = 870; return null; }
        if (menuState == 870) {
            menuState = 11;
            return new TlvPacket(Protocol.TYPE_ADMIN_MENU_REQ, String.format("UPDATE_PRICE|%s|%s|%s|%s", tempMenuId, tempBasePrice, tempStudentPrice, input));
        }

        if (menuState >= 81 && menuState <= 881) {
            if(menuState==81) { tempRestId=input; menuState=82; return null; }
            if(menuState==82) { tempMealTime=input; menuState=83; return null; }
            if(menuState==83) { tempDate=input; menuState=84; return null; }
            if(menuState==84) { tempMenuName=input; menuState=85; return null; }
            if(menuState==85) { tempBasePrice=input; menuState=86; return null; }
            if(menuState==86) { tempStudentPrice=input; menuState=87; return null; }
            if(menuState==87) { tempProfPrice=input; menuState=88; return null; }
            if(menuState==88) {
                tempSemester = input;
                if ("1".equals(tempRestId) || "2".equals(tempRestId)) {
                    menuState = 881;
                    return null;
                } else {
                    String payload = String.format("UPDATE|%s|%s|%s|%s|%s|%s|%s|%s|%s|%s",
                            tempMenuId, tempRestId, tempMealTime, tempDate, tempMenuName,
                            tempBasePrice, tempStudentPrice, tempProfPrice, tempSemester, " ");
                    menuState=11;
                    return new TlvPacket(Protocol.TYPE_ADMIN_MENU_REQ, payload);
                }
            }
            if(menuState==881) {
                String menuItems = input.isEmpty() ? " " : input;
                String payload = String.format("UPDATE|%s|%s|%s|%s|%s|%s|%s|%s|%s|%s",
                        tempMenuId, tempRestId, tempMealTime, tempDate, tempMenuName,
                        tempBasePrice, tempStudentPrice, tempProfPrice, tempSemester, menuItems);
                menuState=11;
                return new TlvPacket(Protocol.TYPE_ADMIN_MENU_REQ, payload);
            }
        }

        if (menuState == 60) { tempRestId = input; menuState = 65; return null; }
        if (menuState == 65) {
            String csvData = input;
            if(input.toLowerCase().endsWith(".csv") || input.toLowerCase().endsWith(".txt")) {
                try {
                    File file = new File(input);
                    if(!file.exists()) file = new File("src/main/java/org/example/" + input);
                    if(file.exists()) csvData = new String(java.nio.file.Files.readAllBytes(file.toPath())).trim();
                    else { System.out.println("⚠️ 파일 없음"); return null; }
                } catch(Exception e) { System.out.println("⚠️ 파일 오류"); return null; }
            }
            menuState=11; currentAdminAction=null;
            return new TlvPacket(Protocol.TYPE_ADMIN_MENU_REQ, "UPLOAD|" + tempRestId + "|" + csvData);
        }
        if (menuState == 70) {
            if (!input.matches("[1-3]")) { if ("0".equals(input)) { menuState = 11; return null; } System.out.println("⚠️ 1~3 사이의 숫자를 입력하세요."); return null; }
            tempRestId = input;
            menuState = 71;
            return null;
        }
        if (menuState == 71) {
            if (!input.toLowerCase().endsWith(".csv") && !input.toLowerCase().endsWith(".txt")) { input += ".csv"; }
            tempCsvFileName = input;
            menuState=11;
            return new TlvPacket(Protocol.TYPE_ADMIN_MENU_REQ, "GET_CSV|" + tempRestId);
        }
        if (menuState == 90) { // 🗑️ [삭제] 메뉴 목록을 조회할 식당을 선택하세요
            if (!input.matches("[1-3]")) {
                if ("0".equals(input)) {
                    menuState = 11;
                    currentAdminAction = null;
                    return null;
                }
                System.out.println("⚠️ 1~3 사이의 숫자를 입력하세요.");
                return null;
            }
            currentAdminAction = "DELETE_SHOW_LIST"; // 응답 처리를 위한 플래그 설정
            // '수정' 때와 동일한 서버 요청(LIST_BY_REST)을 재사용하여 메뉴 목록을 요청합니다.
            return new TlvPacket(Protocol.TYPE_ADMIN_MENU_REQ, "LIST_BY_REST|" + input);
        }
        if (menuState == 91) { // 🗑️ [삭제] 위 목록에서 삭제할 메뉴의 ID를 입력하세요
            if ("0".equals(input)) {
                menuState = 11;
                currentAdminAction = null;
                return null;
            }
            if (!input.matches("\\d+")) {
                System.out.println("⚠️ 숫자 ID를 입력하세요.");
                return null;
            }
            if (!validMenuIds.contains(input)) {
                System.out.println("❌ 없는 메뉴ID입니다. 목록에서 ID를 확인해주세요.");
                return null;
            }
            menuState = 11; // 완료 후 메뉴 관리로 복귀
            currentAdminAction = null;
            // 서버에 최종적으로 '비활성화' 요청을 보냅니다.
            return new TlvPacket(Protocol.TYPE_ADMIN_MENU_REQ, "DELETE|" + input);
        }
        if (menuState == 95) {
            if (!input.matches("\\d+")) { System.out.println("⚠️ 숫자만 입력하세요."); return null; }
            tempMenuId = input;
            menuState = 96;
            return null;
        }
        if (menuState == 96) {
            try {
                String cleanPath = input.replace("\"", "");
                File file = new File(cleanPath);
                if (!file.exists()) { System.out.println("⚠️ 파일이 존재하지 않습니다: " + file.getAbsolutePath()); menuState = 11; return null; }
                byte[] fileData = java.nio.file.Files.readAllBytes(file.toPath());
                ByteArrayOutputStream byteStream = new ByteArrayOutputStream();
                new DataOutputStream(byteStream).writeInt(Integer.parseInt(tempMenuId));
                byteStream.write(fileData);
                menuState = 11;
                return new TlvPacket(Protocol.TYPE_ADMIN_IMG_UPLOAD, byteStream.toByteArray());
            } catch(Exception e) { System.out.println("⚠️ 이미지 파일 처리 중 오류: " + e.getMessage()); menuState = 11; return null; }
        }

        if (menuState >= 50 && menuState <= 58) {
            if(menuState==50) { tempRestId=input; menuState=51; return null; }
            // ▼▼▼▼▼▼▼▼▼▼ 이 if(menuState==51) 블록을 아래 코드로 교체하세요 ▼▼▼▼▼▼▼▼▼▼
            if(menuState==51) {
                String mealTime = input.toLowerCase();

                // 🌟 [핵심 수정] 식당별 운영 시간 규칙을 클라이언트에서 직접 검증
                boolean isValid = false;
                if ("1".equals(tempRestId) && (mealTime.equals("breakfast") || mealTime.equals("lunch"))) {
                    // 학생식당: 아침, 점심
                    isValid = true;
                } else if ("2".equals(tempRestId) && (mealTime.equals("lunch") || mealTime.equals("dinner"))) {
                    // 교직원식당: 점심, 저녁
                    isValid = true;
                } else if ("3".equals(tempRestId) && (mealTime.equals("lunch") || mealTime.equals("dinner"))) {
                    // 분식당: 점심, 저녁
                    isValid = true;
                }

                if (!isValid) {
                    System.out.println("❌ 오류: 해당 식당은 그 시간대에 운영하지 않습니다. 다시 입력해주세요.");
                    // menuState를 51로 유지하여, 다음 루프에서 다시 시간대 입력을 받도록 함
                    return null;
                }

                // 검증을 통과한 경우에만 다음 단계로 진행
                tempMealTime = mealTime;
                menuState = 52;
                return null;
            }
            // ▲▲▲▲▲▲▲▲▲▲ 여기까지 교체 ▲▲▲▲▲▲▲▲▲▲
            if(menuState==52) { tempDate=input; menuState=53; return null; }
            if(menuState==53) { tempMenuName=input; menuState=54; return null; }
            if(menuState==54) { tempBasePrice=input; menuState=55; return null; }
            if(menuState==55) { tempStudentPrice=input; menuState=56; return null; }
            if(menuState==56) { tempProfPrice=input; menuState=57; return null; }
            if(menuState==57) {
                tempSemester = input;
                if ("1".equals(tempRestId) || "2".equals(tempRestId)) {
                    menuState = 58;
                    return null;
                } else {
                    String payload = String.format("ADD|%s|%s|%s|%s|%s|%s|%s|%s|%s",
                            tempRestId, tempMealTime, tempDate, tempMenuName,
                            tempBasePrice, tempStudentPrice, tempProfPrice, tempSemester, " ");
                    menuState=11;
                    return new TlvPacket(Protocol.TYPE_ADMIN_MENU_REQ, payload);
                }
            }
            if(menuState==58) {
                String menuItems = input.isEmpty() ? " " : input;
                String payload = String.format("ADD|%s|%s|%s|%s|%s|%s|%s|%s|%s",
                        tempRestId, tempMealTime, tempDate, tempMenuName,
                        tempBasePrice, tempStudentPrice, tempProfPrice, tempSemester,
                        menuItems);
                menuState=11;
                currentAdminAction=null;
                return new TlvPacket(Protocol.TYPE_ADMIN_MENU_REQ, payload);
            }
        }

        return null;
    }

    private static void processServerResponse(DataInputStream dis) throws IOException {
        TlvPacket res = TlvPacket.receive(dis);

        if (res.type == Protocol.TYPE_IMG_DOWN_RES) {
            saveImageFile(res.value);
            return;
        }

        String msg = res.getValueAsString();

        if (("UPDATE_SHOW_LIST".equals(currentAdminAction) || "DELETE_SHOW_LIST".equals(currentAdminAction)) && res.type == Protocol.TYPE_SUCCESS_RES) {
            System.out.println("\n" + msg); // 서버로부터 받은 메뉴 리스트 출력
            extractMenuIds(msg); // 🌟 삭제할 ID 유효성 검사를 위해 목록에서 ID 추출

            if ("UPDATE_SHOW_LIST".equals(currentAdminAction)) {
                menuState = 80; // '수정'일 경우 -> ID 입력(80)으로
            } else {
                menuState = 91; // '삭제'일 경우 -> ID 입력(91)으로
            }
            currentAdminAction = null; // 플래그 초기화
            return;
        }

        switch (res.type) {
            case Protocol.TYPE_LOGIN_RES:
                if (msg.contains("SUCCESS")) {
                    isLoggedIn = true;
                    if(msg.contains("ROLE:")) userRole = msg.split("ROLE:")[1].split("\\s+")[0];
                    if(msg.contains("TOKEN:")) authToken = msg.split("TOKEN:")[1].split("\\s+")[0];
                    System.out.println("🎉 성공");
                } else {
                    System.out.println("❌ " + msg);
                }
                break;

            case Protocol.TYPE_MENU_LIST_RES:
                System.out.println("\n" + msg);
                extractMenuIds(msg);
                break;

            case Protocol.TYPE_ORDER_RES:
                if (msg.contains("SUCCESS")) {
                    System.out.println("🧾 [주문생성] 주문번호: " + msg.split("ORDER_ID:")[1].split("\\s+")[0]);
                    tempOrderId = msg.split("ORDER_ID:")[1].split("\\s+")[0];
                    menuState = 4;
                } else {
                    System.out.println("❌ " + msg);
                    menuState = 0;
                }
                break;

            case Protocol.TYPE_PAYMENT_RES:
            case Protocol.TYPE_SUCCESS_RES:
                if (tempCsvFileName != null) {
                    saveCsvFile(msg);
                } else {
                    System.out.println("\n" + msg);
                    if (res.type == Protocol.TYPE_PAYMENT_RES) {
                        menuState = 0;
                        tempOrderId = null;
                        tempPayMethod = null;
                    }else if (msg.contains("COUPON_PURCHASE_SUCCESS")) {
                        menuState = 6;
                    }
                }
                break;

            case Protocol.TYPE_ERROR:
                System.out.println("❌ 오류: " + msg);
                if (menuState == 4 || menuState == 5) {
                    System.out.println("🔄 결제 방법을 다시 선택해주세요.");
                    menuState = 4;
                    tempPayMethod = null;
                } else if (menuState == 61 || menuState == 62) { // 🌟 쿠폰 구매 중 오류 (잘못된 ID 등)
                    System.out.println("🔄 쿠폰 메뉴로 돌아갑니다.");
                    menuState = 6;
                }
                // 🌟 [수정] 메뉴 등록 중 시간대 오류 발생 시, 다시 시간대 입력 단계(51)로 유지
                else if (menuState == 52) { // 51에서 입력을 마치고 52로 넘어갔는데 에러가 온 경우
                    System.out.println("🔄 올바른 시간대를 다시 입력해주세요.");
                    menuState = 51; // 시간대 입력 단계로 되돌림
                    // tempMealTime 등 잘못 입력된 임시 변수 초기화는 필요하다면 여기서 수행
                }
                // 관리자 메뉴 등록/수정 중 그 외 오류일 경우
                else if (menuState >= 50 || menuState >= 80 || menuState == 800) {
                    menuState = 11; // 메뉴 관리 메뉴로 복귀
                }
                else {
                    menuState = 0;
                }
                break;
            case Protocol.TYPE_GENERAL_RES:
                // 쿠폰 목록을 받았을 경우 (헤더 텍스트로 식별)
                if (msg.contains("[구매 가능 쿠폰 목록]")) {
                    System.out.println("\n" + msg);
                    menuState = 61; // 🌟 핵심: 여기서 상태를 61(ID입력)로 변경해야 다음 입력이 ID로 처리됨
                }
                // 내 쿠폰 목록 조회 등 일반적인 경우
                else {
                    System.out.println("\n" + msg);
                }
                break;

            default:
                System.out.println("\n" + msg);
                break;
        }
    }


    private static boolean handleForeignKeyError(String msg) {
        if (msg.contains("a foreign key constraint fails")) {
            System.out.println("\n❌ [삭제 실패] 해당 메뉴에 연결된 주문 내역이 존재합니다.");
            System.out.println("ℹ️ 메뉴를 삭제하려면, 먼저 해당 메뉴와 관련된 모든 주문을 삭제하거나 다른 메뉴로 변경해야 합니다.");
            menuState = 11;
            currentAdminAction = null;
            return true;
        }
        return false;
    }

    private static void saveCsvFile(String msg) {
        try {
            if (msg != null && msg.startsWith("[CSV]")) {
                String content = msg.substring(msg.indexOf("\n") + 1);
                File file = new File(tempCsvFileName);
                try (FileWriter fw = new FileWriter(file)) {
                    fw.write(content);
                    fw.flush();
                }
                System.out.println("✅ CSV 저장 완료: " + file.getAbsolutePath());
            } else {
                System.out.println("ℹ️ " + (msg == null || msg.trim().isEmpty() ? "서버로부터 받은 데이터가 없습니다." : msg));
            }
        } catch (Exception e) { System.out.println("⚠️ CSV 저장 실패"); }
    }

    private static void saveImageFile(byte[] imageData) {
        if (imageData == null || imageData.length == 0) {
            System.out.println("❌ 다운로드할 이미지가 없거나, 해당 메뉴에 이미지가 존재하지 않습니다.");
            return;
        }
        String fileName = "downloaded_image_" + tempMenuId + ".jpg";
        try (FileOutputStream fos = new FileOutputStream(fileName)) {
            fos.write(imageData);
            System.out.println("✅ 이미지 저장 완료: " + new File(fileName).getAbsolutePath());
        } catch (IOException e) {
            System.out.println("⚠️ 이미지 파일 저장 중 오류 발생: " + e.getMessage());
        }
        tempMenuId = null;
    }

    private static void extractMenuIds(String msg) {
        validMenuIds.clear();
        String[] lines = msg.split("\n");
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;
            String[] cols = trimmed.split("\t");
            if (cols.length > 0 && cols[0].matches("\\d+")) validMenuIds.add(cols[0]);
        }
    }

    private static String getRestaurantType(String input) {
        if("1".equals(input)) return "STUDENT"; if("2".equals(input)) return "FACULTY"; if("3".equals(input)) return "SNACK";
        if(!"0".equals(input)) System.out.println("⚠️ 잘못된 입력");
        return null;
    }

    private static void logout() {
        isLoggedIn = false;
        authToken = null;
        userRole = null;
        menuState = 0;
        validMenuIds.clear();
        tempOrderId = null;
        tempPayMethod = null;
        tempMenuId = null;
        currentAdminAction = null;
        tempRestId = tempMealTime = tempDate = tempMenuName = tempBasePrice = tempStudentPrice = tempProfPrice = tempSemester = null;
        tempCsvFileName = null;
        System.out.println("👋 로그아웃 되었습니다.");
    }
}
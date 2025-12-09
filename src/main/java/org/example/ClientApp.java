package org.example;

import java.io.*;
import java.net.*;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Scanner;
import java.util.Set;

public class ClientApp {

    private static final String MIDDLE_SERVER_HOST = "172.30.82.145";
    private static final int MIDDLE_SERVER_PORT = 6000;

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
        if (!isLoggedIn) { System.out.print("🔒 로그인 (ID PWD) > "); return; }

        if (menuState == 0) {
            System.out.print("👤 [" + userRole + "] 1.메뉴조회 2.주문 3.결제확인" +
                    ("ADMIN".equals(userRole) ? " 4.관리자" : " 4.전체내역 5.쿠폰관리") + " > ");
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
            String[] parts = input.split("\\s+");
            if (parts.length == 2) return new TlvPacket(Protocol.TYPE_LOGIN_REQ, "ID:" + parts[0] + " PWD:" + parts[1]);
            System.out.println("⚠️ ID 암호 입력"); return null;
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
                default: System.out.println("⚠️ 잘못된 선택입니다."); return null;
            }
        }

        else if (menuState == 1 || menuState == 2) {
            String rest = getRestaurantType(input);
            if (rest == null) { if("0".equals(input)) menuState=0; return null; }
            String payload = String.format("TOKEN:%s RESTAURANT:%s DATE:%s TIME:ALL", authToken, rest, LocalDate.now().toString());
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
            if ("2".equals(input)) { menuState = 61; return null; }
            if ("0".equals(input)) { menuState = 0; return null; }
        }

        else if (menuState == 61) {
            if (!input.matches("[1-4]")) return null;
            tempRestId = input; menuState = 62; return null;
        }
        else if (menuState == 62) {
            if (!input.matches("\\d+")) return null;
            menuState = 6;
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
                case "4": menuState = 14; return new TlvPacket(Protocol.TYPE_ADMIN_ALL_ORDER_REQ, "");
                case "5": return new TlvPacket(Protocol.TYPE_ADMIN_ALL_PAYMENT_REQ, "");
                case "0": menuState = 0; return null;
            }
        }
        else if (menuState == 11) {
            switch(input) {
                case "1": currentAdminAction="SET"; menuState=50; return null;
                case "2": currentAdminAction="UPDATE"; menuState=800; return null;
                case "3": currentAdminAction="DELETE"; menuState=90; return null;
                case "4": currentAdminAction="UPLOAD"; menuState=60; return null;
                case "5": currentAdminAction="GET_CSV"; menuState=70; return null;
                case "6": currentAdminAction="IMG_UPLOAD"; menuState=95; return null;
                case "0": menuState=10; return null;
            }
        }
        else if (menuState == 12) {
            switch(input) {
                case "1": menuState = 124; return null; // 학기별 가격 설정 시작
                case "2": menuState = 10; return new TlvPacket(Protocol.TYPE_ADMIN_COUPON_REQ, "POLICY_CHECK");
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
                case "1": menuState = 130; return null;
                case "2": menuState = 132; return null;
                case "3": menuState = 10; return new TlvPacket(Protocol.TYPE_ADMIN_STATS_REQ, "SALES");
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
        else if (menuState == 131) { menuState = 10; return new TlvPacket(Protocol.TYPE_ADMIN_STATS_REQ, "STATS_BY_MONTH|" + input); }
        else if (menuState == 132) {
            if (!input.matches("[1-3]")) { System.out.println("⚠️ 1~3 사이의 숫자를 입력하세요."); return null; }
            menuState = 10;
            return new TlvPacket(Protocol.TYPE_ADMIN_STATS_REQ, "STATS_BY_RESTAURANT|" + input);
        }
        else if (menuState == 133) { menuState = 10; return new TlvPacket(Protocol.TYPE_ADMIN_STATS_REQ, "STATS_BY_SEMESTER|" + input); }

        if (menuState == 800) {
            if (!input.matches("[1-3]")) { if("0".equals(input)) { menuState=11; return null; } System.out.println("⚠️ 1~3 선택"); return null; }
            tempRestId = input;
            currentAdminAction = "UPDATE_SHOW_LIST";
            return new TlvPacket(Protocol.TYPE_ADMIN_MENU_REQ, "LIST_BY_REST|" + input);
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
        if (menuState == 90) {
            if (!input.matches("[1-3]")) {
                if ("0".equals(input)) {
                    menuState = 11;
                    currentAdminAction = null;
                    return null;
                }
                System.out.println("⚠️ 1~3 사이의 숫자를 입력하세요.");
                return null;
            }
            currentAdminAction = "DELETE_SHOW_LIST";
            return new TlvPacket(Protocol.TYPE_ADMIN_MENU_REQ, "LIST_BY_REST|" + input);
        }
        if (menuState == 91) {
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
            menuState = 11;
            currentAdminAction = null;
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
            if(menuState==51) { tempMealTime=input.toLowerCase(); menuState=52; return null; }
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

    // ▼▼▼▼▼▼▼▼▼▼ 이 메소드 전체를 복사해서 기존 processServerResponse 메소드를 대체하세요 ▼▼▼▼▼▼▼▼▼▼

    private static void processServerResponse(DataInputStream dis) throws IOException {
        TlvPacket res = TlvPacket.receive(dis);

        // 이미지 응답은 별도 처리
        if (res.type == Protocol.TYPE_IMG_DOWN_RES) {
            saveImageFile(res.value);
            return;
        }

        String msg = res.getValueAsString();

        // '수정' 또는 '삭제'를 위해 메뉴 목록을 받은 경우의 특별 처리
        if (("UPDATE_SHOW_LIST".equals(currentAdminAction) || "DELETE_SHOW_LIST".equals(currentAdminAction)) && res.type == Protocol.TYPE_SUCCESS_RES) {
            System.out.println("\n" + msg); // 서버로부터 받은 메뉴 리스트 출력

            if ("UPDATE_SHOW_LIST".equals(currentAdminAction)) {
                menuState = 80; // '수정'일 경우 -> ID 입력(80)으로
            } else {
                menuState = 90; // '삭제'일 경우 -> ID 입력(90)으로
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
                    menuState = 4; // 결제 단계로 이동
                } else {
                    System.out.println("❌ " + msg);
                    menuState = 0; // 주문 실패 시 메인으로
                }
                break;

            case Protocol.TYPE_PAYMENT_RES:
            case Protocol.TYPE_SUCCESS_RES:
                if (tempCsvFileName != null) {
                    saveCsvFile(msg);
                } else {
                    System.out.println("\n" + msg);
                    if (res.type == Protocol.TYPE_PAYMENT_RES) {
                        menuState = 0; // 결제 성공 시 메인으로
                        tempOrderId = null;
                        tempPayMethod = null;
                    }
                }
                break;

            // 🌟 [핵심 수정] 에러 처리 로직 추가
            case Protocol.TYPE_ERROR:
                System.out.println("❌ 오류: " + msg);
                // 결제 시도 중(쿠폰 선택, 쿠폰 ID 입력) 발생한 오류일 경우
                if (menuState == 4 || menuState == 5) {
                    System.out.println("🔄 결제 방법을 다시 선택해주세요.");
                    menuState = 4; // 결제 방법 선택 단계로 복귀
                    tempPayMethod = null;
                }
                // 관리자 메뉴 등록/수정 중 오류일 경우
                else if (menuState >= 50 || menuState >= 80 || menuState == 800) {
                    menuState = 11; // 메뉴 관리 메뉴로 복귀
                }
                // 그 외의 경우 메인 메뉴로
                else {
                    menuState = 0;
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
}
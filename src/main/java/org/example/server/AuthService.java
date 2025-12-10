package org.example.server;

import java.util.Map;

public class AuthService {
    private final DbManager dbManager;

    public AuthService(DbManager dbManager) {
        this.dbManager = dbManager;
    }

    public String handleLogin(String loginData) {
        String id, pwd;
        try {
            if (loginData.contains(":")) {
                Map<String, String> params = ServiceUtils.parseData(loginData);
                id = params.get("ID");
                pwd = params.get("PWD");
            } else {
                String[] parts = loginData.split("\\s+", 2);
                id = (parts.length > 0) ? parts[0] : null;
                pwd = (parts.length > 1) ? parts[1] : null;
            }

            if (id == null || pwd == null) return "Error: ID 또는 비밀번호 누락";

            String role = dbManager.authenticateUser(id, pwd);
            if (role != null) {
                String query = String.format("SELECT user_id FROM `User` WHERE id = '%s'", id);
                String result = dbManager.executeQuery(query);
                String userId = "1"; // Default

                String[] lines = result.trim().split("\n");
                if (lines.length > 1) {
                    userId = lines[1].trim().split("\t")[0];
                }

                String mockToken = "TOKEN-" + role.toUpperCase() + "-" + userId + "-" + System.currentTimeMillis();
                return "LOGIN_SUCCESS ROLE:" + role + " TOKEN:" + mockToken + "\n" + createMenuForRole(role);
            } else {
                return "LOGIN_FAIL: 아이디 또는 비밀번호 불일치";
            }
        } catch (Exception e) {
            return "Error: 로그인 처리 중 오류 (" + e.getMessage() + ")";
        }
    }

    public String handleLogout(String data){
        return "LOGOUT_SUCCESS";
    }

    private String createMenuForRole(String role) {
        StringBuilder sb = new StringBuilder();
        sb.append("\n=== ").append(role).append(" Service ===\n");
        if ("STUDENT".equalsIgnoreCase(role)) {
            sb.append("1. 식당 선택 및 메뉴 조회\n2. 주문 하기\n3. 결제 상태 확인\n4. 쿠폰 구매 및 잔액 조회\n0. 로그아웃\n");
        } else if ("ADMIN".equalsIgnoreCase(role)) {
            sb.append("1. 메뉴 조회\n2. 주문하기\n3. 결제 확인\n4. 관리자 메뉴\n0. 로그아웃\n");
        } else {
            sb.append("1. 식당 선택 및 메뉴 조회\n2. 주문 하기\n3. 결제 상태 확인\n4. 쿠폰 구매 및 잔액 조회\n0. 로그아웃\n");
        }
        return sb.toString();
    }
}
package org.example.server;

import java.util.Map;

/**
 * AuthService 클래스
 *
 * [목적]
 * - 사용자 인증(로그인/로그아웃) 관련 비즈니스 로직을 처리합니다.
 * - DbManager를 통해 User 테이블과 상호작용합니다.
 *
 * [주요 기능]
 * 1. handleLogin(): 사용자 인증 및 세션 토큰 생성
 * 2. handleLogout(): 로그아웃 처리
 * 3. createMenuForRole(): 사용자 권한에 따른 메뉴 텍스트 생성
 *
 * [호출 흐름]
 * MiddleServer → RequestDispatcher → AuthService → DbManager
 */
public class AuthService {
    /**
     * dbManager: 데이터베이스 쿼리 실행을 담당하는 객체
     * - 생성자를 통해 주입받아 사용 (의존성 주입)
     */
    private final DbManager dbManager;

    /**
     * 생성자: DbManager 의존성 주입
     *
     * @param dbManager DB 연결 및 쿼리 실행을 담당하는 객체
     */
    public AuthService(DbManager dbManager) {
        this.dbManager = dbManager;
    }

    /**
     * handleLogin 메서드: 사용자 로그인 처리
     *
     * [처리 흐름]
     * 1. 로그인 데이터 파싱 (ID, PWD 추출)
     * 2. DbManager.authenticateUser()로 인증 수행
     * 3. 인증 성공 시:
     *    - User 테이블에서 user_id 조회
     *    - 세션 토큰 생성 (형식: TOKEN-[권한]-[사용자ID]-[타임스탬프])
     *    - 사용자 권한에 맞는 메뉴 텍스트 생성
     *    - "LOGIN_SUCCESS ROLE:[권한] TOKEN:[토큰]" + 메뉴 반환
     * 4. 인증 실패 시: "LOGIN_FAIL: 아이디 또는 비밀번호 불일치" 반환
     *
     * @param loginData 로그인 데이터
     *                  - 형식1: "ID:[아이디] PWD:[비밀번호]" (권장)
     *                  - 형식2: "[아이디] [비밀번호]" (공백 구분, 호환성)
     * @return 로그인 결과 메시지
     *         - 성공: "LOGIN_SUCCESS ROLE:STUDENT TOKEN:TOKEN-STUDENT-1-1234567890\n[메뉴텍스트]"
     *         - 실패: "LOGIN_FAIL: 아이디 또는 비밀번호 불일치"
     *         - 오류: "Error: [오류메시지]"
     */
    public String handleLogin(String loginData) {
        String id, pwd;
        try {
            // ===== 1단계: 로그인 데이터 파싱 =====
            if (loginData.contains(":")) {
                // 형식1: "ID:user1 PWD:pass123" (KEY:VALUE 형식)
                Map<String, String> params = ServiceUtils.parseData(loginData);
                id = params.get("ID");
                pwd = params.get("PWD");
            } else {
                // 형식2: "user1 pass123" (공백 구분)
                String[] parts = loginData.split("\\s+", 2);
                id = (parts.length > 0) ? parts[0] : null;
                pwd = (parts.length > 1) ? parts[1] : null;
            }

            // ID 또는 비밀번호 누락 검증
            if (id == null || pwd == null) {
                return "Error: ID 또는 비밀번호 누락";
            }

            // ===== 2단계: 사용자 인증 =====
            // DbManager.authenticateUser()가 User 테이블에서 ID/PWD 확인
            // 성공 시 user_type(STUDENT/FACULTY/ADMIN) 반환, 실패 시 null 반환
            String role = dbManager.authenticateUser(id, pwd);

            if (role != null) {
                // ===== 3단계: 인증 성공 - user_id 조회 =====
                String query = String.format("SELECT user_id FROM `User` WHERE id = '%s'", id);
                String result = dbManager.executeQuery(query);
                String userId = "1"; // 기본값

                // 쿼리 결과에서 user_id 추출
                // 결과 형식: "user_id\n123\n"
                String[] lines = result.trim().split("\n");
                if (lines.length > 1) {
                    userId = lines[1].trim().split("\t")[0];
                }

                // ===== 4단계: 세션 토큰 생성 =====
                // 형식: TOKEN-[권한]-[사용자ID]-[현재시각밀리초]
                // 예: TOKEN-STUDENT-1-1733912345678
                // 주의: 실무에서는 JWT나 세션 관리 시스템 사용 필요
                String mockToken = "TOKEN-" + role.toUpperCase() + "-" + userId + "-" + System.currentTimeMillis();

                // ===== 5단계: 응답 메시지 생성 =====
                // "LOGIN_SUCCESS ROLE:STUDENT TOKEN:TOKEN-STUDENT-1-123456789\n[메뉴텍스트]"
                return "LOGIN_SUCCESS ROLE:" + role + " TOKEN:" + mockToken + "\n" + createMenuForRole(role);
            } else {
                // ===== 인증 실패 =====
                return "LOGIN_FAIL: 아이디 또는 비밀번호 불일치";
            }
        } catch (Exception e) {
            // ===== 예외 처리 (DB 오류, 파싱 오류 등) =====
            return "Error: 로그인 처리 중 오류 (" + e.getMessage() + ")";
        }
    }

    /**
     * handleLogout 메서드: 로그아웃 처리
     *
     * [동작]
     * - 현재는 단순히 성공 메시지만 반환
     * - 실무에서는 세션 무효화, 토큰 블랙리스트 등록 등 필요
     *
     * @param data 로그아웃 요청 데이터 (현재는 사용하지 않음)
     * @return "LOGOUT_SUCCESS"
     */
    public String handleLogout(String data){
        return "LOGOUT_SUCCESS";
    }

    /**
     * createMenuForRole 메서드: 사용자 권한에 따른 메뉴 텍스트 생성
     *
     * [역할]
     * - 로그인 성공 후 클라이언트에 표시할 메뉴 목록을 생성
     * - 사용자 권한(STUDENT/FACULTY/ADMIN)에 따라 다른 메뉴 표시
     *
     * [메뉴 구성]
     * - STUDENT: 1.메뉴조회 2.주문 3.결제확인 4.쿠폰 0.로그아웃
     * - ADMIN: 1.메뉴조회 2.주문 3.결제확인 4.관리자메뉴 0.로그아웃
     * - 기타(FACULTY 등): STUDENT와 동일
     *
     * @param role 사용자 권한 (STUDENT, FACULTY, ADMIN)
     * @return 메뉴 텍스트
     *         예: "\n=== STUDENT Service ===\n1. 식당 선택 및 메뉴 조회\n..."
     */
    private String createMenuForRole(String role) {
        StringBuilder sb = new StringBuilder();

        // 메뉴 헤더 (권한 표시)
        sb.append("\n=== ").append(role).append(" Service ===\n");

        if ("STUDENT".equalsIgnoreCase(role)) {
            // 학생 메뉴
            sb.append("1. 식당 선택 및 메뉴 조회\n");
            sb.append("2. 주문 하기\n");
            sb.append("3. 결제 상태 확인\n");
            sb.append("4. 쿠폰 구매 및 잔액 조회\n");
            sb.append("0. 로그아웃\n");
        } else if ("ADMIN".equalsIgnoreCase(role)) {
            // 관리자 메뉴 (관리자 메뉴 항목 추가)
            sb.append("1. 메뉴 조회\n");
            sb.append("2. 주문하기\n");
            sb.append("3. 결제 확인\n");
            sb.append("4. 관리자 메뉴\n");  // 관리자 전용
            sb.append("0. 로그아웃\n");
        } else {
            // 교직원 및 기타 사용자 (학생과 동일)
            sb.append("1. 식당 선택 및 메뉴 조회\n");
            sb.append("2. 주문 하기\n");
            sb.append("3. 결제 상태 확인\n");
            sb.append("4. 쿠폰 구매 및 잔액 조회\n");
            sb.append("0. 로그아웃\n");
        }

        return sb.toString();
    }
}

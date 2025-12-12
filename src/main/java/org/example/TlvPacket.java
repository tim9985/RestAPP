package org.example;

import java.io.*;
import java.nio.charset.StandardCharsets;

/**
 * TlvPacket 클래스
 *
 * [목적]
 * - TLV(Type-Length-Value) 프로토콜 패킷 구조를 구현합니다.
 * - 클라이언트와 서버 간의 모든 통신은 이 클래스의 객체로 캡슐화되어 전송됩니다.
 *
 * [TLV 구조]
 * ┌──────────┬────────────┬──────────────────┐
 * │ Type(1B) │ Length(4B) │ Value(N bytes)   │
 * └──────────┴────────────┴──────────────────┘
 * - Type: 메시지 종류를 나타내는 1바이트 (Protocol 클래스의 상수 사용)
 * - Length: Value 필드의 길이(바이트 수)를 나타내는 4바이트 정수
 * - Value: 실제 데이터 (문자열 또는 바이너리)
 *
 * [사용 흐름]
 * 1. 송신측: TlvPacket 객체 생성 → send(DataOutputStream) 호출 → 네트워크로 전송
 * 2. 수신측: TlvPacket.receive(DataInputStream) 호출 → TlvPacket 객체 획득
 * 3. 데이터 추출: getValueAsString() 또는 value 필드 직접 접근
 *
 * [예제]
 * // 송신
 * TlvPacket packet = new TlvPacket(Protocol.TYPE_LOGIN_REQ, "ID:user1 PWD:pass123");
 * packet.send(dos);
 *
 * // 수신
 * TlvPacket received = TlvPacket.receive(dis);
 * String data = received.getValueAsString();
 */
public class TlvPacket {
    /**
     * type: 패킷의 종류를 나타내는 1바이트 값
     * - Protocol 클래스에 정의된 상수 사용 (예: Protocol.TYPE_LOGIN_REQ)
     * - 서버는 이 값을 보고 어떤 처리를 할지 결정 (switch-case 문 분기)
     */
    public byte type;

    /**
     * length: value 필드의 바이트 길이 (4바이트 정수)
     * - value가 null이면 0
     * - 네트워크 전송 시 수신측이 정확히 몇 바이트를 읽어야 하는지 알려주는 역할
     */
    public int length;

    /**
     * value: 실제 데이터를 담고 있는 바이트 배열
     * - 문자열 데이터: UTF-8 인코딩된 바이트 배열
     * - 바이너리 데이터: 이미지, 파일 등의 원시 바이트
     */
    public byte[] value;

    /**
     * 생성자 1: 바이트 배열로 TlvPacket 생성
     *
     * [용도]
     * - 바이너리 데이터(이미지, 파일 등)를 전송할 때 사용
     * - 이미 byte[] 형태로 준비된 데이터를 전송할 때 사용
     *
     * @param type  패킷 타입 (Protocol 클래스의 상수)
     * @param value 전송할 바이트 배열 데이터
     *
     * [예제]
     * byte[] imageData = Files.readAllBytes(Paths.get("image.jpg"));
     * TlvPacket packet = new TlvPacket(Protocol.TYPE_IMG_DOWN_RES, imageData);
     */
    public TlvPacket(byte type, byte[] value) {
        this.type = type;
        this.value = value;
        this.length = (value == null) ? 0 : value.length;
    }

    /**
     * 생성자 2: 문자열로 TlvPacket 생성 (편의용)
     *
     * [용도]
     * - 텍스트 기반 메시지를 전송할 때 사용 (가장 많이 사용됨)
     * - 내부적으로 문자열을 UTF-8 인코딩하여 byte[]로 변환 후 생성자 1 호출
     *
     * @param type        패킷 타입 (Protocol 클래스의 상수)
     * @param stringValue 전송할 문자열 데이터
     *
     * [예제]
     * TlvPacket packet = new TlvPacket(Protocol.TYPE_LOGIN_REQ, "ID:user1 PWD:pass123");
     */
    public TlvPacket(byte type, String stringValue) {
        this(type, stringValue.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * send 메서드: TlvPacket을 네트워크 스트림으로 전송
     *
     * [동작 순서]
     * 1. Type(1바이트) 전송
     * 2. Length(4바이트 int) 전송
     * 3. Value(Length 바이트만큼) 전송
     * 4. flush() 호출하여 버퍼 비우기 (즉시 전송 보장)
     *
     * @param dos 전송할 데이터 출력 스트림 (소켓의 OutputStream을 DataOutputStream으로 래핑한 것)
     * @throws IOException 네트워크 오류 시 발생
     *
     * [사용 위치]
     * - ClientApp: 서버에 요청 보낼 때
     * - MiddleServer: 클라이언트에 응답 보낼 때
     */
    public void send(DataOutputStream dos) throws IOException {
        dos.writeByte(type);        // 1. Type 필드 쓰기 (1바이트)
        dos.writeInt(length);       // 2. Length 필드 쓰기 (4바이트)
        if (length > 0) {
            dos.write(value);       // 3. Value 필드 쓰기 (length 바이트)
        }
        dos.flush();                // 4. 버퍼 비우기 (즉시 전송)
    }

    /**
     * receive 메서드: 네트워크 스트림에서 TlvPacket 수신 (정적 메서드)
     *
     * [동작 순서]
     * 1. Type(1바이트) 읽기
     * 2. Length(4바이트 int) 읽기
     * 3. Length만큼 Value 읽기 (readFully 사용으로 정확히 Length 바이트 읽기 보장)
     * 4. 읽은 데이터로 TlvPacket 객체 생성하여 반환
     *
     * @param dis 수신할 데이터 입력 스트림 (소켓의 InputStream을 DataInputStream으로 래핑한 것)
     * @return 수신한 데이터로 구성된 TlvPacket 객체
     * @throws IOException 네트워크 오류, 연결 끊김, EOF 등의 경우 발생
     *
     * [사용 위치]
     * - ClientApp: 서버로부터 응답 받을 때
     * - MiddleServer: 클라이언트로부터 요청 받을 때
     *
     * [주의사항]
     * - readFully()는 정확히 length 바이트를 읽을 때까지 블로킹
     * - 상대방이 연결을 끊으면 EOFException 발생
     */
    public static TlvPacket receive(DataInputStream dis) throws IOException {
        byte type = dis.readByte();   // T 읽기 (1바이트)
        int length = dis.readInt();   // L 읽기 (4바이트)

        byte[] value = new byte[length];
        if (length > 0) {
            dis.readFully(value);     // V 읽기 (length 바이트를 정확히 읽을 때까지 블로킹)
        }

        return new TlvPacket(type, value);
    }

    /**
     * getValueAsString 메서드: value 필드를 문자열로 변환하여 반환
     *
     * [용도]
     * - value가 텍스트 데이터일 때 사용
     * - byte[]를 UTF-8 디코딩하여 String으로 변환
     *
     * @return value를 UTF-8로 디코딩한 문자열, value가 비어있으면 빈 문자열 반환
     *
     * [사용 위치]
     * - 서버/클라이언트 모두 텍스트 기반 메시지 처리 시 사용
     * - 예: String loginData = request.getValueAsString();
     *
     * [주의사항]
     * - value가 이미지 등의 바이너리 데이터인 경우 이 메서드를 사용하면 안 됨
     * - 바이너리 데이터는 value 필드에 직접 접근해야 함
     */
    public String getValueAsString() {
        if (length == 0) return "";
        return new String(value, StandardCharsets.UTF_8);
    }
}

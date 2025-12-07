package org.example;

import java.io.*;
import java.nio.charset.StandardCharsets;

public class TlvPacket {
    public byte type;       // 프로토콜 타입 (1 byte)
    public int length;      // 데이터 길이 (4 byte)
    public byte[] value;    // 실제 데이터 (N byte)

    // 생성자 1: 바이트 배열로 생성 (이미지 등)
    public TlvPacket(byte type, byte[] value) {
        this.type = type;
        this.value = value;
        this.length = (value == null) ? 0 : value.length;
    }

    // 생성자 2: 문자열로 생성 (편의용)
    public TlvPacket(byte type, String stringValue) {
        this(type, stringValue.getBytes(StandardCharsets.UTF_8));
    }

    // [전송] 패킷을 스트림으로 쏘기 (Packing)
    public void send(DataOutputStream dos) throws IOException {
        dos.writeByte(type);
        dos.writeInt(length);
        if (length > 0) {
            dos.write(value);
        }
        dos.flush();
    }

    // [수신] 스트림에서 패킷 읽어오기 (Unpacking)
    public static TlvPacket receive(DataInputStream dis) throws IOException {
        byte type = dis.readByte();   // T 읽기
        int length = dis.readInt();   // L 읽기

        byte[] value = new byte[length];
        if (length > 0) {
            dis.readFully(value);     // V 읽기 (길이만큼 꽉 채워서)
        }

        return new TlvPacket(type, value);
    }

    // [유틸] 데이터를 문자열로 꺼내기
    public String getValueAsString() {
        if (length == 0) return "";
        return new String(value, StandardCharsets.UTF_8);
    }
}


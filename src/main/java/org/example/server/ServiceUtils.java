package org.example.server;

import java.util.HashMap;
import java.util.Map;

public class ServiceUtils {

    // "KEY:VALUE KEY2:VALUE2" 형태를 Map으로 변환
    public static Map<String, String> parseData(String data) {
        Map<String, String> params = new HashMap<>();
        if (data == null || data.trim().isEmpty()) return params;

        String[] pairs = data.split("\\s+");
        for (String pair : pairs) {
            String[] parts = pair.split(":", 2);
            if (parts.length == 2) {
                params.put(parts[0].toUpperCase(), parts[1]);
            }
        }
        return params;
    }
}


package com.example.shop.modules.pay;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Map;
import java.util.TreeMap;

/**
 * 模拟支付网关签名工具：HMAC-SHA256，按参数名排序拼接。
 * 参与签名字段：orderNo、payNo、result、timestamp、tradeNo。
 */
public final class PaySignUtil {

    private PaySignUtil() {
    }

    public static String sign(Map<String, String> params, String secret) {
        TreeMap<String, String> sorted = new TreeMap<>(params);
        StringBuilder sb = new StringBuilder();
        sorted.forEach((k, v) -> {
            if (v != null && !"sign".equals(k)) {
                if (sb.length() > 0) {
                    sb.append('&');
                }
                sb.append(k).append('=').append(v);
            }
        });
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] raw = mac.doFinal(sb.toString().getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(raw.length * 2);
            for (byte b : raw) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("签名计算失败", e);
        }
    }

    public static boolean verify(Map<String, String> params, String secret, String sign) {
        return sign(params, secret).equalsIgnoreCase(sign == null ? "" : sign);
    }
}

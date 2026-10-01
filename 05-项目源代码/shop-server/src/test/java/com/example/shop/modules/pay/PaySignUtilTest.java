package com.example.shop.modules.pay;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 支付回调签名：HMAC-SHA256，参数按名排序拼接，sign 字段与 null 值不参与。
 */
class PaySignUtilTest {

    private static final String SECRET = "shop-dev-pay-callback-secret";

    private Map<String, String> sampleParams() {
        Map<String, String> p = new HashMap<>();
        p.put("orderNo", "2026100100000001");
        p.put("payNo", "PAY20261001001");
        p.put("result", "SUCCESS");
        p.put("timestamp", "1759286400000");
        p.put("tradeNo", "MOCKabc123");
        return p;
    }

    @Test
    void signIsDeterministic() {
        String a = PaySignUtil.sign(sampleParams(), SECRET);
        String b = PaySignUtil.sign(sampleParams(), SECRET);
        assertEquals(a, b);
        assertEquals(64, a.length(), "HMAC-SHA256 十六进制应为 64 字符");
    }

    @Test
    void parameterOrderDoesNotAffectSignature() {
        Map<String, String> reversed = new TreeMap<>(sampleParams());
        // TreeMap 本身有序，这里用倒序插入的 LinkedHashMap 语义验证：换成不同迭代顺序的 Map
        Map<String, String> shuffled = new HashMap<>();
        shuffled.put("tradeNo", "MOCKabc123");
        shuffled.put("timestamp", "1759286400000");
        shuffled.put("result", "SUCCESS");
        shuffled.put("payNo", "PAY20261001001");
        shuffled.put("orderNo", "2026100100000001");
        assertEquals(PaySignUtil.sign(reversed, SECRET), PaySignUtil.sign(shuffled, SECRET));
    }

    @Test
    void signFieldAndNullValuesAreExcluded() {
        Map<String, String> base = sampleParams();
        Map<String, String> withSign = new HashMap<>(base);
        withSign.put("sign", "deadbeef");
        Map<String, String> withNull = new HashMap<>(base);
        withNull.put("failReason", null);
        assertEquals(PaySignUtil.sign(base, SECRET), PaySignUtil.sign(withSign, SECRET));
        assertEquals(PaySignUtil.sign(base, SECRET), PaySignUtil.sign(withNull, SECRET));
    }

    @Test
    void differentSecretOrParamsYieldDifferentSignature() {
        Map<String, String> other = sampleParams();
        other.put("result", "FAIL");
        assertNotEquals(PaySignUtil.sign(sampleParams(), SECRET), PaySignUtil.sign(other, SECRET));
        assertNotEquals(PaySignUtil.sign(sampleParams(), SECRET), PaySignUtil.sign(sampleParams(), "wrong-secret"));
    }

    @Test
    void verifyIsCaseInsensitiveAndRejectsTampering() {
        String sign = PaySignUtil.sign(sampleParams(), SECRET);
        assertTrue(PaySignUtil.verify(sampleParams(), SECRET, sign));
        assertTrue(PaySignUtil.verify(sampleParams(), SECRET, sign.toUpperCase()));
        assertFalse(PaySignUtil.verify(sampleParams(), SECRET, sign.substring(0, 62) + "00"));
        assertFalse(PaySignUtil.verify(sampleParams(), SECRET, null));
        Map<String, String> tampered = sampleParams();
        tampered.put("amount", "0.01");
        assertFalse(PaySignUtil.verify(tampered, SECRET, sign));
    }
}

package com.geezee.api.payments;

import static org.junit.jupiter.api.Assertions.*;
import com.geezee.api.payments.service.PaystackWebhookService;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;

class PaystackWebhookControllerTest {
    @Test
    void signsOriginalBytesIncludingWhitespaceAndUtf8() throws Exception {
        var key = "test-key";
        var raw = "{ \"event\": \"charge.success\", \"name\": \"’\" }\n".getBytes(StandardCharsets.UTF_8);
        var mac = Mac.getInstance("HmacSHA512");
        mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8),"HmacSHA512"));
        var signature = HexFormat.of().formatHex(mac.doFinal(raw));
        assertTrue(PaystackWebhookService.valid(raw,signature,key));
        assertFalse(PaystackWebhookService.valid(new String(raw,StandardCharsets.UTF_8).trim().getBytes(StandardCharsets.UTF_8),signature,key));
        assertFalse(PaystackWebhookService.valid(raw,signature,"wrong"));
        assertFalse(PaystackWebhookService.valid(raw,"0".repeat(127)+"G",key));
        assertFalse(PaystackWebhookService.valid(raw,null,key));
    }
}

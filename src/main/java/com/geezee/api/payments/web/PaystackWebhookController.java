package com.geezee.api.payments.web;

import com.geezee.api.payments.service.PaystackWebhookService;
import com.geezee.api.web.ApiStatusException;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
class PaystackWebhookController {
    record Receipt(boolean received) {}
    private static final Receipt RECEIVED = new Receipt(true);
    private final PaystackWebhookService webhook;
    PaystackWebhookController(PaystackWebhookService webhook) { this.webhook = webhook; }

    @PostMapping("/webhooks/paystack")
    Receipt receive(HttpServletRequest request,
                    @RequestHeader(value = "Paystack-Signature", required = false) String paystackSignature)
            throws IOException {
        var cached = request.getAttribute(PaystackRawBodyFilter.ATTRIBUTE);
        // The Lambda servlet adapter does not necessarily apply container registrations.
        byte[] raw = cached instanceof byte[] bytes ? bytes : request.getInputStream().readNBytes(1024 * 1024 + 1);
        if (raw.length > 1024 * 1024) {
            throw new ApiStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Payload Too Large");
        }
        webhook.receive(raw, paystackSignature);
        return RECEIVED;
    }
}

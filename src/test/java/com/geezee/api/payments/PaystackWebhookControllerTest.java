package com.geezee.api.payments;

import static org.junit.jupiter.api.Assertions.*;

import com.geezee.api.payments.service.PaystackWebhookService;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class PaystackWebhookControllerTest {
  private static final String WHSEC = "whsec_test_signing_secret";
  private static final Clock CLOCK =
      Clock.fixed(Instant.parse("2026-01-01T12:00:00Z"), ZoneOffset.UTC);

  @Test
  void acceptsPaystackSignatureOnRawBody() {
    long t = CLOCK.instant().getEpochSecond();
    var raw = "{ \"event\": \"charge.success\", \"name\": \"’\" }\n".getBytes(StandardCharsets.UTF_8);
    var header = PaystackWebhookService.formatPaystackSignatureHeader(t, raw, WHSEC);
    assertTrue(PaystackWebhookService.validPaystackSignature(raw, header, WHSEC, CLOCK));
    assertFalse(PaystackWebhookService.validPaystackSignature(
        new String(raw, StandardCharsets.UTF_8).trim().getBytes(StandardCharsets.UTF_8), header, WHSEC, CLOCK));
    assertFalse(PaystackWebhookService.validPaystackSignature(raw, header, "whsec_wrong", CLOCK));
    assertFalse(PaystackWebhookService.validPaystackSignature(raw, null, WHSEC, CLOCK));
  }

  @Test
  void rejectsStaleTimestamps() {
    long t = CLOCK.instant().getEpochSecond() - 400;
    var raw = "{\"event\":\"charge.success\"}".getBytes(StandardCharsets.UTF_8);
    var header = PaystackWebhookService.formatPaystackSignatureHeader(t, raw, WHSEC);
    assertFalse(PaystackWebhookService.validPaystackSignature(raw, header, WHSEC, CLOCK));
  }
}
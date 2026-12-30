package com.geezee.api.ledger;

import static org.junit.jupiter.api.Assertions.*;

import com.geezee.api.ledger.domain.LedgerRows.JournalLine;
import com.geezee.api.ledger.domain.LedgerRows.JournalMetadata;
import com.geezee.api.ledger.domain.LedgerRows.Refund;
import com.geezee.api.ledger.domain.LedgerRows.SettlementMetadata;
import com.geezee.api.ledger.repository.LedgerRepository;
import com.geezee.api.ledger.service.LedgerService;
import com.geezee.api.payments.domain.RefundRecord;
import com.geezee.api.payments.domain.RefundSplit;
import com.geezee.api.web.BadRequestException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class LedgerServiceTest {
    /** Keeps what is posted, so no database is needed. */
    private static final class Books extends LedgerRepository {
        final Map<String, JournalMetadata> entries = new HashMap<>();
        final List<JournalLine> lines = new ArrayList<>();
        long refundsSent, deductions;
        Books() { super(null); }
        @Override public boolean journalExists(String reference) { return entries.containsKey(reference); }
        @Override public boolean insertJournal(String id, String reference, String kind, String description, JournalMetadata metadata) {
            return entries.putIfAbsent(reference, metadata) == null;
        }
        @Override public String activeAccountId(String code) { return code; }
        @Override public void insertLine(String id, String entry, String account, JournalLine line) { lines.add(line); }
        @Override public void insertRefund(Refund refund) {}
        @Override public void linkRefundJournal(String refundId, String journalEntryId) {}
        @Override public long paystackRefundsSent() { return refundsSent; }
        @Override public long settlementDeductions() { return deductions; }
    }

    private final Books books = new Books();
    private final LedgerService ledger = new LedgerService(books);

    private static RefundRecord refund(String method) {
        return new RefundRecord("r1", "order-123", 9_000, 0, 1_000, "percent", 10L, null, null, null, method, "pending", 9_000, "55", null);
    }

    @Test void paystackRefundReducesClearing() {
        ledger.postStoredRefund(refund("paystack"));
        assertEquals(List.of(new JournalLine("4900", 9_000, 0), new JournalLine("1100", 0, 9_000)), books.lines);
    }

    @Test void manualTransferLeavesTheBank() {
        ledger.postRefund(new RefundSplit(9_000, 0, 1_000, 9_000, "percent", 10L), "order-123", "owner", null);
        assertEquals(List.of(new JournalLine("4900", 9_000, 0), new JournalLine("1200", 0, 9_000)), books.lines);
    }

    @Test void settlementWithoutRefundsClearsAllOfIt() {
        assertTrue(ledger.postSettlement("1", 9_850, 150, 10_000));
        assertEquals(List.of(new JournalLine("1200", 9_850, 0), new JournalLine("5100", 150, 0), new JournalLine("1100", 0, 10_000)), books.lines);
    }

    @Test void settlementLessARefundCreditsClearingWithoutTheRefund() {
        books.refundsSent = 9_000L;
        assertTrue(ledger.postSettlement("1", 10_850, 150, 20_000));
        assertEquals(List.of(new JournalLine("1200", 10_850, 0), new JournalLine("5100", 150, 0), new JournalLine("1100", 0, 11_000)), books.lines);
        assertEquals(new SettlementMetadata("1", 9_000), books.entries.get("paystack-settlement:1"));
    }

    @Test void aRefundCannotExplainTwoDeductions() {
        books.refundsSent = 9_000L;
        books.deductions = 9_000L;
        assertThrows(BadRequestException.class, () -> ledger.postSettlement("2", 10_850, 150, 20_000));
        assertEquals(List.of(), books.lines);
    }

    @Test void moneyIsOnlyGivenBackAfterItWasDeducted() {
        assertThrows(BadRequestException.class, () -> ledger.postSettlement("2", 18_850, 150, 10_000));
        books.deductions = 9_000L;
        books.refundsSent = 9_000L;
        assertTrue(ledger.postSettlement("2", 18_850, 150, 10_000));
        assertTrue(books.lines.contains(new JournalLine("1100", 0, 19_000)));
    }

    @Test void aRefundCanUseUpTheWholePayout() {
        books.refundsSent = 9_850L;
        assertTrue(ledger.postSettlement("1", 0, 150, 10_000));
        assertEquals(List.of(new JournalLine("5100", 150, 0), new JournalLine("1100", 0, 150)), books.lines);
    }

    @Test void aBookedSettlementIsADuplicateWhateverItsDeduction() {
        books.entries.put("paystack-settlement:1", new SettlementMetadata("1", 9_000));
        assertFalse(ledger.postSettlement("1", 10_850, 150, 20_000));
    }
}

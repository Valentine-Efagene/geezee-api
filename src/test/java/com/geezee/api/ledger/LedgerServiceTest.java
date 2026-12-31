package com.geezee.api.ledger;

import static org.junit.jupiter.api.Assertions.*;

import com.geezee.api.ledger.domain.LedgerRows.FeeMetadata;
import com.geezee.api.ledger.domain.LedgerRows.JournalLine;
import com.geezee.api.ledger.domain.LedgerRows.JournalMetadata;
import com.geezee.api.ledger.domain.LedgerRows.Refund;
import com.geezee.api.ledger.domain.LedgerRows.SettlementMetadata;
import com.geezee.api.ledger.repository.LedgerRepository;
import com.geezee.api.ledger.service.LedgerService;
import com.geezee.api.orders.domain.OrderRows.Order;
import com.geezee.api.orders.domain.OrderRows.PlanTerms;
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
        final Map<String, Integer> fees = new HashMap<>();
        long refundsSent, deductions;
        boolean deposit;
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
        @Override public boolean holdsDeposit(String orderId) { return deposit; }
        @Override public void lockFees() {}
        @Override public long feesBooked() {
            return lines.stream().filter(line -> line.account().equals("5100")).mapToLong(line -> line.debit() - line.credit()).sum();
        }
        @Override public long paymentFees() { return fees.values().stream().mapToLong(Integer::longValue).sum(); }
        @Override public long settlementFees() {
            return entries.values().stream().mapToLong(m -> m instanceof SettlementMetadata s ? s.feesKobo() : 0).sum();
        }
        @Override public boolean savePaymentFee(String orderId, int fee) { return fees.putIfAbsent(orderId, fee) == null; }
        @Override public void dateFeeAsPaid(String orderId) {}
    }

    private final Books books = new Books();
    private final LedgerService ledger = new LedgerService(books);

    private static RefundRecord refund(String method) {
        return new RefundRecord("r1", "order-123", 9_000, 0, 1_000, "percent", 10L, null, null, null, method, "pending", 9_000, "55", null, "order-123");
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
        assertEquals(new SettlementMetadata("1", 9_000, 150), books.entries.get("paystack-settlement:1"));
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
        books.entries.put("paystack-settlement:1", new SettlementMetadata("1", 9_000, 150));
        assertFalse(ledger.postSettlement("1", 10_850, 150, 20_000));
    }

    private void pay(String id, Integer fee) {
        ledger.postPayment(new Order(id, null, "placed", "Ada", "0803", "ada@example.test", false, null, 10_000, 0, 10_000,
                "token", "GZ-1", null, null, null, null, FULL), "tx-" + id, fee);
    }
    private static final PlanTerms FULL = new PlanTerms("full", "Pay in full", "full", 0, 0, null);
    private static final Order IN_PARTS = new Order("o1", null, "placed", "Ada", "0803", "ada@example.test", false, null, 10_000, 500, 10_500,
            "token", "GZ-1", null, null, null, null, new PlanTerms("p", "Two parts", "installment", 7, 1000, null));

    @Test void partPaymentsAreHeldUntilTheLastOneMakesASale() {
        ledger.postDeposit(IN_PARTS, "p1", 4_000, "tx-1", null);
        ledger.postDeposit(IN_PARTS, "p2", 6_500, "tx-2", 100);
        assertEquals(-10_500, balance("2100"));
        assertEquals(0, balance("4000"));
        ledger.releaseDeposits(IN_PARTS);
        ledger.releaseDeposits(IN_PARTS);
        assertEquals(List.of(0L, -10_000L, -500L, 10_400L), List.of(balance("2100"), balance("4000"), balance("4100"), balance("1100")));
    }

    @Test void aCancelledDepositIsReturnedLessTheFee() {
        ledger.postDeposit(IN_PARTS, "p1", 4_000, "tx-1", null);
        books.deposit = true;
        ledger.postCancellationFee("o1", 400);
        ledger.postStoredRefund(new RefundRecord("r1", "o1", 3_600, 0, 0, "none", null, null, null, null, "paystack", "pending", 3_600, "55", null, "p1"));
        assertEquals(List.of(0L, -400L, 400L, 0L), List.of(balance("2100"), balance("4200"), balance("1100"), balance("4900")));
    }

    private long balance(String account) {
        return books.lines.stream().filter(line -> line.account().equals(account)).mapToLong(line -> line.debit() - line.credit()).sum();
    }

    @Test void feeIsBookedWithThePayment() {
        pay("a", 150);
        assertEquals(List.of(new JournalLine("1100", 10_000, 0), new JournalLine("4000", 0, 10_000),
                new JournalLine("5100", 150, 0), new JournalLine("1100", 0, 150)), books.lines);
        assertEquals(new FeeMetadata("a", "tx-a", 150), books.entries.get("payment-fee:a"));
    }

    @Test void anUnknownFeeIsLeftForLaterAndNoFeeIsNoEntry() {
        pay("a", null);
        pay("b", 0);
        assertEquals(Map.of("b", 0), books.fees);
        assertEquals(0, books.feesBooked());
        assertEquals(2, books.entries.size());
    }

    @Test void payoutDoesNotBookTheFeeAgain() {
        pay("a", 150);
        ledger.postSettlement("1", 9_850, 150, 10_000);
        assertEquals(150, books.feesBooked());
        assertEquals(0, balance("1100"));
        assertEquals(9_850, balance("1200"));
    }

    @Test void payoutBooksOnlyTheFeesThatWereNotKnown() {
        pay("a", null);
        pay("b", 170);
        ledger.postSettlement("1", 19_680, 320, 20_000);
        assertEquals(320, books.feesBooked());
        assertEquals(0, balance("1100"));
        // The payout already covered it.
        assertTrue(ledger.recordMissingFee("a", "a", "tx-a", 150));
        assertFalse(ledger.recordMissingFee("a", "a", "tx-a", 150));
        assertEquals(320, books.feesBooked());
        assertEquals(0, balance("1100"));
    }

    @Test void feesEndUpRightWhenAnotherPaymentsFeeHidesAMissingOne() {
        pay("old", null);
        pay("new", 150);
        ledger.postSettlement("1", 9_850, 150, 10_000);
        assertEquals(150, books.feesBooked());
        ledger.recordMissingFee("old", "old", "tx-old", 150);
        assertEquals(300, books.feesBooked());
        ledger.postSettlement("2", 9_850, 150, 10_000);
        assertEquals(300, books.feesBooked());
        assertEquals(0, balance("1100"));
        assertEquals(19_700, balance("1200"));
    }

    @Test void aPayoutUsedUpByARefundIsKeptEvenWithNothingToMove() {
        pay("a", 150);
        books.refundsSent = 9_850L;
        assertTrue(ledger.postSettlement("1", 0, 150, 10_000));
        assertFalse(ledger.postSettlement("1", 0, 150, 10_000));
        assertEquals(new SettlementMetadata("1", 9_850, 150), books.entries.get("paystack-settlement:1"));
        assertEquals(150, books.feesBooked());
    }
}

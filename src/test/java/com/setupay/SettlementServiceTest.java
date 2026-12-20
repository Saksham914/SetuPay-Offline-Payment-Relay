package com.setupay;

import com.setupay.domain.PaymentTransaction;
import com.setupay.service.AccountService;
import com.setupay.service.SettlementService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
class SettlementServiceTest {

    @Autowired
    private AccountService accountService;

    @Autowired
    private SettlementService settlementService;

    private String[] twoAccounts(String senderBalance, String receiverBalance) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String sender = "sender-" + suffix + "@setupay";
        String receiver = "receiver-" + suffix + "@setupay";
        accountService.createAccount(sender, "Test Sender", new BigDecimal(senderBalance));
        accountService.createAccount(receiver, "Test Receiver", new BigDecimal(receiverBalance));
        return new String[]{sender, receiver};
    }

    private void assertBalance(String vpa, String expected) {
        assertEquals(0, accountService.getAccount(vpa).getBalance()
                .compareTo(new BigDecimal(expected)),
                "Balance of " + vpa + " should be " + expected);
    }

    @Test
    void successfulSettleUpdatesBothBalances() {
        String[] vpas = twoAccounts("1000.00", "200.00");

        SettlementService.SettlementResult result = settlementService.settle(
                "key-" + UUID.randomUUID(), vpas[0], vpas[1],
                new BigDecimal("500.00"), 3, "phone-alice,phone-bob,phone-carol,bridge-north");

        assertFalse(result.duplicate());
        assertEquals(PaymentTransaction.Status.SETTLED, result.transaction().getStatus());
        assertBalance(vpas[0], "500.00");
        assertBalance(vpas[1], "700.00");
    }

    @Test
    void duplicateIdempotencyKeyMovesMoneyOnlyOnce() {
        String[] vpas = twoAccounts("1000.00", "0.00");
        String key = "key-" + UUID.randomUUID();

        SettlementService.SettlementResult first = settlementService.settle(
                key, vpas[0], vpas[1], new BigDecimal("400.00"), 2, "a,b,bridge-north");
        SettlementService.SettlementResult second = settlementService.settle(
                key, vpas[0], vpas[1], new BigDecimal("400.00"), 2, "a,b,bridge-north");

        assertFalse(first.duplicate());
        assertTrue(second.duplicate());
        assertEquals(first.transaction().getId(), second.transaction().getId());
        assertBalance(vpas[0], "600.00");
        assertBalance(vpas[1], "400.00");
    }

    @Test
    void insufficientBalanceIsRejectedAndBalancesUnchanged() {
        String[] vpas = twoAccounts("100.00", "0.00");

        SettlementService.SettlementResult result = settlementService.settle(
                "key-" + UUID.randomUUID(), vpas[0], vpas[1],
                new BigDecimal("500.00"), 1, "a,bridge-north");

        assertEquals(PaymentTransaction.Status.FAILED, result.transaction().getStatus());
        assertEquals("INSUFFICIENT_BALANCE", result.transaction().getFailureReason());
        assertBalance(vpas[0], "100.00");
        assertBalance(vpas[1], "0.00");
    }

    @Test
    void invalidPaymentsAreRejected() {
        String[] vpas = twoAccounts("1000.00", "0.00");

        assertThrows(IllegalArgumentException.class, () -> settlementService.settle(
                "key-" + UUID.randomUUID(), vpas[0], vpas[1],
                BigDecimal.ZERO, 1, "a,bridge-north"));
        assertThrows(IllegalArgumentException.class, () -> settlementService.settle(
                "key-" + UUID.randomUUID(), vpas[0], vpas[0],
                new BigDecimal("10.00"), 1, "a,bridge-north"));
    }
}

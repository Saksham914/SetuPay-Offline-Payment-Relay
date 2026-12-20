package com.setupay;

import com.setupay.service.AccountService;
import com.setupay.service.PaymentFlowService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
class PaymentFlowServiceTest {

    @Autowired
    private AccountService accountService;

    @Autowired
    private PaymentFlowService paymentFlowService;

    @Test
    void relayedPacketSettlesAndDuplicateBridgeUploadSettlesOnlyOnce() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String sender = "flow-sender-" + suffix + "@setupay";
        String receiver = "flow-receiver-" + suffix + "@setupay";
        accountService.createAccount(sender, "Flow Sender", new BigDecimal("2000.00"));
        accountService.createAccount(receiver, "Flow Receiver", new BigDecimal("100.00"));

        PaymentFlowService.PacketRecord created = paymentFlowService.createPacket(
                sender, receiver, new BigDecimal("500.00"), 6, "phone-alice");
        String packetId = created.getPacket().packetId();

        PaymentFlowService.PacketRecord relayed = paymentFlowService.relay(packetId);
        assertEquals("SETTLED", relayed.getStatus());
        assertTrue(relayed.getHopCount() > 0, "Packet should record its hop count");
        assertEquals("bridge-north",
                relayed.getRoute().get(relayed.getRoute().size() - 1));

        // A second bridge node uploads the same packet later.
        PaymentFlowService.PacketRecord duplicate =
                paymentFlowService.bridgeUpload(packetId, "bridge-south");
        assertEquals("SETTLED", duplicate.getStatus());
        assertEquals(1, duplicate.getDuplicateUploads());

        // Money moved exactly once despite two uploads.
        assertEquals(0, accountService.getAccount(sender).getBalance()
                .compareTo(new BigDecimal("1500.00")));
        assertEquals(0, accountService.getAccount(receiver).getBalance()
                .compareTo(new BigDecimal("600.00")));
    }

    @Test
    void packetWithTooSmallTtlIsRejected() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String sender = "ttl-sender-" + suffix + "@setupay";
        String receiver = "ttl-receiver-" + suffix + "@setupay";
        accountService.createAccount(sender, "TTL Sender", new BigDecimal("2000.00"));
        accountService.createAccount(receiver, "TTL Receiver", new BigDecimal("0.00"));

        // Cheapest route from phone-alice needs 3 hops; TTL of 1 is not enough.
        PaymentFlowService.PacketRecord created = paymentFlowService.createPacket(
                sender, receiver, new BigDecimal("100.00"), 1, "phone-alice");
        PaymentFlowService.PacketRecord relayed =
                paymentFlowService.relay(created.getPacket().packetId());

        assertEquals("REJECTED", relayed.getStatus());
        assertEquals("TTL_EXCEEDED", relayed.getFailureReason());
        assertEquals(0, accountService.getAccount(sender).getBalance()
                .compareTo(new BigDecimal("2000.00")));
    }
}

package com.setupay.service;

import com.setupay.domain.Account;
import com.setupay.domain.PaymentTransaction;
import com.setupay.repository.AccountRepository;
import com.setupay.repository.TransactionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.NoSuchElementException;
import java.util.Optional;

/**
 * The bank-side settlement step: debit the sender, credit the receiver,
 * and write one ledger row — all in a single database transaction, so
 * either everything happens or nothing does.
 *
 * Exactly-once rule: the idempotency key (packet hash) is checked first
 * and is also a unique column, so duplicate bridge uploads return the
 * original transaction instead of moving money again.
 */
@Service
public class SettlementService {

    /** Outcome of a settlement attempt. */
    public record SettlementResult(PaymentTransaction transaction, boolean duplicate) {
    }

    private final AccountRepository accountRepository;
    private final TransactionRepository transactionRepository;

    public SettlementService(AccountRepository accountRepository,
                             TransactionRepository transactionRepository) {
        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
    }

    @Transactional
    public synchronized SettlementResult settle(String idempotencyKey, String senderVpa,
                                                String receiverVpa, BigDecimal amount,
                                                int hopCount, String route) {
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("Amount must be greater than zero");
        }
        if (senderVpa.equals(receiverVpa)) {
            throw new IllegalArgumentException("Sender and receiver cannot be the same account");
        }

        Optional<PaymentTransaction> existing =
                transactionRepository.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            return new SettlementResult(existing.get(), true);
        }

        Account sender = accountRepository.findByVpa(senderVpa)
                .orElseThrow(() -> new NoSuchElementException("No account with VPA " + senderVpa));
        Account receiver = accountRepository.findByVpa(receiverVpa)
                .orElseThrow(() -> new NoSuchElementException("No account with VPA " + receiverVpa));

        if (sender.getBalance().compareTo(amount) < 0) {
            PaymentTransaction failed = transactionRepository.save(new PaymentTransaction(
                    idempotencyKey, senderVpa, receiverVpa, amount,
                    PaymentTransaction.Status.FAILED, "INSUFFICIENT_BALANCE",
                    hopCount, route, Instant.now()));
            return new SettlementResult(failed, false);
        }

        sender.debit(amount);
        receiver.credit(amount);
        accountRepository.save(sender);
        accountRepository.save(receiver);

        PaymentTransaction settled = transactionRepository.save(new PaymentTransaction(
                idempotencyKey, senderVpa, receiverVpa, amount,
                PaymentTransaction.Status.SETTLED, null,
                hopCount, route, Instant.now()));
        return new SettlementResult(settled, false);
    }
}

package com.setupay.service;

import com.setupay.domain.PaymentTransaction;
import com.setupay.repository.TransactionRepository;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Aggregates ledger and packet-flow numbers for the dashboard:
 * settled count, duplicates prevented, average hops, failure reasons.
 */
@Service
public class AnalyticsService {

    public record Analytics(
            long settledCount,
            long failedCount,
            long duplicatesPrevented,
            double averageHops,
            long totalPackets,
            Map<String, Long> failureReasons
    ) {
    }

    private final TransactionRepository transactionRepository;
    private final PaymentFlowService paymentFlowService;

    public AnalyticsService(TransactionRepository transactionRepository,
                            PaymentFlowService paymentFlowService) {
        this.transactionRepository = transactionRepository;
        this.paymentFlowService = paymentFlowService;
    }

    public Analytics analytics() {
        List<PaymentTransaction> settled =
                transactionRepository.findByStatus(PaymentTransaction.Status.SETTLED);
        List<PaymentTransaction> failed =
                transactionRepository.findByStatus(PaymentTransaction.Status.FAILED);

        double averageHops = settled.isEmpty()
                ? 0.0
                : settled.stream().mapToInt(PaymentTransaction::getHopCount).average().orElse(0.0);

        Map<String, Long> failureReasons = new HashMap<>(paymentFlowService.rejectionReasons());
        for (PaymentTransaction tx : failed) {
            if (tx.getFailureReason() != null) {
                failureReasons.merge(tx.getFailureReason(), 1L, Long::sum);
            }
        }

        return new Analytics(
                settled.size(),
                failed.size(),
                paymentFlowService.duplicatesPrevented(),
                Math.round(averageHops * 100.0) / 100.0,
                paymentFlowService.listPackets().size(),
                failureReasons);
    }
}

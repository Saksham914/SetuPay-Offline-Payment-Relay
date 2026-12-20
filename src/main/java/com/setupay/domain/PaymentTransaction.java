package com.setupay.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * One row in the settlement ledger.
 *
 * The unique {@code idempotencyKey} (the packet hash for relayed payments)
 * is the database-level guarantee that the same payment can never settle
 * twice, even if several bridge nodes upload the same packet.
 */
@Entity
@Table(name = "payment_transactions")
public class PaymentTransaction {

    public enum Status {
        SETTLED,
        FAILED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String idempotencyKey;

    @Column(nullable = false)
    private String senderVpa;

    @Column(nullable = false)
    private String receiverVpa;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    /** Why settlement failed (e.g. INSUFFICIENT_BALANCE); null when settled. */
    private String failureReason;

    /** Number of device-to-device hops the packet took before settlement. */
    private int hopCount;

    /** Comma-separated device ids the packet travelled through. */
    @Column(length = 512)
    private String route;

    @Column(nullable = false)
    private Instant createdAt;

    protected PaymentTransaction() {
        // Required by JPA.
    }

    public PaymentTransaction(String idempotencyKey, String senderVpa, String receiverVpa,
                              BigDecimal amount, Status status, String failureReason,
                              int hopCount, String route, Instant createdAt) {
        this.idempotencyKey = idempotencyKey;
        this.senderVpa = senderVpa;
        this.receiverVpa = receiverVpa;
        this.amount = amount;
        this.status = status;
        this.failureReason = failureReason;
        this.hopCount = hopCount;
        this.route = route;
        this.createdAt = createdAt;
    }

    public Long getId() {
        return id;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public String getSenderVpa() {
        return senderVpa;
    }

    public String getReceiverVpa() {
        return receiverVpa;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public Status getStatus() {
        return status;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public int getHopCount() {
        return hopCount;
    }

    public String getRoute() {
        return route;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}

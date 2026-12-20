package com.setupay.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;

/**
 * A demo bank account identified by a VPA (virtual payment address),
 * e.g. {@code alice@setupay}.
 */
@Entity
@Table(name = "accounts")
public class Account {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String vpa;

    @Column(nullable = false)
    private String holderName;

    /**
     * Money is always BigDecimal, never double: binary floating point
     * cannot represent values like 0.10 exactly and would drift balances.
     */
    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal balance;

    /**
     * Optimistic locking: if two transactions try to update this account
     * at the same time, only the first commit succeeds; the second fails
     * with an OptimisticLockException instead of silently overwriting.
     */
    @Version
    private Long version;

    protected Account() {
        // Required by JPA.
    }

    public Account(String vpa, String holderName, BigDecimal openingBalance) {
        this.vpa = vpa;
        this.holderName = holderName;
        this.balance = openingBalance;
    }

    public void debit(BigDecimal amount) {
        this.balance = this.balance.subtract(amount);
    }

    public void credit(BigDecimal amount) {
        this.balance = this.balance.add(amount);
    }

    public Long getId() {
        return id;
    }

    public String getVpa() {
        return vpa;
    }

    public String getHolderName() {
        return holderName;
    }

    public BigDecimal getBalance() {
        return balance;
    }

    public Long getVersion() {
        return version;
    }
}

package com.setupay.repository;

import com.setupay.domain.PaymentTransaction;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TransactionRepository extends JpaRepository<PaymentTransaction, Long> {

    Optional<PaymentTransaction> findByIdempotencyKey(String idempotencyKey);

    List<PaymentTransaction> findAllByOrderByCreatedAtDesc();

    long countByStatus(PaymentTransaction.Status status);

    List<PaymentTransaction> findByStatus(PaymentTransaction.Status status);
}

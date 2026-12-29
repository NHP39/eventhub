package com.eventbooking.repository;

import com.eventbooking.entity.Payment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface PaymentRepository extends JpaRepository<Payment, Long> {
    @org.springframework.data.jpa.repository.Query("SELECT p.booking.id FROM Payment p WHERE p.id = :id")
    Optional<Long> findBookingId(@org.springframework.data.repository.query.Param("id") Long id);
    Optional<Payment> findByBookingId(Long bookingId);
    Optional<Payment> findByTransactionId(String transactionId);
    boolean existsByBookingEventIdAndStatus(Long eventId, com.eventbooking.entity.enums.PaymentStatus status);

    @org.springframework.data.jpa.repository.Query("SELECT DISTINCT p FROM Payment p JOIN FETCH p.booking b " +
            "LEFT JOIN FETCH b.bookingDetails WHERE p.paymentDate IS NOT NULL " +
            "AND p.status IN ('SUCCESS','REFUND_PENDING','REFUNDED') " +
            "AND (:managerId IS NULL OR b.event.manager.id = :managerId) AND (:eventId IS NULL OR b.event.id = :eventId)")
    java.util.List<Payment> findReceived(@org.springframework.data.repository.query.Param("managerId") Long managerId,
                                         @org.springframework.data.repository.query.Param("eventId") Long eventId);
}

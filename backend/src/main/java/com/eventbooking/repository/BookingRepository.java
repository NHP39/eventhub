package com.eventbooking.repository;

import com.eventbooking.entity.Booking;
import com.eventbooking.entity.enums.BookingStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface BookingRepository extends JpaRepository<Booking, Long> {
       @Query("""
              select b from Booking b join b.event e
              where (:admin = true or e.manager.id = :actor)
                and (:status is null or b.status = :status)
                and (:keyword = '' or locate(lower(:keyword), lower(b.bookingCode)) > 0
                     or locate(lower(:keyword), lower(e.title)) > 0)
              """)
       Page<Booking> searchOrders(@Param("admin") boolean admin, @Param("actor") Long actor,
                                  @Param("status") BookingStatus status, @Param("keyword") String keyword,
                                  Pageable pageable);


       @Query("select b from Booking b left join fetch b.payment p where b.event.id in :ids "
              + "and ((b.status = 'CONFIRMED' and b.totalAmount > 0) "
              + "or p.status in ('SUCCESS','REFUND_PENDING','REFUNDED')) order by b.id")
       List<Booking> findFinancialBookings(@Param("ids") List<Long> eventIds);
       @Query("SELECT b.event.id FROM Booking b WHERE b.id = :id")
       Optional<Long> findEventId(@Param("id") Long id);

       @Query("SELECT b.id FROM Booking b WHERE b.status = 'PENDING' AND b.expiresAt <= :now ORDER BY b.expiresAt, b.id")
       List<Long> findExpiredPendingIds(@Param("now") LocalDateTime now, Pageable page);

       boolean existsByEventIdAndIsCheckedInTrue(Long eventId);

       Page<Booking> findByUserId(Long userId, Pageable pageable);

       Optional<Booking> findByBookingCode(String bookingCode);

       @Lock(LockModeType.PESSIMISTIC_WRITE)
       @Query("SELECT b FROM Booking b WHERE b.id = :id")
       Optional<Booking> findByIdForUpdate(@Param("id") Long id);


       @Lock(LockModeType.PESSIMISTIC_WRITE)
       @Query("SELECT b FROM Booking b WHERE locate(concat(',', :token, ','), concat(',', b.qrSecretToken, ',')) > 0")
       Optional<Booking> findByQrTokenForUpdate(@Param("token") String token);

       Page<Booking> findByEventId(Long eventId, Pageable pageable);

       List<Booking> findByEventIdAndStatusIn(Long eventId, List<BookingStatus> statuses);

       List<Booking> findByStatus(BookingStatus status);

       @Query("SELECT COALESCE(SUM(b.totalAmount), 0) FROM Booking b WHERE b.status = 'CONFIRMED'")
       BigDecimal getTotalRevenue();

       @Query("SELECT COALESCE(SUM(b.totalAmount), 0) FROM Booking b " +
                     "WHERE b.status = 'CONFIRMED' AND b.bookingDate BETWEEN :start AND :end")
       BigDecimal getRevenueBetween(@Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

       @Query("SELECT COUNT(b) FROM Booking b WHERE b.status = :status")
       long countByStatus(@Param("status") BookingStatus status);

       Page<Booking> findAllByOrderByCreatedAtDesc(Pageable pageable);

       @Query("SELECT b FROM Booking b WHERE b.event.manager.id = :managerId ORDER BY b.createdAt DESC")
       Page<Booking> findByEventManagerIdOrderByCreatedAtDesc(@Param("managerId") Long managerId, Pageable pageable);

       @Query("SELECT COALESCE(SUM(b.totalAmount), 0) FROM Booking b WHERE b.status = 'CONFIRMED' AND b.event.manager.id = :managerId")
       BigDecimal getTotalRevenueByManagerId(@Param("managerId") Long managerId);

       @Query("SELECT COALESCE(SUM(b.totalAmount), 0) FROM Booking b " +
                     "WHERE b.status = 'CONFIRMED' AND b.bookingDate BETWEEN :start AND :end AND b.event.manager.id = :managerId")
       BigDecimal getRevenueBetweenAndManagerId(@Param("start") LocalDateTime start, @Param("end") LocalDateTime end,
                     @Param("managerId") Long managerId);

       @Query("SELECT COUNT(b) FROM Booking b WHERE b.event.manager.id = :managerId")
       long countByManagerId(@Param("managerId") Long managerId);

       @Query("SELECT COUNT(b) FROM Booking b WHERE b.status = :status AND b.event.manager.id = :managerId")
       long countByStatusAndManagerId(@Param("status") BookingStatus status, @Param("managerId") Long managerId);

       @Query("SELECT b FROM Booking b WHERE b.status = 'CONFIRMED' AND b.bookingDate >= :startDate")
       List<Booking> findConfirmedBookingsSince(@Param("startDate") LocalDateTime startDate);

       @Query("SELECT b FROM Booking b WHERE b.status = 'CONFIRMED' AND b.bookingDate >= :startDate AND b.event.manager.id = :managerId")
       List<Booking> findConfirmedBookingsSinceByManagerId(@Param("startDate") LocalDateTime startDate,
                     @Param("managerId") Long managerId);

       @Query("SELECT e.id, e.title, e.category, e.thumbnailUrl, SUM(b.totalTickets), SUM(b.payment.amount) " +
              "FROM Booking b JOIN b.event e " +
              "WHERE b.payment.paymentDate IS NOT NULL AND b.payment.status IN ('SUCCESS','REFUND_PENDING','REFUNDED') " +
              "GROUP BY e.id, e.title, e.category, e.thumbnailUrl " +
              "ORDER BY SUM(b.payment.amount) DESC")
       List<Object[]> findTopEventsByRevenue(Pageable pageable);

       @Query("SELECT u.id, u.fullName, u.email, COUNT(DISTINCT e.id), SUM(b.totalTickets), SUM(b.payment.amount) " +
              "FROM Booking b JOIN b.event e JOIN e.manager u " +
              "WHERE b.payment.paymentDate IS NOT NULL AND b.payment.status IN ('SUCCESS','REFUND_PENDING','REFUNDED') " +
              "GROUP BY u.id, u.fullName, u.email " +
              "ORDER BY SUM(b.payment.amount) DESC")
       List<Object[]> findTopOrganizersByRevenue(Pageable pageable);

       @Query("SELECT e.id, e.title, e.category, e.thumbnailUrl, SUM(b.totalTickets), SUM(b.payment.amount) " +
              "FROM Booking b JOIN b.event e " +
              "WHERE b.payment.paymentDate IS NOT NULL AND b.payment.status IN ('SUCCESS','REFUND_PENDING','REFUNDED') AND e.manager.id = :managerId " +
              "GROUP BY e.id, e.title, e.category, e.thumbnailUrl " +
              "ORDER BY SUM(b.payment.amount) DESC")
       List<Object[]> findTopEventsByRevenueAndManagerId(@Param("managerId") Long managerId, Pageable pageable);
}

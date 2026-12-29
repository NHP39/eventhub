package com.eventbooking.repository;

import com.eventbooking.entity.TicketCategory;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface TicketCategoryRepository extends JpaRepository<TicketCategory, Long> {
    @Query("SELECT coalesce(sum(t.totalQuantity),0) FROM TicketCategory t WHERE t.event.id = :eventId " +
           "AND t.id <> :exceptId AND (:zoneId IS NULL OR t.zone.id = :zoneId)")
    long allocated(@Param("eventId") Long eventId, @Param("zoneId") Long zoneId, @Param("exceptId") Long exceptId);

    @Query("SELECT t FROM TicketCategory t WHERE t.zone.id = :zoneId AND t.event.endTime > :now " +
           "AND t.event.status NOT IN ('CANCELLED','COMPLETED')")
    java.util.List<TicketCategory> upcomingByZone(@Param("zoneId") Long zoneId,
                                                  @Param("now") java.time.LocalDateTime now);
    List<TicketCategory> findByEventId(Long eventId);
    List<TicketCategory> findByZoneId(Long zoneId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM TicketCategory t WHERE t.id = :id")
    Optional<TicketCategory> findByIdForUpdate(@Param("id") Long id);
}

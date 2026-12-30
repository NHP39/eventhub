package com.eventbooking.repository;

import com.eventbooking.entity.Event;
import com.eventbooking.entity.enums.EventCategory;
import com.eventbooking.entity.enums.EventStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.time.LocalDateTime;

@Repository
public interface EventRepository extends JpaRepository<Event, Long> {
    @Query("select e from Event e left join fetch e.manager m where (:managerId is null or m.id = :managerId) "
            + "and (:eventId is null or e.id = :eventId) and (e.status not in ('DRAFT','PENDING_REVIEW') or m.id is null) "
            + "order by e.endTime desc, e.id desc")
    List<Event> findForFinance(@Param("managerId") Long managerId, @Param("eventId") Long eventId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT e FROM Event e WHERE e.id = :id")
    Optional<Event> findByIdForUpdate(@Param("id") Long id);

    @Query("SELECT e.venue.id FROM Event e WHERE e.id = :id")
    Optional<Long> findVenueId(@Param("id") Long id);

    @Query("SELECT e.id FROM Event e WHERE (e.status = 'PUBLISHED' AND e.startTime <= :now) " +
            "OR (e.status = 'ONGOING' AND e.endTime <= :now) ORDER BY e.id")
    List<Long> findEventsDueForStatusUpdate(@Param("now") LocalDateTime now);

    @Query("SELECT count(e) FROM Event e WHERE e.venue.id = :venueId AND e.id <> :exceptId " +
           "AND e.status NOT IN ('CANCELLED','COMPLETED') AND e.startTime < :end AND e.endTime > :start")
    long countOverlapping(@Param("venueId") Long venueId, @Param("exceptId") Long exceptId,
                          @Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

    boolean existsByVenueIdAndStatusNotInAndEndTimeAfter(Long venueId, List<EventStatus> states, LocalDateTime now);

    @Query("SELECT e FROM Event e WHERE e.status IN ('PUBLISHED','ONGOING') AND e.startTime <= :startsBy " +
           "AND e.endTime > :now AND (:managerId IS NULL OR e.manager.id = :managerId) ORDER BY e.startTime")
    List<Event> findCheckInEvents(@Param("managerId") Long managerId, @Param("now") LocalDateTime now,
                                  @Param("startsBy") LocalDateTime startsBy);

    Page<Event> findByStatus(EventStatus status, Pageable pageable);
    Page<Event> findByStatusIn(List<EventStatus> statuses, Pageable pageable);

    @Query("SELECT e FROM Event e WHERE e.status = :status " +
           "AND (:category IS NULL OR e.category = :category) " +
           "AND LOWER(e.title) LIKE LOWER(CONCAT('%', :keyword, '%'))")
    Page<Event> searchEvents(@Param("status") EventStatus status,
                             @Param("category") EventCategory category,
                             @Param("keyword") String keyword,
                             Pageable pageable);
    @Query("SELECT e FROM Event e WHERE e.status IN :statuses " +
           "AND (:category IS NULL OR e.category = :category) " +
           "AND LOWER(e.title) LIKE LOWER(CONCAT('%', :keyword, '%'))")
    Page<Event> searchByStatuses(@Param("statuses") List<EventStatus> statuses,
                                 @Param("category") EventCategory category,
                                 @Param("keyword") String keyword,
                                 Pageable pageable);

    List<Event> findByIsFeaturedTrueAndStatus(EventStatus status);

    Page<Event> findByManagerId(Long managerId, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT e FROM Event e WHERE e.manager.id = :managerId ORDER BY e.id")
    List<Event> lockManagedEvents(@Param("managerId") Long managerId);

    @Query("SELECT COUNT(e) FROM Event e WHERE e.manager.id = :managerId")
    long countByManagerId(@Param("managerId") Long managerId);

    @Query("SELECT e FROM Event e " +
           "LEFT JOIN Booking b ON b.event = e AND b.status = 'CONFIRMED' " +
           "WHERE e.status = :status AND e.endTime > CURRENT_TIMESTAMP " +
           "GROUP BY e " +
           "ORDER BY COUNT(b) DESC")
    Page<Event> findTopTrendingEvents(@Param("status") EventStatus status, Pageable pageable);

    @Query("SELECT COUNT(e) FROM Event e WHERE e.status = :status")
    long countByStatus(@Param("status") EventStatus status);
}

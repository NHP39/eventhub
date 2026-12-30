package com.eventbooking.repository;

import com.eventbooking.entity.EventCancellationRequest;
import com.eventbooking.entity.enums.EventCancelStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface EventCancellationRequestRepository extends JpaRepository<EventCancellationRequest, Long> {
    @org.springframework.data.jpa.repository.Query("select distinct r.event.id from EventCancellationRequest r "
            + "where r.event.id in :ids and r.status in ('PENDING','APPROVED','REFUND_PENDING')")
    java.util.List<Long> findFinanceBlockedEvents(@org.springframework.data.repository.query.Param("ids") java.util.List<Long> ids);
    @org.springframework.data.jpa.repository.Query("SELECT r.event.id FROM EventCancellationRequest r WHERE r.id = :id")
    Optional<Long> findEventId(@org.springframework.data.repository.query.Param("id") Long id);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("SELECT r FROM EventCancellationRequest r WHERE r.id = :id")
    Optional<EventCancellationRequest> findByIdForUpdate(@org.springframework.data.repository.query.Param("id") Long id);
    Page<EventCancellationRequest> findByStatus(EventCancelStatus status, Pageable pageable);
    Optional<EventCancellationRequest> findByEventIdAndStatus(Long eventId, EventCancelStatus status);
    Page<EventCancellationRequest> findByEventManagerId(Long managerId, Pageable pageable);
    Page<EventCancellationRequest> findByEventManagerIdAndStatus(Long managerId, EventCancelStatus status, Pageable pageable);
}

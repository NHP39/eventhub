package com.eventbooking.repository;

import com.eventbooking.entity.EventSettlement;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface EventSettlementRepository extends JpaRepository<EventSettlement, Long> {
    List<EventSettlement> findByEventIdOrderByIdDesc(Long eventId);
    List<EventSettlement> findByEventIdInOrderByIdDesc(List<Long> eventIds);

    @org.springframework.data.jpa.repository.Query("select s.eventId from EventSettlement s where s.id = :id")
    Optional<Long> findEventId(@org.springframework.data.repository.query.Param("id") Long id);
}

package com.eventbooking.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "event_settlements")
@Getter @Setter
public class EventSettlement {
    public enum Status { PENDING, APPROVED, REJECTED, STALE, PAID }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false)
    private Long eventId;
    @Column(nullable = false)
    private Long managerId;
    private Long previousId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Status status;
    @Column(nullable = false, precision = 22, scale = 2)
    private BigDecimal amount;
    @Column(nullable = false, columnDefinition = "text")
    private String statement;
    @Column(nullable = false, columnDefinition = "text")
    private String history;
    @Column(nullable = false)
    private LocalDateTime createdAt;
    @Column(length = 1000)
    private String note;
    @Column(length = 60)
    private String receipt;
    private LocalDateTime paidAt;
}

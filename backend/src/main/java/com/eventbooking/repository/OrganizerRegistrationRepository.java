package com.eventbooking.repository;

import com.eventbooking.entity.OrganizerRegistration;
import com.eventbooking.entity.enums.OrganizerRequestStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface OrganizerRegistrationRepository extends JpaRepository<OrganizerRegistration, Long> {

    Page<OrganizerRegistration> findAllByOrderByCreatedAtDesc(Pageable pageable);

    Page<OrganizerRegistration> findByStatusOrderByCreatedAtDesc(OrganizerRequestStatus status, Pageable pageable);

    Optional<OrganizerRegistration> findByUserIdAndStatus(Long userId, OrganizerRequestStatus status);

    boolean existsByUserIdAndStatus(Long userId, OrganizerRequestStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM OrganizerRegistration r WHERE r.id = :id")
    Optional<OrganizerRegistration> findByIdForUpdate(@Param("id") Long id);

    long countByStatus(OrganizerRequestStatus status);
}

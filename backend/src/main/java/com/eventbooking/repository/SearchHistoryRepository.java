package com.eventbooking.repository;

import com.eventbooking.entity.SearchHistory;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface SearchHistoryRepository extends JpaRepository<SearchHistory, Long> {
    
    @Query(value = """
            SELECT term FROM (
                SELECT lower(trim(regexp_replace(keyword, '[[:space:]]+', ' ', 'g'))) AS term
                FROM search_history WHERE created_at >= :since
            ) recent
            WHERE term <> '' AND term !~ '^([[](test|demo|seed)[]]|(test|demo|seed)(:|_|$))'
            GROUP BY term ORDER BY count(*) DESC, term
            """, nativeQuery = true)
    List<String> findTopKeywordsSince(@Param("since") LocalDateTime since, Pageable pageable);
}

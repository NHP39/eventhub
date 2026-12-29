package com.eventbooking.service;

import com.eventbooking.dto.response.EventResponse;
import com.eventbooking.entity.Event;
import com.eventbooking.entity.User;
import com.eventbooking.entity.Venue;
import com.eventbooking.entity.enums.EventCategory;
import com.eventbooking.entity.enums.EventStatus;
import com.eventbooking.entity.enums.UserRole;
import com.eventbooking.exception.ResourceNotFoundException;
import com.eventbooking.mapper.EventMapper;
import com.eventbooking.repository.EventRepository;
import com.eventbooking.repository.FavoriteEventRepository;
import com.eventbooking.repository.UserRepository;
import com.eventbooking.repository.VenueRepository;
import com.eventbooking.security.JwtTokenProvider;
import com.eventbooking.service.impl.FavoriteEventServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.flyway.enabled=false"
})
@Import(FavoriteEventServiceImpl.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class FavoriteEventBlackBoxTest {

    @Autowired FavoriteEventService service;
    @Autowired FavoriteEventRepository favoriteRepository;
    @Autowired EventRepository eventRepository;
    @Autowired VenueRepository venueRepository;
    @Autowired UserRepository userRepository;
    @MockBean EventMapper eventMapper;

    private User user1;
    private User user2;
    private Event event;

    @BeforeEach
    void setUp() {
        favoriteRepository.deleteAll();
        eventRepository.deleteAll();
        venueRepository.deleteAll();
        userRepository.deleteAll();

        user1 = userRepository.save(user("user01@test.com", UserRole.USER));
        user2 = userRepository.save(user("user02@test.com", UserRole.USER));
        Venue venue = venueRepository.save(Venue.builder().name("Test Venue").city("HCM").build());
        event = eventRepository.save(Event.builder()
                .venue(venue)
                .title("Event E01")
                .category(EventCategory.CONCERT)
                .startTime(LocalDateTime.now().plusDays(3))
                .endTime(LocalDateTime.now().plusDays(4))
                .status(EventStatus.PUBLISHED)
                .build());

        when(eventMapper.toResponse(any(Event.class))).thenAnswer(invocation -> {
            Event source = invocation.getArgument(0);
            return EventResponse.builder().id(source.getId()).title(source.getTitle()).build();
        });
    }

    @Test
    void FAV_001_addValidFavorite() {
        service.addFavorite(user1.getId(), event.getId());
        List<EventResponse> result = service.getFavorites(user1.getId());
        assertEquals(1, result.size());
        assertEquals(event.getId(), result.getFirst().getId());
    }

    @Test
    void FAV_003_rejectUnknownEvent() {
        assertThrows(ResourceNotFoundException.class,
                () -> service.addFavorite(user1.getId(), 999999999L));
        assertTrue(service.getFavorites(user1.getId()).isEmpty());
    }

    @Test
    void FAV_004_repeatedAddDoesNotDuplicate() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        Future<?> first = executor.submit(() -> {
            start.await();
            service.addFavorite(user1.getId(), event.getId());
            return null;
        });
        Future<?> second = executor.submit(() -> {
            start.await();
            service.addFavorite(user1.getId(), event.getId());
            return null;
        });

        start.countDown();
        int failedRequests = 0;
        try { first.get(); } catch (Exception ignored) { failedRequests++; }
        try { second.get(); } catch (Exception ignored) { failedRequests++; }
        executor.shutdownNow();

        System.out.println("FAV_004_FAILED_REQUESTS=" + failedRequests);
        assertEquals(1, favoriteRepository.count());
        assertEquals(0, failedRequests, "Both concurrent requests should complete without server error");
    }

    @Test
    void FAV_005_removeExistingFavorite() {
        service.addFavorite(user1.getId(), event.getId());
        service.removeFavorite(user1.getId(), event.getId());
        assertFalse(service.isFavorite(user1.getId(), event.getId()));
    }

    @Test
    void FAV_006_removeMissingFavoriteIsIdempotent() {
        assertDoesNotThrow(() -> service.removeFavorite(user1.getId(), event.getId()));
        assertTrue(service.getFavorites(user1.getId()).isEmpty());
    }

    @Test
    void FAV_007_favoritePersistsAcrossSeparateReads() {
        service.addFavorite(user1.getId(), event.getId());
        assertTrue(service.isFavorite(user1.getId(), event.getId()));
        assertEquals(1, service.getFavorites(user1.getId()).size());
    }

    @Test
    void FAV_008_usersHaveIsolatedFavorites() {
        service.addFavorite(user1.getId(), event.getId());
        assertTrue(service.isFavorite(user1.getId(), event.getId()));
        assertFalse(service.isFavorite(user2.getId(), event.getId()));
        assertTrue(service.getFavorites(user2.getId()).isEmpty());
    }

    @Test
    void FAV_009_expiredJwtIsRejected() throws InterruptedException {
        JwtTokenProvider provider = new JwtTokenProvider(
                "dGVzdC1vbmx5LWV2ZW50aHViLWp3dC1maXh0dXJlLXRoYXQtaXMtbm90LXVzZWQtaW4tcnVudGltZS1hbmQtaXMtcHVibGlj", 1);
        String token = provider.generateTokenFromEmail(user1.getEmail(), user1.getId(), user1.getRole().name());
        Thread.sleep(5);
        assertFalse(provider.validateToken(token));
    }

    @Test
    void FAV_010_userManagerAdminCanManageOwnFavorites() {
        User manager = userRepository.save(user("manager@test.com", UserRole.MANAGER));
        User admin = userRepository.save(user("admin@test.com", UserRole.ADMIN));

        for (User account : List.of(user1, manager, admin)) {
            service.addFavorite(account.getId(), event.getId());
            assertTrue(service.isFavorite(account.getId(), event.getId()));
            service.removeFavorite(account.getId(), event.getId());
            assertFalse(service.isFavorite(account.getId(), event.getId()));
        }
    }

    private User user(String email, UserRole role) {
        return User.builder()
                .email(email)
                .password("encoded-password")
                .fullName(email)
                .role(role)
                .build();
    }
}

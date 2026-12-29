package com.eventbooking.controller;

import com.eventbooking.entity.Booking;
import com.eventbooking.entity.Event;
import com.eventbooking.entity.User;
import com.eventbooking.entity.Venue;
import com.eventbooking.entity.enums.BookingStatus;
import com.eventbooking.entity.enums.EventCategory;
import com.eventbooking.repository.BookingRepository;
import com.eventbooking.repository.EventRepository;
import com.eventbooking.repository.PaymentRepository;
import com.eventbooking.repository.UserRepository;
import com.eventbooking.repository.VenueRepository;
import com.eventbooking.service.EmailService;
import com.eventbooking.service.PaymentService;
import com.eventbooking.service.QRCodeService;
import com.eventbooking.service.ZaloPayService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false"
})
@Import({PaymentController.class, com.eventbooking.service.BookingLifecycle.class, ZaloPayPaymentRollbackTest.ObjectMapperTestConfiguration.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ZaloPayPaymentRollbackTest {

    private static final String APP_ID = "553";

    @Autowired private PaymentController paymentController;
    @Autowired private BookingRepository bookingRepository;
    @Autowired private PaymentRepository paymentRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private VenueRepository venueRepository;
    @Autowired private EventRepository eventRepository;
    @Autowired private JdbcTemplate jdbcTemplate;

    @MockBean private PaymentService paymentService;
    @MockBean private ZaloPayService zaloPayService;
    @MockBean private QRCodeService qrCodeService;
    @MockBean private EmailService emailService;

    @TestConfiguration
    static class ObjectMapperTestConfiguration {
        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }
    }

    @Test
    void paymentConstraintFailureRollsBackPaymentAndBookingConfirmation() throws Exception {
        Booking booking = createPendingBooking();
        jdbcTemplate.execute("ALTER TABLE payments ADD CONSTRAINT test_reject_zalopay "
                + "CHECK (payment_method <> 'ZALOPAY')");

        String appTransId = "260101_" + booking.getId() + "_0123456789ab";
        String callbackData = "{\"app_id\":" + APP_ID
                + ",\"app_trans_id\":\"" + appTransId
                + "\",\"amount\":130000,\"zp_trans_id\":123456789}";
        when(zaloPayService.validateCallbackMac(callbackData, "valid-mac")).thenReturn(true);
        when(zaloPayService.bookingIdFromAppTransId(appTransId)).thenReturn(booking.getId());
        when(zaloPayService.isConfiguredAppId(APP_ID)).thenReturn(true);

        assertThrows(DataIntegrityViolationException.class, () -> paymentController.zaloPayCallback(Map.of(
                "data", callbackData,
                "mac", "valid-mac",
                "type", 1)));

        assertEquals(BookingStatus.PENDING,
                bookingRepository.findById(booking.getId()).orElseThrow().getStatus());
        assertTrue(paymentRepository.findByBookingId(booking.getId()).isEmpty());
    }

    private Booking createPendingBooking() {
        User user = userRepository.save(User.builder()
                .email("zalopay-rollback@example.test")
                .password("encoded-password")
                .fullName("ZaloPay rollback test")
                .build());
        Venue venue = venueRepository.save(Venue.builder()
                .name("Rollback test venue")
                .city("HCM")
                .build());
        LocalDateTime start = LocalDateTime.now().plusDays(3);
        Event event = eventRepository.save(Event.builder()
                .venue(venue)
                .title("ZaloPay rollback test event")
                .category(EventCategory.CONCERT)
                .startTime(start)
                .endTime(start.plusHours(2))
                .build());
        return bookingRepository.save(Booking.builder()
                .bookingCode("ZP-ROLLBACK-TEST")
                .user(user)
                .event(event)
                .totalTickets(1)
                .totalAmount(new BigDecimal("130000"))
                .status(BookingStatus.PENDING)
                .bookingDate(LocalDateTime.now())
                .build());
    }
}

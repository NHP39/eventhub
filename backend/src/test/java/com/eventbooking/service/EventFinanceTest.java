package com.eventbooking.service;

import com.eventbooking.entity.*;
import com.eventbooking.entity.EventSettlement.Status;
import com.eventbooking.entity.enums.*;
import com.eventbooking.exception.BadRequestException;
import com.eventbooking.repository.*;
import com.eventbooking.security.CustomUserDetails;
import com.eventbooking.security.SecurityUtils;
import com.eventbooking.service.EventFinanceService.Action;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.*;

@DataJpaTest(showSql = false)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({EventFinanceService.class, SecurityUtils.class, EventFinanceTest.JacksonConfig.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class EventFinanceTest {
    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        boolean postgres = "true".equalsIgnoreCase(System.getenv("EVENTHUB_FINANCE_TEST_POSTGRES"));
        registry.add("spring.datasource.url", () -> postgres
                ? "jdbc:postgresql://127.0.0.1:55437/eventhub_finance_fixture" : "jdbc:h2:mem:event_finance;DB_CLOSE_DELAY=-1");
        registry.add("spring.datasource.username", () -> postgres ? "finance_fixture" : "sa");
        registry.add("spring.datasource.password", () -> "");
        registry.add("spring.datasource.hikari.connection-init-sql", () -> "SELECT 1");
        registry.add("spring.flyway.enabled", () -> postgres);
        registry.add("spring.jpa.hibernate.ddl-auto", () -> postgres ? "validate" : "create-drop");
        registry.add("spring.jpa.properties.hibernate.dialect", () -> postgres
                ? "org.hibernate.dialect.PostgreSQLDialect" : "org.hibernate.dialect.H2Dialect");
    }

    @TestConfiguration
    static class JacksonConfig {
        @Bean ObjectMapper financeTestMapper() { return new ObjectMapper().findAndRegisterModules(); }
    }

    @Autowired EventFinanceService finance;
    @Autowired EventRepository events;
    @Autowired VenueRepository venues;
    @Autowired UserRepository users;
    @Autowired BookingRepository bookings;
    @Autowired PaymentRepository payments;
    @Autowired EventCancellationRequestRepository cancellations;
    @Autowired EventSettlementRepository settlements;
    private User admin, manager, otherManager, buyer;
    private Venue venue;
    private Event event;
    private Booking booking;

    @BeforeEach
    void fixture() {
        admin = user(UserRole.ADMIN);
        manager = user(UserRole.MANAGER);
        otherManager = user(UserRole.MANAGER);
        buyer = user(UserRole.USER);
        venue = venues.save(Venue.builder().name("Finance test venue").city("HCM").build());
        event = event(manager);
        booking = book(event, "5", BookingStatus.CONFIRMED, PaymentStatus.SUCCESS);
        login(manager);
    }

    @AfterEach
    void clearAuthentication() { SecurityContextHolder.clearContext(); }

    @Test
    void qt01EndedEventBecomesEligibleWithoutChangingTheAmountPaid() {
        event.setEndTime(EventRules.now().plusHours(1));
        events.save(event);
        var before = finance.detail(event.getId()).event();
        amount("40000", before.totals().gross());
        amount("19000", before.totals().outstanding());
        amount("21000", before.totals().platform());
        amount("0", before.totals().eligible());
        assertThat(finance.submit(event.getId(), null).message()).contains("chưa kết thúc");
        event.setEndTime(EventRules.now().minusHours(1));
        events.save(event);
        amount("19000", finance.detail(event.getId()).event().totals().eligible());
    }

    @Test
    void qt02ApprovalDoesNotPayAndBothRolesSeeTheSameReceipt() {
        long id = finance.submit(event.getId(), "Đối chiếu hai vé").request().id();
        login(admin);
        assertThat(finance.act(id, Action.APPROVE, null).request().status()).isEqualTo(Status.APPROVED);
        amount("19000", finance.detail(event.getId()).event().totals().outstanding());
        var paid = finance.act(id, Action.PAY, null).request();
        assertThat(paid.status()).isEqualTo(Status.PAID);
        assertThat(paid.notice()).isEqualTo("Quyết toán trong môi trường thử nghiệm");
        assertThat(paid.statement()).extracting(EventFinanceService.Line::bookingCode).containsExactly(booking.getBookingCode());
        login(manager);
        assertThat(finance.getRequest(id).receipt()).isEqualTo(paid.receipt());
        var after = finance.detail(event.getId()).event().totals();
        amount("0", after.outstanding());
        amount("19000", after.paid());
        assertThat(finance.submit(event.getId(), null).message()).contains("đã quyết toán");
    }

    @Test
    void qt03RejectRequiresReasonAndLinksReplacement() {
        var first = finance.submit(event.getId(), null).request();
        login(admin);
        assertThatThrownBy(() -> finance.act(first.id(), Action.REJECT, " ")).isInstanceOf(BadRequestException.class);
        finance.act(first.id(), Action.REJECT, "Cần bổ sung đối chiếu");
        login(manager);
        var rejected = finance.getRequest(first.id());
        assertThat(rejected.status()).isEqualTo(Status.REJECTED);
        assertThat(rejected.history().getLast().reason()).isEqualTo("Cần bổ sung đối chiếu");
        var next = finance.submit(event.getId(), null).request();
        assertThat(next.id()).isNotEqualTo(first.id());
        assertThat(next.previousCode()).isEqualTo(first.code());
    }

    @Test
    void qt04TwoConcurrentSubmissionsAndConfirmationsCreateOneReceipt() throws Exception {
        var receipts = together(() -> {
            login(manager);
            return finance.submit(event.getId(), null).request();
        });
        long id = receipts.getFirst().id();
        assertThat(receipts.getLast().id()).isEqualTo(id);
        login(admin);
        finance.act(id, Action.APPROVE, null);
        var paid = together(() -> {
            login(admin);
            return finance.act(id, Action.PAY, null).request();
        });
        assertThat(paid.getFirst().receipt()).isEqualTo(paid.getLast().receipt());
        assertThat(settlements.findByEventIdOrderByIdDesc(event.getId())).hasSize(1);
        assertThat(paid.getLast().history()).filteredOn(change -> change.to() == Status.PAID).hasSize(1);
    }

    @Test
    void qt05PendingCancellationBlocksPayoutAndFullRefundMakesStatementStale() {
        long id = finance.submit(event.getId(), null).request().id();
        login(admin);
        finance.act(id, Action.APPROVE, null);
        var cancellation = cancellations.save(EventCancellationRequest.builder().event(event)
                .reason("Fixture hủy").status(EventCancelStatus.PENDING).build());
        assertThat(finance.act(id, Action.PAY, null).message()).contains("hủy");
        assertThat(finance.getRequest(id).status()).isEqualTo(Status.APPROVED);
        cancellation.setStatus(EventCancelStatus.REJECTED);
        cancellations.save(cancellation);
        assertThat(finance.detail(event.getId()).event().blockReason()).isNull();
        refundFixture();
        assertThat(finance.detail(event.getId()).history().getFirst().status()).isEqualTo(Status.STALE);
        assertThat(finance.getRequest(id).status()).isEqualTo(Status.STALE);
        assertThat(settlements.findById(id).orElseThrow().getStatus()).isEqualTo(Status.APPROVED);
        var old = finance.act(id, Action.PAY, null);
        assertThat(old.request().status()).isEqualTo(Status.STALE);
        assertThat(old.request().receipt()).isNull();
        assertThat(finance.getRequest(id).history().getLast().reason()).contains("Bảng kê");
        var amounts = finance.detail(event.getId()).event().totals();
        amount("40000", amounts.refunds());
        amount("0", amounts.platform());
        amount("0", amounts.outstanding());
    }

    @Test
    void qt06OtherManagerCannotViewOrApproveAndUnassignedEventsAreAdminOnly() {
        long id = finance.submit(event.getId(), null).request().id();
        var unassigned = event(null);
        login(otherManager);
        assertThat(finance.overview(event.getId(), manager.getId(), null, null, null, null).events()).isEmpty();
        assertThat(finance.overview(unassigned.getId(), null, null, null, null, null).events()).isEmpty();
        assertThatThrownBy(() -> finance.getRequest(id)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> finance.detail(event.getId())).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> finance.act(id, Action.APPROVE, null)).isInstanceOf(AccessDeniedException.class);
        login(admin);
        assertThat(finance.getRequest(id).status()).isEqualTo(Status.PENDING);
        assertThat(finance.overview(unassigned.getId(), null, null, null, null, null).events()).singleElement()
                .satisfies(item -> assertThat(item.blockReason()).contains("chưa có ban tổ chức"));
    }

    @Test
    void qt07RefundAfterPayoutKeepsReceiptAndRecordsRecovery() {
        long id = finance.submit(event.getId(), null).request().id();
        login(admin);
        finance.act(id, Action.APPROVE, null);
        var paid = finance.act(id, Action.PAY, null).request();
        refundFixture();
        var after = finance.detail(event.getId()).event().totals();
        amount("0", after.outstanding());
        amount("0", after.platform());
        amount("19000", after.recovery());
        amount("19000", after.paid());
        amount("0", after.gross().subtract(after.refunds()).subtract(after.platform().add(after.outstanding()).add(after.paid()).subtract(after.recovery())));
        assertThat(finance.act(id, Action.PAY, null).request().receipt()).isEqualTo(paid.receipt());
        assertThat(settlements.findByEventIdOrderByIdDesc(event.getId())).hasSize(1);
    }

    @Test
    void commissionIsPerOrderLegacyAndPendingAreNotIncludedAndRatesDoNotReprice() {
        book(event, "8", BookingStatus.CONFIRMED, PaymentStatus.SUCCESS);
        book(event, "0", BookingStatus.CONFIRMED, PaymentStatus.SUCCESS);
        book(event, null, BookingStatus.CONFIRMED, PaymentStatus.SUCCESS);
        book(event, "8", BookingStatus.PENDING, null);
        var detail = finance.detail(event.getId());
        assertThat(detail.orders()).hasSize(4);
        assertThat(detail.orders().getFirst().rate()).isEqualByComparingTo("5");
        assertThat(detail.orders().getFirst().commission()).isEqualByComparingTo("1000");
        assertThat(detail.orders().get(1).organizer()).isEqualByComparingTo("18400");
        assertThat(detail.orders().get(2).organizer()).isEqualByComparingTo("20000");
        assertThat(detail.orders().getLast().needsReview()).isTrue();
        amount("2600", detail.event().totals().commission());
        amount("40000", detail.event().totals().unmatched());
        assertThat(finance.submit(event.getId(), null).message()).contains("kiểm tra thông tin giao dịch");
        amount("1", RevenueSplit.calculate(new BigDecimal("10"), BigDecimal.ZERO, new BigDecimal("5")).commission());
    }

    private void refundFixture() {
        var payment = payments.findByBookingId(booking.getId()).orElseThrow();
        payment.setStatus(PaymentStatus.REFUNDED);
        payment.setRefundAt(EventRules.now());
        payments.save(payment);
    }

    private User user(UserRole role) {
        return users.save(User.builder().email(UUID.randomUUID() + "@example.test").fullName(role.name())
                .password("fixture").role(role).isActive(true).build());
    }

    private Event event(User owner) {
        return events.save(Event.builder().venue(venue).manager(owner).title("Finance fixture")
                .category(EventCategory.CONCERT).status(EventStatus.PUBLISHED)
                .startTime(EventRules.now().minusDays(2)).endTime(EventRules.now().minusDays(1)).build());
    }

    private Booking book(Event forEvent, String rate, BookingStatus state, PaymentStatus paymentStatus) {
        var row = Booking.builder().bookingCode("BK-" + UUID.randomUUID().toString().substring(0, 8)).user(buyer)
                .event(forEvent).bookingDate(EventRules.now().minusDays(3)).status(state)
                .totalTickets(2).totalAmount(new BigDecimal("40000")).build();
        if (rate != null) {
            var split = RevenueSplit.calculate(new BigDecimal("20000"), new BigDecimal("20000"), new BigDecimal(rate));
            row.setTicketAmount(split.tickets());
            row.setServiceFeeAmount(split.fees());
            row.setCommissionRate(split.rate());
            row.setCommissionAmount(split.commission());
        }
        var saved = bookings.save(row);
        if (paymentStatus != null) payments.save(Payment.builder().booking(saved).amount(saved.getTotalAmount())
                .transactionId("fixture-" + saved.getId()).paymentDate(EventRules.now().minusDays(3))
                .paymentMethod(PaymentMethod.ZALOPAY).status(paymentStatus).build());
        return saved;
    }

    private static void login(User user) {
        var principal = new CustomUserDetails(user);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
    }

    private static void amount(String expected, BigDecimal actual) { assertThat(actual).isEqualByComparingTo(expected); }

    private static <T> List<T> together(Callable<T> task) throws Exception {
        var barrier = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<T> call = () -> {
                barrier.await();
                try { return task.call(); }
                finally { SecurityContextHolder.clearContext(); }
            };
            var first = pool.submit(call);
            var second = pool.submit(call);
            barrier.countDown();
            return List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));
        }
    }
}

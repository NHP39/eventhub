package com.eventbooking.service.impl;

import com.eventbooking.dto.response.BookingResponse;
import com.eventbooking.dto.response.DashboardResponse;
import com.eventbooking.dto.response.DailyRevenueResponse;
import com.eventbooking.dto.response.TopEventDto;
import com.eventbooking.dto.response.TopOrganizerDto;
import com.eventbooking.entity.Booking;
import com.eventbooking.entity.enums.BookingStatus;
import com.eventbooking.entity.enums.EventStatus;
import com.eventbooking.entity.enums.OrganizerRequestStatus;
import com.eventbooking.mapper.BookingMapper;
import com.eventbooking.repository.BookingRepository;
import com.eventbooking.repository.EventRepository;
import com.eventbooking.repository.OrganizerRegistrationRepository;
import com.eventbooking.repository.UserRepository;
import com.eventbooking.service.DashboardService;
import com.eventbooking.repository.PaymentRepository;
import com.eventbooking.service.EventRules;
import com.eventbooking.service.RevenueTotals;
import com.eventbooking.entity.Payment;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.eventbooking.security.SecurityUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Dịch vụ xử lý dữ liệu tổng quan thống kê (Dashboard) như tổng doanh thu, số lượng đơn, hiển thị biểu đồ.
 */
@Service
public class DashboardServiceImpl implements DashboardService {

    private final UserRepository userRepository;
    private final EventRepository eventRepository;
    private final BookingRepository bookingRepository;
    private final OrganizerRegistrationRepository organizerRegistrationRepository;
    private final BookingMapper bookingMapper;
    private final SecurityUtils securityUtils;
    private final PaymentRepository payments;

    public DashboardServiceImpl(UserRepository userRepository, EventRepository eventRepository,
                               BookingRepository bookingRepository,
                               OrganizerRegistrationRepository organizerRegistrationRepository,
                               BookingMapper bookingMapper,
                               SecurityUtils securityUtils, PaymentRepository payments) {
        this.userRepository = userRepository;
        this.eventRepository = eventRepository;
        this.bookingRepository = bookingRepository;
        this.organizerRegistrationRepository = organizerRegistrationRepository;
        this.bookingMapper = bookingMapper;
        this.securityUtils = securityUtils;
        this.payments = payments;
    }

    @Override
    @Transactional(readOnly = true)
    public DashboardResponse getDashboardStats() {
        long totalUsers = 0;
        long totalEvents;
        long totalBookings;
        long confirmedBookings;
        long pendingBookings;
        long expiredBookings;
        long cancelledBookings;
        long pendingEvents = 0;
        long pendingOrganizerRequests = 0;
        BigDecimal totalRevenue;
        BigDecimal monthlyRevenue;
        List<BookingResponse> recentBookings;
        List<DailyRevenueResponse> dailyRevenues = new ArrayList<>();
        List<TopEventDto> topEvents = new ArrayList<>();
        List<TopOrganizerDto> topOrganizers = new ArrayList<>();
        
        LocalDateTime startOfMonth = EventRules.now().toLocalDate().withDayOfMonth(1).atStartOfDay();
        LocalDateTime thirtyDaysAgo = EventRules.now().toLocalDate().minusDays(30).atStartOfDay();


        if (securityUtils.isCurrentUserManager()) {
            Long managerId = securityUtils.getCurrentUserId();
            totalEvents = eventRepository.countByManagerId(managerId);
            totalBookings = bookingRepository.countByManagerId(managerId);
            confirmedBookings = bookingRepository.countByStatusAndManagerId(BookingStatus.CONFIRMED, managerId);
            pendingBookings = bookingRepository.countByStatusAndManagerId(BookingStatus.PENDING, managerId);
            expiredBookings = bookingRepository.countByStatusAndManagerId(BookingStatus.EXPIRED, managerId);
            cancelledBookings = bookingRepository.countByStatusAndManagerId(BookingStatus.CANCELLED, managerId);
            recentBookings = bookingRepository.findByEventManagerIdOrderByCreatedAtDesc(
                    managerId, PageRequest.of(0, 10))
                    .getContent().stream()
                    .map(booking -> bookingMapper.toResponse(booking, false))
                    .collect(Collectors.toList());

            // Top events for Manager
            List<Object[]> topEventsData = bookingRepository.findTopEventsByRevenueAndManagerId(managerId, PageRequest.of(0, 5));
            for (Object[] row : topEventsData) {
                topEvents.add(TopEventDto.builder()
                        .id((Long) row[0])
                        .title((String) row[1])
                        .category(row[2] != null ? row[2].toString() : null)
                        .imageUrl((String) row[3])
                        .totalTickets(row[4] != null ? ((Number) row[4]).longValue() : 0L)
                        .totalRevenue((BigDecimal) row[5])
                        .build());
            }
        } else {
            // Admin sees everything
            totalUsers = userRepository.count();
            totalEvents = eventRepository.count();
            totalBookings = bookingRepository.count();
            confirmedBookings = bookingRepository.countByStatus(BookingStatus.CONFIRMED);
            pendingBookings = bookingRepository.countByStatus(BookingStatus.PENDING);
            expiredBookings = bookingRepository.countByStatus(BookingStatus.EXPIRED);
            cancelledBookings = bookingRepository.countByStatus(BookingStatus.CANCELLED);
            pendingEvents = eventRepository.countByStatus(EventStatus.PENDING_REVIEW);
            pendingOrganizerRequests = organizerRegistrationRepository.countByStatus(OrganizerRequestStatus.PENDING);
            recentBookings = bookingRepository.findAllByOrderByCreatedAtDesc(
                    PageRequest.of(0, 10))
                    .getContent().stream()
                    .map(booking -> bookingMapper.toResponse(booking, false))
                    .collect(Collectors.toList());
            
            // Map top events
            List<Object[]> topEventsData = bookingRepository.findTopEventsByRevenue(PageRequest.of(0, 5));
            for (Object[] row : topEventsData) {
                topEvents.add(TopEventDto.builder()
                        .id((Long) row[0])
                        .title((String) row[1])
                        .category(row[2] != null ? row[2].toString() : null)
                        .imageUrl((String) row[3])
                        .totalTickets(row[4] != null ? ((Number) row[4]).longValue() : 0L)
                        .totalRevenue((BigDecimal) row[5])
                        .build());
            }

            // Map top organizers
            List<Object[]> topOrganizersData = bookingRepository.findTopOrganizersByRevenue(PageRequest.of(0, 5));
            for (Object[] row : topOrganizersData) {
                topOrganizers.add(TopOrganizerDto.builder()
                        .id((Long) row[0])
                        .fullName((String) row[1])
                        .email((String) row[2])
                        .totalEvents(row[3] != null ? ((Number) row[3]).longValue() : 0L)
                        .totalTickets(row[4] != null ? ((Number) row[4]).longValue() : 0L)
                        .totalRevenue((BigDecimal) row[5])
                        .build());
            }
        }

        Long owner = securityUtils.isCurrentUserManager() ? securityUtils.getCurrentUserId() : null;
        List<Payment> received = payments.findReceived(owner, null);
        RevenueTotals totals = RevenueTotals.from(received);
        totalRevenue = totals.tickets().add(totals.fees());
        monthlyRevenue = received.stream().filter(p -> !p.getPaymentDate().isBefore(startOfMonth))
                .map(Payment::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);

        Map<LocalDate, BigDecimal> revenueByDay = received.stream()
                .filter(p -> !p.getPaymentDate().isBefore(thirtyDaysAgo))
                .collect(Collectors.groupingBy(
                        p -> p.getPaymentDate().toLocalDate(),
                        TreeMap::new,
                        Collectors.reducing(BigDecimal.ZERO, Payment::getAmount, BigDecimal::add)
                ));
        // Fill missing days with zero so the lines chart doesn't break
        for (int i = 0; i <= 30; i++) {
            LocalDate date = thirtyDaysAgo.toLocalDate().plusDays(i);
            revenueByDay.putIfAbsent(date, BigDecimal.ZERO);
        }

        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("dd/MM");
        for (Map.Entry<LocalDate, BigDecimal> entry : revenueByDay.entrySet()) {
            dailyRevenues.add(DailyRevenueResponse.builder()
                    .date(entry.getKey().format(formatter))
                    .revenue(entry.getValue())
                    .build());
        }

        return DashboardResponse.builder()
                .totalUsers(totalUsers)
                .totalEvents(totalEvents)
                .totalBookings(totalBookings)
                .confirmedBookings(confirmedBookings)
                .pendingBookings(pendingBookings)
                .expiredBookings(expiredBookings)
                .cancelledBookings(cancelledBookings)
                .pendingEvents(pendingEvents)
                .pendingOrganizerRequests(pendingOrganizerRequests)
                .totalRevenue(totalRevenue)
                .monthlyRevenue(monthlyRevenue)
                .totalTicketRevenue(totals.tickets())
                .totalServiceFees(totals.fees())
                .totalRefunds(totals.refunded())
                .totalSimulatedRefunds(totals.simulatedRefunds())
                .totalCommission(totals.commission())
                .totalOrganizerRevenue(totals.organizer())
                .ordersNeedingReview(totals.ordersNeedingReview())
                .dailyRevenues(dailyRevenues)
                .recentBookings(recentBookings)
                .topEvents(topEvents)
                .topOrganizers(topOrganizers)
                .build();
    }
}

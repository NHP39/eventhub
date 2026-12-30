package com.eventbooking.service.impl;

import com.eventbooking.dto.request.BookingDetailRequest;
import com.eventbooking.dto.request.BookingRequest;
import org.springframework.security.access.AccessDeniedException;
import com.eventbooking.dto.response.BookingResponse;
import com.eventbooking.dto.response.PageResponse;
import com.eventbooking.entity.*;
import com.eventbooking.entity.enums.BookingStatus;
import com.eventbooking.entity.enums.EventStatus;
import com.eventbooking.entity.enums.TicketStatus;
import com.eventbooking.exception.BadRequestException;
import com.eventbooking.exception.InsufficientTicketException;
import com.eventbooking.exception.ResourceNotFoundException;
import com.eventbooking.mapper.BookingMapper;
import com.eventbooking.repository.*;
import com.eventbooking.service.BookingService;
import com.eventbooking.service.BookingLifecycle;
import com.eventbooking.service.EventRules;
import com.eventbooking.service.SystemConfigService;
import com.eventbooking.service.impl.SystemConfigServiceImpl;
import com.eventbooking.security.SecurityUtils;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Dịch vụ phụ trách nghiệp vụ Đặt vé (Booking), bao gồm kiểm tra trạng thái vé, tạo đơn, hủy đơn.
 */
@Service
public class BookingServiceImpl implements BookingService {

    private final BookingRepository bookingRepository;
    private final BookingDetailRepository bookingDetailRepository;
    private final EventRepository eventRepository;
    private final UserRepository userRepository;
    private final TicketCategoryRepository ticketCategoryRepository;
    private final SystemConfigService systemConfigService;
    private final BookingMapper bookingMapper;
    private final SecurityUtils securityUtils;
    private final BookingLifecycle lifecycle;

    public BookingServiceImpl(BookingRepository bookingRepository,
                             BookingDetailRepository bookingDetailRepository,
                             EventRepository eventRepository,
                             UserRepository userRepository,
                             TicketCategoryRepository ticketCategoryRepository,
                             SystemConfigService systemConfigService,
                             BookingMapper bookingMapper,
                             SecurityUtils securityUtils, BookingLifecycle lifecycle) {
        this.bookingRepository = bookingRepository;
        this.bookingDetailRepository = bookingDetailRepository;
        this.eventRepository = eventRepository;
        this.userRepository = userRepository;
        this.ticketCategoryRepository = ticketCategoryRepository;
        this.systemConfigService = systemConfigService;
        this.bookingMapper = bookingMapper;
        this.securityUtils = securityUtils;
        this.lifecycle = lifecycle;
    }

    @Override
    @Transactional
    public BookingResponse createBooking(Long userId, BookingRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", "id", userId));
        Event event = eventRepository.findByIdForUpdate(request.getEventId())
                .orElseThrow(() -> new ResourceNotFoundException("Event", "id", request.getEventId()));

        LocalDateTime now = EventRules.now();
        if (!EventRules.isOnSale(event, now)) {
            throw new BadRequestException("Sự kiện hiện không mở bán vé");
        }
        var requestedDay = request.getEventDate() == null ? event.getStartTime().toLocalDate() : request.getEventDate().toLocalDate();
        if (requestedDay.isBefore(event.getStartTime().toLocalDate()) || requestedDay.isAfter(event.getEndTime().toLocalDate())) {
            throw new BadRequestException("Ngày tham gia nằm ngoài lịch tổ chức sự kiện");
        }

        // Generate unique booking code
        String bookingCode = "BK-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();

        Booking booking = Booking.builder()
                .user(user)
                .event(event)
                .bookingCode(bookingCode)
                .bookingDate(now)
                .eventDate(requestedDay.atStartOfDay())
                .expiresAt(BookingLifecycle.deadline(now, event.getStartTime()))
                .status(BookingStatus.PENDING)
                .note(request.getNote())
                .qrSecretToken(null) // Assigned later when paid
                .isCheckedIn(false)
                .build();

        int totalTickets = 0;
        int paidTickets = 0;
        BigDecimal totalAmount = BigDecimal.ZERO;
        List<BookingDetail> details = new ArrayList<>();

        Map<Long, Long> quantities = request.getItems().stream().collect(Collectors.groupingBy(
                BookingDetailRequest::getTicketCategoryId, TreeMap::new,
                Collectors.summingLong(BookingDetailRequest::getQuantity)));
        for (var item : quantities.entrySet()) {
            TicketCategory tc = ticketCategoryRepository.findByIdForUpdate(item.getKey())
                    .orElseThrow(() -> new ResourceNotFoundException("TicketCategory", "id", item.getKey()));

            if (!tc.getEvent().getId().equals(event.getId()) || !Boolean.TRUE.equals(tc.getZone().getIsActive())) {
                throw new BadRequestException("Hạng vé không thuộc sự kiện đã chọn");
            }
            if (tc.getStatus() != TicketStatus.AVAILABLE) {
                throw new BadRequestException("Hạng vé này hiện không mở bán");
            }

            // Check availability
            if (tc.getRemainingQuantity() < item.getValue()) {
                throw new InsufficientTicketException(
                        "Không đủ vé '" + tc.getName() + "'. Còn lại: " + tc.getRemainingQuantity());
            }

            // Check max per booking
            if (tc.getMaxPerBooking() != null && item.getValue() > tc.getMaxPerBooking()) {
                throw new BadRequestException(
                        "Số lượng vé '" + tc.getName() + "' vượt quá giới hạn (" + tc.getMaxPerBooking() + " vé/đơn)");
            }

            int quantity = item.getValue().intValue();
            BigDecimal subtotal = tc.getPrice().multiply(BigDecimal.valueOf(quantity));

            BookingDetail detail = BookingDetail.builder()
                    .booking(booking)
                    .ticketCategory(tc)
                    .quantity(quantity)
                    .unitPrice(tc.getPrice())
                    .subtotal(subtotal)
                    .build();

            details.add(detail);
            if (quantity > Integer.MAX_VALUE - totalTickets) throw new BadRequestException("Tổng số vé vượt giới hạn của đơn");
            totalTickets += quantity;
            if (tc.getPrice().signum() > 0) paidTickets += quantity;
            totalAmount = totalAmount.add(subtotal);

            // Decrease available quantity
            tc.setSoldQuantity(tc.getSoldQuantity() + quantity);
            tc.setRemainingQuantity(tc.getRemainingQuantity() - quantity);
            ticketCategoryRepository.save(tc);
        }

        // Apply Service Fee per ticket
        String feeStr = systemConfigService.getConfigValue(SystemConfigServiceImpl.KEY_SERVICE_FEE, "0");
        BigDecimal serviceFeePerTicket = new BigDecimal(feeStr);
        BigDecimal totalServiceFee = serviceFeePerTicket.multiply(BigDecimal.valueOf(paidTickets));
        BigDecimal rate = new BigDecimal(systemConfigService.getConfigValue(SystemConfigServiceImpl.KEY_COMMISSION_RATE, "0"));
        var split = com.eventbooking.service.RevenueSplit.calculate(totalAmount, totalServiceFee, rate);
        booking.setTicketAmount(split.tickets());
        booking.setServiceFeeAmount(split.fees());
        booking.setCommissionRate(split.rate());
        booking.setCommissionAmount(split.commission());
        totalAmount = totalAmount.add(totalServiceFee);
        if (totalAmount.signum() < 0 || totalAmount.compareTo(new BigDecimal("999999999999")) > 0) {
            throw new BadRequestException("Tổng tiền đơn vượt giới hạn cho phép");
        }

        booking.setTotalTickets(totalTickets);
        booking.setTotalAmount(totalAmount);
        if (totalAmount.signum() == 0) {
            booking.setStatus(BookingStatus.CONFIRMED);
            booking.setExpiresAt(null);
            BookingLifecycle.issueQr(booking);
        }
        booking = bookingRepository.save(booking);

        for (BookingDetail detail : details) {
            detail.setBooking(booking);
        }
        bookingDetailRepository.saveAll(details);
        booking.setBookingDetails(details);

        return bookingMapper.toResponse(booking);
    }

    @Override
    @Transactional(readOnly = true)
    public BookingResponse getBookingById(Long id, Long userId) {
        Booking booking = bookingRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Booking", "id", id));
        // Users can only see their own bookings (admin check done at controller level)
        if (!booking.getUser().getId().equals(userId)) {
            throw new AccessDeniedException("Bạn không có quyền xem đơn đặt vé này");
        }
        return bookingMapper.toResponse(booking);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<BookingResponse> getMyBookings(Long userId, int page, int size) {
        Page<Booking> bookings = bookingRepository.findByUserId(userId,
                PageRequest.of(page, size, Sort.by("bookingDate").descending()));
        return PageResponse.<BookingResponse>builder()
                .content(bookings.getContent().stream().map(bookingMapper::toResponse).collect(Collectors.toList()))
                .page(bookings.getNumber())
                .size(bookings.getSize())
                .totalElements(bookings.getTotalElements())
                .totalPages(bookings.getTotalPages())
                .last(bookings.isLast())
                .build();
    }

    @Override
    @Transactional
    public void cancelBooking(Long id, Long userId) {
        Booking booking = lifecycle.lock(id);
        if (booking == null) throw new ResourceNotFoundException("Booking", "id", id);

        if (!booking.getUser().getId().equals(userId)) {
            throw new AccessDeniedException("Bạn không có quyền hủy đơn đặt vé này");
        }

        if (booking.getStatus() == BookingStatus.CANCELLED || booking.getStatus() == BookingStatus.EXPIRED) return;
        if (booking.getStatus() != BookingStatus.PENDING) {
            throw new BadRequestException("Chỉ có thể hủy đơn đang chờ thanh toán");
        }

        lifecycle.release(booking, BookingLifecycle.canPay(booking, EventRules.now()) ? BookingStatus.CANCELLED : BookingStatus.EXPIRED);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<BookingResponse> getAllBookings(int page, int size, BookingStatus status, String keyword) {
        boolean admin = securityUtils.isCurrentUserAdmin();
        if (!admin && !securityUtils.isCurrentUserManager()) {
            throw new AccessDeniedException("Bạn không có quyền quản lý đơn vé");
        }
        PageRequest pageRequest = PageRequest.of(page, size, Sort.by("bookingDate", "id").descending());
        Page<Booking> bookings = bookingRepository.searchOrders(admin, securityUtils.getCurrentUserId(),
                status, keyword.strip(), pageRequest);

        return PageResponse.<BookingResponse>builder()
                .content(bookings.getContent().stream().map(booking -> bookingMapper.toResponse(booking, false)).toList())
                .page(bookings.getNumber())
                .size(bookings.getSize())
                .totalElements(bookings.getTotalElements())
                .totalPages(bookings.getTotalPages())
                .last(bookings.isLast())
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public String getBookingQrCode(Long id, Long userId) {
        Booking booking = bookingRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Booking", "id", id));
        if (!booking.getUser().getId().equals(userId)) {
            throw new AccessDeniedException("Bạn không có quyền xem mã QR này");
        }
        if (booking.getStatus() != BookingStatus.CONFIRMED || booking.getEvent().getStatus() == EventStatus.CANCELLED) {
            throw new BadRequestException("Vé hiện không có hiệu lực");
        }
        return booking.getQrSecretToken();
    }
}

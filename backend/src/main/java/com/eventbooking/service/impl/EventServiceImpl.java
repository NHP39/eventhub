package com.eventbooking.service.impl;

import com.eventbooking.service.BookingCheckIn;

import com.eventbooking.dto.request.EventRequest;
import com.eventbooking.dto.response.EventDetailResponse;
import com.eventbooking.dto.response.EventResponse;
import com.eventbooking.dto.response.EventStatsResponse;
import com.eventbooking.dto.response.PageResponse;
import com.eventbooking.entity.Event;
import com.eventbooking.entity.Booking;
import com.eventbooking.entity.BookingDetail;
import com.eventbooking.entity.TicketCategory;
import com.eventbooking.entity.Venue;
import com.eventbooking.entity.enums.BookingStatus;
import com.eventbooking.entity.enums.EventCategory;
import com.eventbooking.entity.enums.EventStatus;
import com.eventbooking.entity.User;
import com.eventbooking.exception.BadRequestException;
import com.eventbooking.exception.ResourceNotFoundException;
import com.eventbooking.mapper.EventMapper;
import com.eventbooking.repository.EventRepository;
import com.eventbooking.repository.TicketCategoryRepository;
import com.eventbooking.repository.UserRepository;
import com.eventbooking.repository.VenueRepository;
import com.eventbooking.security.SecurityUtils;
import com.eventbooking.service.EventService;
import com.eventbooking.service.EventRules;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.security.access.AccessDeniedException;

/**
 * Dịch vụ lớn quản lý mọi logic của Sự kiện: Tạo mới, tìm kiếm tối ưu (Smart search), phân trang, gợi ý, và phê duyệt.
 */
@Service
public class EventServiceImpl implements EventService {

    private static final List<EventStatus> PUBLIC_STATUSES = List.of(
            EventStatus.PUBLISHED, EventStatus.ONGOING, EventStatus.COMPLETED, EventStatus.CANCELLED);

    private final EventRepository eventRepository;
    private final VenueRepository venueRepository;
    private final UserRepository userRepository;
    private final com.eventbooking.repository.SearchHistoryRepository searchHistoryRepository;
    private final com.eventbooking.repository.BookingRepository bookingRepository;
    private final TicketCategoryRepository ticketCategoryRepository;
    private final EventMapper eventMapper;
    private final SecurityUtils securityUtils;
    private final com.eventbooking.repository.PaymentRepository payments;

    public EventServiceImpl(EventRepository eventRepository, VenueRepository venueRepository,
                           UserRepository userRepository, com.eventbooking.repository.SearchHistoryRepository searchHistoryRepository,
                           com.eventbooking.repository.BookingRepository bookingRepository,
                           TicketCategoryRepository ticketCategoryRepository,
                           EventMapper eventMapper, SecurityUtils securityUtils,
                           com.eventbooking.repository.PaymentRepository payments) {
        this.eventRepository = eventRepository;
        this.venueRepository = venueRepository;
        this.userRepository = userRepository;
        this.searchHistoryRepository = searchHistoryRepository;
        this.bookingRepository = bookingRepository;
        this.ticketCategoryRepository = ticketCategoryRepository;
        this.eventMapper = eventMapper;
        this.securityUtils = securityUtils;
        this.payments = payments;
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<EventResponse> getPublishedEvents(EventCategory category, String keyword,
                                                           int page, int size) {
        Page<Event> events;
        PageRequest pageRequest = PageRequest.of(page, size, Sort.by("startTime").ascending());

        String normalizedKeyword = "";
        if (keyword != null && !keyword.trim().isEmpty()) {
            String[] words = keyword.trim().replaceAll("[\"'\\-]", " ").trim().split("\\s+");
            normalizedKeyword = String.join("%", words);
        }

        if (!normalizedKeyword.isEmpty() || category != null) {
            events = eventRepository.searchEvents(EventStatus.PUBLISHED, category, normalizedKeyword, pageRequest);
        } else {
            events = eventRepository.findByStatus(EventStatus.PUBLISHED, pageRequest);
        }

        return PageResponse.<EventResponse>builder()
                .content(events.getContent().stream().map(eventMapper::toResponse).collect(Collectors.toList()))
                .page(events.getNumber())
                .size(events.getSize())
                .totalElements(events.getTotalElements())
                .totalPages(events.getTotalPages())
                .last(events.isLast())
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<EventResponse> getAllEventsPublic(EventCategory category, String keyword, int page, int size) {
        Page<Event> events;
        PageRequest pageRequest = PageRequest.of(page, size, Sort.by("startTime").descending());

        String normalizedKeyword = "";
        if (keyword != null && !keyword.trim().isEmpty()) {
            String[] words = keyword.trim().replaceAll("[\"'\\-]", " ").trim().split("\\s+");
            normalizedKeyword = String.join("%", words);
        }

        if (!normalizedKeyword.isEmpty() || category != null) {
            events = eventRepository.searchByStatuses(PUBLIC_STATUSES, category, normalizedKeyword, pageRequest);
        } else {
            events = eventRepository.findByStatusIn(PUBLIC_STATUSES, pageRequest);
        }

        return PageResponse.<EventResponse>builder()
                .content(events.getContent().stream().map(eventMapper::toResponse).collect(Collectors.toList()))
                .page(events.getNumber())
                .size(events.getSize())
                .totalElements(events.getTotalElements())
                .totalPages(events.getTotalPages())
                .last(events.isLast())
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public List<EventResponse> getFeaturedEvents() {
        List<Event> trendingEvents = eventRepository.findTopTrendingEvents(EventStatus.PUBLISHED, PageRequest.of(0, 10)).getContent();

        java.util.List<EventResponse> response = new java.util.ArrayList<>();
        for (Event e : trendingEvents) {
            response.add(eventMapper.toResponse(e));
        }

        if (response.size() < 10) {
            List<Event> featuredInDb = eventRepository.findByIsFeaturedTrueAndStatus(EventStatus.PUBLISHED);
            for (Event e : featuredInDb) {
                boolean duplicate = response.stream().anyMatch(resp -> resp.getId().equals(e.getId()));
                if (!duplicate && e.getEndTime().isAfter(java.time.LocalDateTime.now())) {
                    response.add(eventMapper.toResponse(e));
                }
                if (response.size() >= 10) break;
            }
        }

        return response;
    }

    @Override
    @Transactional(readOnly = true)
    public EventDetailResponse getEventById(Long id) {
        Event event = eventRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Event", "id", id));
        if (!PUBLIC_STATUSES.contains(event.getStatus()) && !securityUtils.isCurrentUserAdmin()
                && (event.getManager() == null || !event.getManager().getId().equals(securityUtils.getCurrentUserId()))) {
            throw new ResourceNotFoundException("Event", "id", id);
        }
        return eventMapper.toDetailResponse(event);
    }

    @Override
    @Transactional
    public EventResponse createEvent(EventRequest request) {
        validateEventTime(request);
        if (!request.getStartTime().isAfter(EventRules.now())) throw new BadRequestException("Sự kiện mới phải bắt đầu trong tương lai");
        EventRules.validateSaleWindow(request.getSaleStartTime(), request.getSaleEndTime(), request.getStartTime());
        Venue venue = lockActiveVenue(request.getVenueId());
        checkOverlap(venue.getId(), 0L, request.getStartTime(), request.getEndTime());

        User manager = null;
        if (securityUtils.isCurrentUserManager()) {
            manager = userRepository.findById(securityUtils.getCurrentUserId())
                    .orElseThrow(() -> new ResourceNotFoundException("User", "id", securityUtils.getCurrentUserId()));
        }

        Event event = Event.builder()
                .venue(venue)
                .manager(manager)
                .title(request.getTitle())
                .description(request.getDescription())
                .shortDescription(request.getShortDescription())
                .category(request.getCategory())
                .bannerUrl(request.getBannerUrl())
                .thumbnailUrl(request.getThumbnailUrl())
                .imageUrl(request.getImageUrl())
                .mapUrl(request.getMapUrl())
                .organizerName(request.getOrganizerName())
                .organizerDescription(request.getOrganizerDescription())
                .organizerLogoUrl(request.getOrganizerLogoUrl())
                .eventAddress(request.getEventAddress())
                .startTime(request.getStartTime())
                .endTime(request.getEndTime())
                .saleStartTime(request.getSaleStartTime())
                .saleEndTime(request.getSaleEndTime())
                .status(EventStatus.DRAFT)
                .isFeatured(securityUtils.isCurrentUserAdmin() && Boolean.TRUE.equals(request.getIsFeatured()))
                .build();

        event = eventRepository.save(event);
        return eventMapper.toResponse(event);
    }

    @Override
    @Transactional
    public EventResponse updateEvent(Long id, EventRequest request) {
        Venue venue = lockActiveVenue(request.getVenueId());
        Event event = eventRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Event", "id", id));

        if (securityUtils.isCurrentUserManager()) {
            if (event.getManager() == null || !event.getManager().getId().equals(securityUtils.getCurrentUserId())) {
                throw new AccessDeniedException("Bạn không có quyền sửa sự kiện này.");
            }
        }

        validateEventTime(request);
        if (event.getStatus() == EventStatus.CANCELLED || event.getStatus() == EventStatus.COMPLETED) {
            throw new BadRequestException("Không thể sửa sự kiện đã hủy hoặc kết thúc");
        }
        boolean venueChanged = !event.getVenue().getId().equals(request.getVenueId());
        boolean scheduleChanged = !event.getStartTime().equals(request.getStartTime()) || !event.getEndTime().equals(request.getEndTime());
        if (venueChanged || scheduleChanged) {
            if (hasLiveBookings(id)) throw new BadRequestException("Không thể đổi lịch hoặc địa điểm khi còn đơn có hiệu lực");
            if (venueChanged && !ticketCategoryRepository.findByEventId(id).isEmpty()) {
                throw new BadRequestException("Không thể đổi địa điểm khi đã có hạng vé gắn với khu vực cũ");
            }
            if (!request.getStartTime().isAfter(EventRules.now())) throw new BadRequestException("Lịch mới phải bắt đầu trong tương lai");
            checkOverlap(venue.getId(), id, request.getStartTime(), request.getEndTime());
        }
        var saleStart = request.getSaleStartTime() != null ? request.getSaleStartTime() : event.getSaleStartTime();
        var saleEnd = request.getSaleEndTime() != null ? request.getSaleEndTime() : event.getSaleEndTime();
        EventRules.validateSaleWindow(saleStart, saleEnd, request.getStartTime());

        event.setVenue(venue);
        event.setTitle(request.getTitle());
        event.setDescription(request.getDescription());
        event.setShortDescription(request.getShortDescription());
        event.setCategory(request.getCategory());
        event.setBannerUrl(request.getBannerUrl());
        event.setThumbnailUrl(request.getThumbnailUrl());
        event.setImageUrl(request.getImageUrl());
        event.setMapUrl(request.getMapUrl());
        event.setOrganizerName(request.getOrganizerName());
        event.setOrganizerDescription(request.getOrganizerDescription());
        event.setOrganizerLogoUrl(request.getOrganizerLogoUrl());
        event.setEventAddress(request.getEventAddress());
        event.setStartTime(request.getStartTime());
        event.setEndTime(request.getEndTime());
        event.setSaleStartTime(saleStart);
        event.setSaleEndTime(saleEnd);
        if (securityUtils.isCurrentUserAdmin() && request.getIsFeatured() != null) event.setIsFeatured(request.getIsFeatured());

        event = eventRepository.save(event);
        return eventMapper.toResponse(event);
    }

    private void validateEventTime(EventRequest request) {
        if (!request.getEndTime().isAfter(request.getStartTime())) {
            throw new BadRequestException("Thời gian kết thúc phải sau thời gian bắt đầu");
        }
    }

    private Venue lockActiveVenue(Long id) {
        Venue venue = venueRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Venue", "id", id));
        if (!Boolean.TRUE.equals(venue.getIsActive())) throw new BadRequestException("Địa điểm đã ngừng hoạt động");
        return venue;
    }

    private void checkOverlap(Long venueId, Long eventId, java.time.LocalDateTime start, java.time.LocalDateTime end) {
        if (eventRepository.countOverlapping(venueId, eventId, start, end) > 0) {
            throw new BadRequestException("Địa điểm đã có sự kiện trùng lịch");
        }
    }

    private boolean hasLiveBookings(Long eventId) {
        return !bookingRepository.findByEventIdAndStatusIn(eventId, List.of(BookingStatus.PENDING, BookingStatus.CONFIRMED)).isEmpty();
    }

    @org.springframework.scheduling.annotation.Scheduled(fixedDelay = 60000, initialDelay = 60000)
    @Transactional
    public void advanceScheduledEvents() {
        var now = EventRules.now();
        for (Long id : eventRepository.findEventsDueForStatusUpdate(now)) {
            Event event = eventRepository.findByIdForUpdate(id).orElse(null);
            if (event == null) continue;
            if ((event.getStatus() == EventStatus.PUBLISHED || event.getStatus() == EventStatus.ONGOING)
                    && !now.isBefore(event.getEndTime())) {
                event.setStatus(EventStatus.COMPLETED);
            } else if (event.getStatus() == EventStatus.PUBLISHED && !now.isBefore(event.getStartTime())) {
                event.setStatus(EventStatus.ONGOING);
            }
        }
    }

    @Override
    @Transactional
    public void updateEventStatus(Long id, EventStatus status) {
        boolean needsReviewValidation = status == EventStatus.PENDING_REVIEW || status == EventStatus.PUBLISHED;
        Long venueId = needsReviewValidation ? eventRepository.findVenueId(id)
                .orElseThrow(() -> new ResourceNotFoundException("Event", "id", id)) : null;
        if (venueId != null) lockActiveVenue(venueId);
        Event event = eventRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Event", "id", id));

        if (securityUtils.isCurrentUserManager()) {
            if (event.getManager() == null || !event.getManager().getId().equals(securityUtils.getCurrentUserId())) {
                throw new AccessDeniedException("Bạn không có quyền cập nhật sự kiện này.");
            }
            if (status == EventStatus.PUBLISHED) {
                throw new AccessDeniedException("Chỉ Admin mới có quyền xuất bản sự kiện. Sự kiện của bạn sẽ được Admin duyệt.");
            }
        }

        EventStatus current = event.getStatus();
        if (status == current) return;
        if (current == EventStatus.DRAFT && status == EventStatus.PUBLISHED && event.getManager() != null) {
            throw new BadRequestException("Sự kiện của ban tổ chức cần được gửi duyệt trước khi xuất bản");
        }
        boolean allowed = switch (current) {
            case DRAFT -> status == EventStatus.PENDING_REVIEW || status == EventStatus.PUBLISHED || status == EventStatus.CANCELLED;
            case PENDING_REVIEW -> status == EventStatus.DRAFT || status == EventStatus.PUBLISHED || status == EventStatus.CANCELLED;
            case PUBLISHED, ONGOING -> status == EventStatus.CANCELLED;
            default -> false;
        };
        if (!allowed) throw new BadRequestException("Không thể chuyển sang trạng thái đã chọn");
        if ((current == EventStatus.PUBLISHED || current == EventStatus.ONGOING)
                && status == EventStatus.CANCELLED && securityUtils.isCurrentUserManager()) {
            throw new BadRequestException("Ban tổ chức cần gửi yêu cầu hủy sự kiện đã công khai");
        }
        if (status == EventStatus.CANCELLED && bookingRepository.existsByEventIdAndIsCheckedInTrue(id)) {
            throw new BadRequestException("Không thể hủy sự kiện đã có lượt check-in");
        }
        if (status == EventStatus.CANCELLED && hasLiveBookings(id)) {
            throw new BadRequestException("Sự kiện có đơn còn hiệu lực phải dùng luồng yêu cầu hủy");
        }
        if (needsReviewValidation) {
            if (!event.getVenue().getId().equals(venueId)) throw new BadRequestException("Địa điểm đã thay đổi. Vui lòng thử lại");
            if (!event.getEndTime().isAfter(event.getStartTime())) {
                throw new BadRequestException("Thời gian kết thúc phải sau thời gian bắt đầu");
            }
            EventRules.validateSaleWindow(event.getSaleStartTime(), event.getSaleEndTime(), event.getStartTime());
            if (!event.getSaleEndTime().isAfter(EventRules.now())) throw new BadRequestException("Thời gian mở bán đã kết thúc");
            checkOverlap(venueId, id, event.getStartTime(), event.getEndTime());
            if (ticketCategoryRepository.findByEventId(id).stream().noneMatch(EventRules::isAvailableTicket)) {
                throw new BadRequestException("Sự kiện cần ít nhất một hạng vé đang bán còn tồn kho");
            }
        }

        event.setStatus(status);
        eventRepository.save(event);
    }

    @Override
    @Transactional
    public void deleteEvent(Long id) {
        updateEventStatus(id, EventStatus.CANCELLED);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<EventResponse> getAllEvents(int page, int size) {
        PageRequest pageRequest = PageRequest.of(page, size, Sort.by("createdAt").descending());
        Page<Event> events;

        if (securityUtils.isCurrentUserManager()) {
            events = eventRepository.findByManagerId(securityUtils.getCurrentUserId(), pageRequest);
        } else {
            events = eventRepository.findAll(pageRequest);
        }

        return PageResponse.<EventResponse>builder()
                .content(events.getContent().stream().map(eventMapper::toResponse).collect(Collectors.toList()))
                .page(events.getNumber())
                .size(events.getSize())
                .totalElements(events.getTotalElements())
                .totalPages(events.getTotalPages())
                .last(events.isLast())
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> getSearchSuggestions() {
        java.time.LocalDateTime weekAgo = java.time.LocalDateTime.now().minusWeeks(1);
        return searchHistoryRepository.findTopKeywordsSince(weekAgo, PageRequest.of(0, 5));
    }

    @Override
    @Transactional
    public void logSearchKeyword(String keyword) {
        if (keyword != null && !keyword.trim().isEmpty()) {
            if (keyword.strip().length() > 100) throw new BadRequestException("Từ khóa tối đa 100 ký tự");
            com.eventbooking.entity.SearchHistory sh = com.eventbooking.entity.SearchHistory.builder()
                    .keyword(keyword.trim().toLowerCase())
                    .build();
            searchHistoryRepository.save(sh);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public EventStatsResponse getEventStats(Long eventId) {
        Event event = eventRepository.findById(eventId)
                .orElseThrow(() -> new ResourceNotFoundException("Event", "id", eventId));
        if (securityUtils.isCurrentUserManager()
                && (event.getManager() == null || !event.getManager().getId().equals(securityUtils.getCurrentUserId()))) {
            throw new AccessDeniedException("Bạn không có quyền xem thống kê sự kiện này");
        }

        List<Booking> confirmedBookings = bookingRepository.findByEventIdAndStatusIn(eventId, List.of(BookingStatus.CONFIRMED));
        var revenue = com.eventbooking.service.RevenueTotals.from(payments.findReceived(null, eventId));
        Map<Long, List<BookingDetail>> paidDetails = confirmedBookings.stream()
                .flatMap(booking -> booking.getBookingDetails().stream())
                .collect(Collectors.groupingBy(detail -> detail.getTicketCategory().getId()));

        // Ticket categories breakdown
        List<TicketCategory> ticketCategories = ticketCategoryRepository.findByEventId(eventId);
        long totalSold = 0;
        long totalAvailable = 0;
        List<EventStatsResponse.TicketSalesBreakdown> breakdown = new ArrayList<>();

        for (TicketCategory tc : ticketCategories) {
            List<BookingDetail> categorySales = paidDetails.getOrDefault(tc.getId(), List.of());
            int sold = categorySales.stream().mapToInt(BookingDetail::getQuantity).sum();
            int total = tc.getTotalQuantity() != null ? tc.getTotalQuantity() : 0;
            int remaining = tc.getRemainingQuantity() != null ? tc.getRemainingQuantity() : 0;
            BigDecimal categoryRevenue = categorySales.stream().map(BookingDetail::getSubtotal)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            totalSold += sold;
            totalAvailable += total;

            breakdown.add(EventStatsResponse.TicketSalesBreakdown.builder()
                    .ticketCategoryId(tc.getId())
                    .ticketName(tc.getName())
                    .zoneName(tc.getZone() != null ? tc.getZone().getName() : "N/A")
                    .price(tc.getPrice())
                    .totalQuantity(total)
                    .soldQuantity(sold)
                    .remainingQuantity(remaining)
                    .revenue(categoryRevenue)
                    .build());
        }

        List<EventStatsResponse.AttendeeInfo> attendees = confirmedBookings.stream()
                .map(b -> {
                    String ticketDetails = b.getBookingDetails() != null ?
                            b.getBookingDetails().stream()
                                    .map(bd -> bd.getTicketCategory().getName() + " x" + bd.getQuantity())
                                    .collect(Collectors.joining(", "))
                            : "";
                    return EventStatsResponse.AttendeeInfo.builder()
                            .bookingId(b.getId())
                            .bookingCode(b.getBookingCode())
                            .fullName(b.getUser() != null ? b.getUser().getFullName() : "Khách")
                            .email(b.getUser() != null ? b.getUser().getEmail() : "")
                            .ticketCount(b.getTotalTickets() != null ? b.getTotalTickets() : 0)
                            .checkedInTicketCount(BookingCheckIn.count(b))
                            .legacyCheckIn(BookingCheckIn.isLegacy(b))
                            .totalAmount(b.getTotalAmount())
                            .status(b.getStatus().name())
                            .isCheckedIn(b.getIsCheckedIn())
                            .ticketDetails(ticketDetails)
                            .build();
                })
                .collect(Collectors.toList());

        long checkedInCount = attendees.stream().mapToLong(EventStatsResponse.AttendeeInfo::getCheckedInTicketCount).sum();

        double attendanceRate = totalSold == 0 ? 0.0
                : BigDecimal.valueOf(checkedInCount)
                    .divide(BigDecimal.valueOf(totalSold), 4, RoundingMode.HALF_UP)
                    .multiply(BigDecimal.valueOf(100))
                    .doubleValue();

        return EventStatsResponse.builder()
                .eventId(eventId)
                .eventTitle(event.getTitle())
                .totalTicketsSold(totalSold)
                .totalTicketsAvailable(totalAvailable)
                .totalRevenue(revenue.tickets().add(revenue.fees()))
                .totalTicketRevenue(revenue.tickets())
                .totalServiceFees(revenue.fees())
                .totalRefunds(revenue.refunded())
                .totalSimulatedRefunds(revenue.simulatedRefunds())
                .totalCommission(revenue.commission())
                .totalOrganizerRevenue(revenue.organizer())
                .ordersNeedingReview(revenue.ordersNeedingReview())
                .totalCheckedIn(checkedInCount)
                .attendanceRate(attendanceRate)
                .ticketBreakdown(breakdown)
                .attendees(attendees)
                .build();
    }
}

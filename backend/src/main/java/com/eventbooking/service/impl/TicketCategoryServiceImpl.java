package com.eventbooking.service.impl;

import com.eventbooking.dto.request.TicketCategoryRequest;
import com.eventbooking.dto.response.TicketCategoryResponse;
import com.eventbooking.entity.Event;
import com.eventbooking.entity.TicketCategory;
import com.eventbooking.entity.Zone;
import com.eventbooking.entity.enums.TicketStatus;
import com.eventbooking.entity.enums.EventStatus;
import com.eventbooking.exception.BadRequestException;
import com.eventbooking.exception.ResourceNotFoundException;
import com.eventbooking.mapper.TicketCategoryMapper;
import com.eventbooking.repository.EventRepository;
import com.eventbooking.repository.TicketCategoryRepository;
import com.eventbooking.repository.ZoneRepository;
import com.eventbooking.repository.VenueRepository;
import com.eventbooking.security.SecurityUtils;
import com.eventbooking.service.TicketCategoryService;
import com.eventbooking.service.EventRules;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Dịch vụ quản lý Danh mục vé (Ví dụ: Vé VIP, Standard), giới hạn số lượng và thiết lập giá vé cho sự kiện.
 */
@Service
public class TicketCategoryServiceImpl implements TicketCategoryService {

    private final TicketCategoryRepository ticketCategoryRepository;
    private final EventRepository eventRepository;
    private final ZoneRepository zoneRepository;
    private final TicketCategoryMapper ticketCategoryMapper;
    private final SecurityUtils securityUtils;
    private final VenueRepository venues;

    public TicketCategoryServiceImpl(TicketCategoryRepository ticketCategoryRepository,
                                     EventRepository eventRepository, ZoneRepository zoneRepository,
                                     TicketCategoryMapper ticketCategoryMapper,
                                     SecurityUtils securityUtils, VenueRepository venues) {
        this.ticketCategoryRepository = ticketCategoryRepository;
        this.eventRepository = eventRepository;
        this.zoneRepository = zoneRepository;
        this.ticketCategoryMapper = ticketCategoryMapper;
        this.securityUtils = securityUtils;
        this.venues = venues;
    }

    @Override
    @Transactional(readOnly = true)
    public List<TicketCategoryResponse> getByEventId(Long eventId) {
        Event event = eventRepository.findById(eventId)
                .orElseThrow(() -> new ResourceNotFoundException("Event", "id", eventId));
        if ((event.getStatus() == EventStatus.DRAFT || event.getStatus() == EventStatus.PENDING_REVIEW)
                && !securityUtils.isCurrentUserAdmin()
                && (event.getManager() == null || !event.getManager().getId().equals(securityUtils.getCurrentUserId()))) {
            throw new ResourceNotFoundException("Event", "id", eventId);
        }
        return ticketCategoryRepository.findByEventId(eventId).stream()
                .map(ticketCategoryMapper::toResponse)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional
    public TicketCategoryResponse createTicketCategory(TicketCategoryRequest request) {
        Event event = lockEvent(request.getEventId());
        Zone zone = findEventZone(event, request.getZoneId());
        String name = validateAllocation(event, zone, request, 0L);

        TicketCategory tc = TicketCategory.builder()
                .event(event)
                .zone(zone)
                .name(name)
                .description(request.getDescription())
                .price(request.getPrice())
                .totalQuantity(request.getTotalQuantity())
                .soldQuantity(0)
                .remainingQuantity(request.getTotalQuantity())
                .maxPerBooking(request.getMaxPerBooking() != null ? request.getMaxPerBooking() : Math.min(10, request.getTotalQuantity()))
                .status(TicketStatus.AVAILABLE)
                .build();

        tc = ticketCategoryRepository.save(tc);
        return ticketCategoryMapper.toResponse(tc);
    }

    @Override
    @Transactional
    public TicketCategoryResponse updateTicketCategory(Long id, TicketCategoryRequest request) {
        Event event = lockEvent(request.getEventId());
        TicketCategory tc = ticketCategoryRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("TicketCategory", "id", id));

        if (!tc.getEvent().getId().equals(event.getId())) {
            throw new BadRequestException("Không thể chuyển hạng vé sang sự kiện khác");
        }
        if (request.getTotalQuantity() < tc.getSoldQuantity()) {
            throw new BadRequestException("Tổng số vé không thể thấp hơn số vé đã đặt");
        }
        Zone zone = findEventZone(event, request.getZoneId());
        if (tc.getSoldQuantity() > 0 && !tc.getZone().getId().equals(zone.getId())) {
            throw new BadRequestException("Không thể đổi khu của hạng vé đã có đơn");
        }
        String name = validateAllocation(event, zone, request, id);
        tc.setZone(zone);

        tc.setName(name);
        tc.setDescription(request.getDescription());
        tc.setPrice(request.getPrice());

        int diff = request.getTotalQuantity() - tc.getTotalQuantity();
        tc.setTotalQuantity(request.getTotalQuantity());
        tc.setRemainingQuantity(tc.getRemainingQuantity() + diff);

        tc.setMaxPerBooking(request.getMaxPerBooking() != null ? request.getMaxPerBooking()
                : Math.min(tc.getMaxPerBooking(), tc.getTotalQuantity()));

        tc = ticketCategoryRepository.save(tc);
        return ticketCategoryMapper.toResponse(tc);
    }

    @Override
    @Transactional
    public void deleteTicketCategory(Long id) {
        TicketCategory tc = ticketCategoryRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("TicketCategory", "id", id));
        checkEventOwner(tc.getEvent());
        tc.setStatus(TicketStatus.CLOSED);
        ticketCategoryRepository.save(tc);
    }

    private void checkEventOwner(Event event) {
        if (securityUtils.isCurrentUserManager()
                && (event.getManager() == null || !event.getManager().getId().equals(securityUtils.getCurrentUserId()))) {
            throw new AccessDeniedException("Bạn không có quyền chỉnh hạng vé của sự kiện này");
        }
    }

    private Zone findEventZone(Event event, Long zoneId) {
        Zone zone = zoneRepository.findById(zoneId)
                .orElseThrow(() -> new ResourceNotFoundException("Zone", "id", zoneId));
        if (!zone.getVenue().getId().equals(event.getVenue().getId()) || !Boolean.TRUE.equals(zone.getIsActive())) {
            throw new BadRequestException("Khu vực không thuộc địa điểm của sự kiện");
        }
        return zone;
    }

    private Event lockEvent(Long id) {
        Long venueId = eventRepository.findVenueId(id).orElseThrow(() -> new ResourceNotFoundException("Event", "id", id));
        var venue = venues.findByIdForUpdate(venueId).orElseThrow();
        Event event = eventRepository.findByIdForUpdate(id).orElseThrow(() -> new ResourceNotFoundException("Event", "id", id));
        checkEventOwner(event);
        if (!event.getVenue().getId().equals(venueId) || !Boolean.TRUE.equals(venue.getIsActive())
                || event.getStatus() == EventStatus.CANCELLED || event.getStatus() == EventStatus.COMPLETED
                || !event.getEndTime().isAfter(EventRules.now())) {
            throw new BadRequestException("Không thể chỉnh hạng vé của sự kiện này");
        }
        return event;
    }

    private String validateAllocation(Event event, Zone zone, TicketCategoryRequest request, Long exceptId) {
        String name = EventRules.normalizedName(request.getName());
        if (name.isBlank() || name.length() > 100) throw new BadRequestException("Tên hạng vé phải từ 1 đến 100 ký tự");
        if (ticketCategoryRepository.findByEventId(event.getId()).stream().anyMatch(t -> !t.getId().equals(exceptId)
                && t.getZone().getId().equals(zone.getId()) && EventRules.normalizedName(t.getName()).equalsIgnoreCase(name))) {
            throw new BadRequestException("Tên hạng vé đã tồn tại trong khu vực của sự kiện");
        }
        int quantity = request.getTotalQuantity();
        if (request.getMaxPerBooking() != null && request.getMaxPerBooking() > quantity) {
            throw new BadRequestException("Giới hạn mỗi đơn không thể vượt tổng số vé của hạng");
        }
        if (ticketCategoryRepository.allocated(event.getId(), zone.getId(), exceptId) + quantity > zone.getCapacity()
                || (event.getVenue().getTotalCapacity() != null
                && ticketCategoryRepository.allocated(event.getId(), null, exceptId) + quantity > event.getVenue().getTotalCapacity())) {
            throw new BadRequestException("Số vé phân bổ vượt sức chứa khu vực hoặc địa điểm");
        }
        return name;
    }
}

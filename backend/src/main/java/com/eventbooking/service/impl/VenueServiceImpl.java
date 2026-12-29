package com.eventbooking.service.impl;

import com.eventbooking.dto.request.VenueRequest;
import com.eventbooking.dto.response.VenueResponse;
import com.eventbooking.entity.Venue;
import com.eventbooking.exception.ResourceNotFoundException;
import com.eventbooking.exception.BadRequestException;
import com.eventbooking.entity.enums.EventStatus;
import com.eventbooking.mapper.VenueMapper;
import com.eventbooking.repository.VenueRepository;
import com.eventbooking.repository.EventRepository;
import com.eventbooking.repository.TicketCategoryRepository;
import com.eventbooking.service.EventRules;
import com.eventbooking.service.VenueService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Dịch vụ quản lý thông tin Địa điểm tổ chức sự kiện (Venue).
 */
@Service
public class VenueServiceImpl implements VenueService {

    private final VenueRepository venueRepository;
    private final VenueMapper venueMapper;
    private final EventRepository eventRepository;
    private final TicketCategoryRepository tickets;

    public VenueServiceImpl(VenueRepository venueRepository, VenueMapper venueMapper,
                            EventRepository eventRepository, TicketCategoryRepository tickets) {
        this.venueRepository = venueRepository;
        this.venueMapper = venueMapper;
        this.eventRepository = eventRepository;
        this.tickets = tickets;
    }

    /**
     * Lấy danh sách tất cả địa điểm hiện đang hoạt động.
     */
    @Override
    @Transactional(readOnly = true)
    public List<VenueResponse> getAllVenues() {
        return venueRepository.findByIsActiveTrue().stream()
                .map(venueMapper::toResponseWithoutZones)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public VenueResponse getVenueById(Long id) {
        Venue venue = venueRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Venue", "id", id));
        return venueMapper.toResponse(venue);
    }

    /**
     * Thêm mới một địa điểm tổ chức.
     */
    @Override
    @Transactional
    public VenueResponse createVenue(VenueRequest request) {
        normalize(request);
        Venue venue = venueMapper.toEntity(request);
        venue.setIsActive(true);
        venue = venueRepository.save(venue);
        return venueMapper.toResponseWithoutZones(venue);
    }

    @Override
    @Transactional
    public VenueResponse updateVenue(Long id, VenueRequest request) {
        Venue venue = venueRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Venue", "id", id));
        normalize(request);
        long zoneCapacity = venue.getZones().stream().filter(z -> Boolean.TRUE.equals(z.getIsActive()))
                .mapToLong(z -> z.getCapacity()).sum();
        if (request.getTotalCapacity() < zoneCapacity) throw new BadRequestException("Sức chứa không thể thấp hơn tổng sức chứa các khu vực hoạt động");
        for (var event : venue.getEvents()) {
            if (event.getEndTime().isAfter(EventRules.now()) && event.getStatus() != EventStatus.CANCELLED
                    && event.getStatus() != EventStatus.COMPLETED
                    && tickets.allocated(event.getId(), null, 0L) > request.getTotalCapacity()) {
                throw new BadRequestException("Sức chứa thấp hơn lượng vé đã phân bổ cho sự kiện");
            }
        }
        venueMapper.updateEntity(venue, request);
        venue = venueRepository.save(venue);
        return venueMapper.toResponse(venue);
    }

    @Override
    @Transactional
    public void deleteVenue(Long id) {
        Venue venue = venueRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Venue", "id", id));
        if (eventRepository.existsByVenueIdAndStatusNotInAndEndTimeAfter(id,
                List.of(EventStatus.CANCELLED, EventStatus.COMPLETED), EventRules.now())) {
            throw new BadRequestException("Địa điểm còn sự kiện đang sử dụng");
        }
        venue.setIsActive(false);
        venueRepository.save(venue);
    }

    private void normalize(VenueRequest request) {
        request.setName(EventRules.normalizedName(request.getName()));
        request.setAddress(request.getAddress().strip());
        request.setCity(request.getCity().strip());
        request.setPhone(com.eventbooking.service.AccountInput.phone(request.getPhone()));
    }
}

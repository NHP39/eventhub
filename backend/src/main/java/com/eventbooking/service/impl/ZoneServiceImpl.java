package com.eventbooking.service.impl;

import com.eventbooking.dto.request.ZoneRequest;
import com.eventbooking.dto.response.ZoneResponse;
import com.eventbooking.entity.Venue;
import com.eventbooking.entity.Zone;
import com.eventbooking.exception.ResourceNotFoundException;
import com.eventbooking.exception.BadRequestException;
import com.eventbooking.mapper.ZoneMapper;
import com.eventbooking.repository.VenueRepository;
import com.eventbooking.repository.ZoneRepository;
import com.eventbooking.repository.TicketCategoryRepository;
import com.eventbooking.service.EventRules;
import com.eventbooking.service.ZoneService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Dịch vụ quản lý Zone (Khu vực / Khán đài) gắn liền với Venue (Địa điểm tổ chức).
 */
@Service
public class ZoneServiceImpl implements ZoneService {

    private final ZoneRepository zoneRepository;
    private final VenueRepository venueRepository;
    private final ZoneMapper zoneMapper;
    private final TicketCategoryRepository tickets;

    public ZoneServiceImpl(ZoneRepository zoneRepository, VenueRepository venueRepository, ZoneMapper zoneMapper,
                           TicketCategoryRepository tickets) {
        this.zoneRepository = zoneRepository;
        this.venueRepository = venueRepository;
        this.zoneMapper = zoneMapper;
        this.tickets = tickets;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ZoneResponse> getZonesByVenueId(Long venueId) {
        return zoneRepository.findByVenueIdAndIsActiveTrueOrderBySortOrder(venueId).stream()
                .map(zoneMapper::toResponse)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional
    public ZoneResponse createZone(ZoneRequest request) {
        Venue venue = venueRepository.findByIdForUpdate(request.getVenueId())
                .orElseThrow(() -> new ResourceNotFoundException("Venue", "id", request.getVenueId()));
        String name = validateZone(venue, null, request);

        Zone zone = Zone.builder()
                .venue(venue)
                .name(name)
                .description(request.getDescription())
                .type(request.getType())
                .capacity(request.getCapacity())
                .sortOrder(request.getSortOrder() != null ? request.getSortOrder() : 0)
                .isActive(true)
                .build();

        zone = zoneRepository.save(zone);
        return zoneMapper.toResponse(zone);
    }

    @Override
    @Transactional
    public ZoneResponse updateZone(Long id, ZoneRequest request) {
        Venue venue = venueRepository.findByIdForUpdate(request.getVenueId())
                .orElseThrow(() -> new ResourceNotFoundException("Venue", "id", request.getVenueId()));
        Zone zone = zoneRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Zone", "id", id));

        if (!venue.getId().equals(zone.getVenue().getId())) throw new BadRequestException("Không thể chuyển khu sang địa điểm khác");
        String name = validateZone(venue, id, request);
        boolean tooSmall = tickets.upcomingByZone(id, EventRules.now()).stream().anyMatch(t ->
                tickets.allocated(t.getEvent().getId(), id, 0L) > request.getCapacity());
        if (tooSmall) throw new BadRequestException("Sức chứa thấp hơn lượng vé đã phân bổ cho khu vực");
        zone.setName(name);
        zone.setDescription(request.getDescription());
        zone.setType(request.getType());
        zone.setCapacity(request.getCapacity());
        if (request.getSortOrder() != null) zone.setSortOrder(request.getSortOrder());

        zone = zoneRepository.save(zone);
        return zoneMapper.toResponse(zone);
    }

    @Override
    @Transactional
    public void deleteZone(Long id) {
        Zone zone = zoneRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Zone", "id", id));
        venueRepository.findByIdForUpdate(zone.getVenue().getId()).orElseThrow();
        if (!tickets.upcomingByZone(id, EventRules.now()).isEmpty()) throw new BadRequestException("Khu vực vẫn được sự kiện sử dụng");
        zone.setIsActive(false);
        zoneRepository.save(zone);
    }

    private String validateZone(Venue venue, Long id, ZoneRequest request) {
        if (!Boolean.TRUE.equals(venue.getIsActive())) throw new BadRequestException("Địa điểm đã ngừng hoạt động");
        String name = EventRules.normalizedName(request.getName());
        if (name.isBlank() || name.length() > 100) throw new BadRequestException("Tên khu vực phải từ 1 đến 100 ký tự");
        long occupied = 0;
        for (Zone other : venue.getZones()) {
            if (other.getId().equals(id)) continue;
            if (EventRules.normalizedName(other.getName()).equalsIgnoreCase(name)) {
                throw new BadRequestException("Tên khu vực đã tồn tại tại địa điểm này");
            }
            if (Boolean.TRUE.equals(other.getIsActive())) occupied += other.getCapacity();
        }
        if (venue.getTotalCapacity() == null || occupied + request.getCapacity() > venue.getTotalCapacity()) {
            throw new BadRequestException("Tổng sức chứa khu vực vượt sức chứa địa điểm");
        }
        return name;
    }
}

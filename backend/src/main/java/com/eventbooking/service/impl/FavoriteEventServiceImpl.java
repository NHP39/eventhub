package com.eventbooking.service.impl;

import com.eventbooking.dto.response.EventResponse;
import com.eventbooking.entity.Event;
import com.eventbooking.entity.enums.EventStatus;
import com.eventbooking.entity.FavoriteEvent;
import com.eventbooking.entity.User;
import com.eventbooking.exception.ResourceNotFoundException;
import com.eventbooking.mapper.EventMapper;
import com.eventbooking.repository.EventRepository;
import com.eventbooking.repository.FavoriteEventRepository;
import com.eventbooking.repository.UserRepository;
import com.eventbooking.service.FavoriteEventService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class FavoriteEventServiceImpl implements FavoriteEventService {
    private static final java.util.Set<EventStatus> PUBLIC_EVENTS = java.util.Set.of(EventStatus.PUBLISHED,
            EventStatus.ONGOING, EventStatus.COMPLETED, EventStatus.CANCELLED);

    private final FavoriteEventRepository favoriteRepository;
    private final UserRepository userRepository;
    private final EventRepository eventRepository;
    private final EventMapper eventMapper;

    @Override
    @Transactional(readOnly = true)
    public List<EventResponse> getFavorites(Long userId) {
        return favoriteRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(FavoriteEvent::getEvent)
                .filter(event -> PUBLIC_EVENTS.contains(event.getStatus()))
                .map(eventMapper::toResponse)
                .toList();
    }

    @Override
    @Transactional
    public EventResponse addFavorite(Long userId, Long eventId) {
        Event event = eventRepository.findById(eventId)
                .orElseThrow(() -> new ResourceNotFoundException("Event", "id", eventId));
        if (!PUBLIC_EVENTS.contains(event.getStatus())) throw new ResourceNotFoundException("Event", "id", eventId);

        // Serialize writes to the same user's favorites, including the first insert.
        User user = userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", "id", userId));
        if (!favoriteRepository.existsByUserIdAndEventId(userId, eventId)) {
            favoriteRepository.save(FavoriteEvent.builder()
                    .user(user)
                    .event(event)
                    .build());
        }

        return eventMapper.toResponse(event);
    }

    @Override
    @Transactional
    public void removeFavorite(Long userId, Long eventId) {
        favoriteRepository.findByUserIdAndEventId(userId, eventId)
                .ifPresent(favoriteRepository::delete);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isFavorite(Long userId, Long eventId) {
        return favoriteRepository.existsByUserIdAndEventId(userId, eventId);
    }
}

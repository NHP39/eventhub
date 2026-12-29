package com.eventbooking.service;

import com.eventbooking.dto.response.EventResponse;

import java.util.List;

public interface FavoriteEventService {
    List<EventResponse> getFavorites(Long userId);
    EventResponse addFavorite(Long userId, Long eventId);
    void removeFavorite(Long userId, Long eventId);
    boolean isFavorite(Long userId, Long eventId);
}

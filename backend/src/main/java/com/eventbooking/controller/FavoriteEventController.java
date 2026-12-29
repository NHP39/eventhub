package com.eventbooking.controller;

import com.eventbooking.dto.response.EventResponse;
import com.eventbooking.security.CustomUserDetails;
import com.eventbooking.service.FavoriteEventService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/favorites")
@RequiredArgsConstructor
public class FavoriteEventController {

    private final FavoriteEventService favoriteService;

    @GetMapping
    public ResponseEntity<List<EventResponse>> getFavorites(
            @AuthenticationPrincipal CustomUserDetails userDetails) {
        return ResponseEntity.ok(favoriteService.getFavorites(userDetails.getId()));
    }

    @GetMapping("/{eventId}/status")
    public ResponseEntity<Map<String, Boolean>> getFavoriteStatus(
            @AuthenticationPrincipal CustomUserDetails userDetails,
            @PathVariable Long eventId) {
        return ResponseEntity.ok(Map.of(
                "favorite", favoriteService.isFavorite(userDetails.getId(), eventId)
        ));
    }

    @PostMapping("/{eventId}")
    public ResponseEntity<EventResponse> addFavorite(
            @AuthenticationPrincipal CustomUserDetails userDetails,
            @PathVariable Long eventId) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(favoriteService.addFavorite(userDetails.getId(), eventId));
    }

    @DeleteMapping("/{eventId}")
    public ResponseEntity<Void> removeFavorite(
            @AuthenticationPrincipal CustomUserDetails userDetails,
            @PathVariable Long eventId) {
        favoriteService.removeFavorite(userDetails.getId(), eventId);
        return ResponseEntity.noContent().build();
    }
}

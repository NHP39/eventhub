package com.eventbooking.controller;

import com.eventbooking.entity.EventSettlement.Status;
import com.eventbooking.service.EventFinanceService;
import com.eventbooking.service.EventFinanceService.Action;
import com.eventbooking.service.EventFinanceService.ActionResult;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/finance")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
public class EventFinanceController {
    private final EventFinanceService finance;

    @GetMapping
    public EventFinanceService.Overview overview(@RequestParam(required = false) Long eventId,
            @RequestParam(required = false) Long managerId, @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to, @RequestParam(required = false) Status status,
            @RequestParam(required = false) String code) {
        return finance.overview(eventId, managerId, from, to, status, code);
    }

    @GetMapping("/events/{id}")
    public EventFinanceService.Detail event(@PathVariable Long id) {
        return finance.detail(id);
    }

    @GetMapping("/requests/{id}")
    public EventFinanceService.Request request(@PathVariable Long id) {
        return finance.getRequest(id);
    }

    public record Note(@Size(max = 1000) String note) {}
    public record Decision(@NotNull Action action, @Size(max = 1000) String reason) {}

    @PostMapping("/events/{id}/requests")
    @PreAuthorize("hasRole('MANAGER')")
    public ResponseEntity<ActionResult> submit(@PathVariable Long id, @Valid @RequestBody Note body) {
        return respond(finance.submit(id, body.note));
    }

    @PostMapping("/requests/{id}/decision")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ActionResult> decide(@PathVariable Long id, @Valid @RequestBody Decision body) {
        return respond(finance.act(id, body.action, body.reason));
    }

    private ResponseEntity<ActionResult> respond(ActionResult result) {
        return ResponseEntity.status(result.message() == null ? 200 : 409).body(result);
    }
}

package com.amoney.rentify_backend.controller;

import com.amoney.rentify_backend.model.Role;
import com.amoney.rentify_backend.model.User;
import com.amoney.rentify_backend.model.ViewingRequest;
import com.amoney.rentify_backend.model.ViewingStatus;
import com.amoney.rentify_backend.repository.UserRepository;
import com.amoney.rentify_backend.repository.ViewingRequestRepository;
import com.amoney.rentify_backend.service.ChatService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/viewings")
public class ViewingScheduleController {

    private final ChatService chatService;
    private final ViewingRequestRepository viewingRequestRepository;
    private final UserRepository userRepository;

    public ViewingScheduleController(
            ChatService chatService,
            ViewingRequestRepository viewingRequestRepository,
            UserRepository userRepository) {
        this.chatService = chatService;
        this.viewingRequestRepository = viewingRequestRepository;
        this.userRepository = userRepository;
    }

    @PostMapping("/schedule")
    public ResponseEntity<?> bookViewing(
            @AuthenticationPrincipal UserDetails userDetails,
            @RequestBody Map<String, Object> body) {
        if (userDetails == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Please sign in to schedule a viewing"));
        }

        User tenant = userRepository.findByEmail(userDetails.getUsername())
                .orElseThrow(() -> new IllegalStateException("User not found"));

        if (body.get("propertyId") == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "propertyId is required"));
        }

        Long propertyId = Long.valueOf(body.get("propertyId").toString());
        String dateStr = (String) body.get("viewingDate");
        String timeStr = (String) body.get("viewingTime");
        String notes = (String) body.get("notes");

        LocalDate date = dateStr != null && !dateStr.isBlank() ? LocalDate.parse(dateStr) : LocalDate.now().plusDays(1);
        ViewingRequest request = chatService.scheduleViewing(tenant, propertyId, date, timeStr, notes);

        return ResponseEntity.ok(toDto(request));
    }

    @GetMapping("/my-requests")
    public ResponseEntity<?> getMyViewingRequests(
            @AuthenticationPrincipal UserDetails userDetails,
            @RequestParam(value = "scope", required = false) String scope) {
        if (userDetails == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Unauthenticated"));
        }
        User user = userRepository.findByEmail(userDetails.getUsername())
                .orElseThrow(() -> new IllegalStateException("User not found"));

        Map<Long, ViewingRequest> combined = new LinkedHashMap<>();
        if (!"landlord".equalsIgnoreCase(scope)) {
            viewingRequestRepository.findByTenantIdOrderByCreatedAtDesc(user.getId())
                    .forEach(v -> combined.put(v.getId(), v));
        }
        if (!"tenant".equalsIgnoreCase(scope)) {
            viewingRequestRepository.findByLandlordIdOrderByCreatedAtDesc(user.getId())
                    .forEach(v -> combined.put(v.getId(), v));
        }

        List<Map<String, Object>> dtos = combined.values().stream()
                .sorted(Comparator.comparing(ViewingRequest::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .map(this::toDto)
                .collect(Collectors.toList());
        return ResponseEntity.ok(dtos);
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getViewingById(
            @PathVariable Long id,
            @AuthenticationPrincipal UserDetails userDetails) {
        if (userDetails == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Unauthenticated"));
        }
        User user = userRepository.findByEmail(userDetails.getUsername())
                .orElseThrow(() -> new IllegalStateException("User not found"));
        ViewingRequest viewing = viewingRequestRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Viewing request not found: " + id));

        boolean isParticipant = (viewing.getTenant() != null && viewing.getTenant().getId().equals(user.getId()))
                || (viewing.getLandlord() != null && viewing.getLandlord().getId().equals(user.getId()))
                || user.getRole() == Role.ROLE_ADMIN;

        if (!isParticipant) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Not authorized to view this booking"));
        }

        return ResponseEntity.ok(toDto(viewing));
    }

    @PostMapping("/{id}/respond")
    public ResponseEntity<?> respondToViewing(
            @PathVariable Long id,
            @AuthenticationPrincipal UserDetails userDetails,
            @RequestBody Map<String, String> body) {
        if (userDetails == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Unauthenticated"));
        }

        User respondent = userRepository.findByEmail(userDetails.getUsername())
                .orElseThrow(() -> new IllegalStateException("User not found"));

        ViewingRequest existing = viewingRequestRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Viewing request not found: " + id));

        boolean isParticipant = (existing.getTenant() != null && existing.getTenant().getId().equals(respondent.getId()))
                || (existing.getLandlord() != null && existing.getLandlord().getId().equals(respondent.getId()))
                || respondent.getRole() == Role.ROLE_ADMIN;
        if (!isParticipant) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Not authorized to respond to this viewing"));
        }

        String statusStr = body.get("status");
        String comment = body.get("comment");

        ViewingStatus status;
        try {
            status = ViewingStatus.valueOf(statusStr.toUpperCase());
        } catch (Exception e) {
            status = ViewingStatus.ACCEPTED;
        }

        ViewingRequest updated = chatService.respondToViewing(respondent, id, status, comment);
        return ResponseEntity.ok(toDto(updated));
    }

    private Map<String, Object> toDto(ViewingRequest r) {
        Map<String, Object> map = new HashMap<>();
        map.put("id", r.getId());
        if (r.getProperty() != null) {
            map.put("propertyId", r.getProperty().getId());
            map.put("propertyTitle", r.getProperty().getTitle());
            map.put("propertyAddress", r.getProperty().getAddress());
            map.put("propertyImage", r.getProperty().getImageUrl());
            map.put("propertyPrice", r.getProperty().getPrice());
            if (r.getProperty().getPrice() != null) {
                BigDecimal fee = r.getProperty().getPrice().multiply(new BigDecimal("0.10")).setScale(0, RoundingMode.HALF_UP);
                map.put("viewingFee", fee);
            }
        }
        if (r.getTenant() != null) {
            map.put("tenantId", r.getTenant().getId());
            map.put("tenantName", r.getTenant().getFullName());
            map.put("tenantAvatar", r.getTenant().getAvatarUrl());
        }
        if (r.getLandlord() != null) {
            map.put("landlordId", r.getLandlord().getId());
            map.put("landlordName", r.getLandlord().getFullName());
            map.put("landlordAvatar", r.getLandlord().getAvatarUrl());
        }
        map.put("viewingDate", r.getViewingDate() != null ? r.getViewingDate().toString() : null);
        map.put("viewingTime", r.getViewingTime());
        map.put("notes", r.getNotes());
        map.put("status", r.getStatus() != null ? r.getStatus().name() : ViewingStatus.REQUESTED.name());
        map.put("createdAt", r.getCreatedAt() != null ? r.getCreatedAt().toString() : null);
        return map;
    }
}

package com.amoney.rentify_backend.controller;

import com.amoney.rentify_backend.model.IdentityStatus;
import com.amoney.rentify_backend.model.Property;
import com.amoney.rentify_backend.model.User;
import com.amoney.rentify_backend.repository.PropertyRepository;
import com.amoney.rentify_backend.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserRepository userRepository;
    private final PropertyRepository propertyRepository;
    private final PasswordEncoder passwordEncoder;

    public UserController(
            UserRepository userRepository,
            PropertyRepository propertyRepository,
            PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.propertyRepository = propertyRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getPublicUserProfile(@PathVariable Long id) {
        return userRepository.findById(id)
                .map(user -> {
                    Map<String, Object> dto = new HashMap<>();
                    dto.put("id", user.getId());
                    dto.put("fullName", user.getFullName());
                    dto.put("name", user.getFullName());
                    dto.put("role", user.getRole().name());
                    dto.put("identityStatus", user.getIdentityStatus().name());
                    dto.put("agentStatus", user.getAgentStatus().name());
                    dto.put("avatarUrl", user.getAvatarUrl());
                    dto.put("avatar", user.getAvatarUrl());
                    dto.put("county", user.getCounty());
                    dto.put("agencyName", user.getAgencyName());
                    return ResponseEntity.ok((Object) dto);
                })
                .orElse(ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "User not found")));
    }

    @PatchMapping("/me")
    public ResponseEntity<?> updateCurrentUser(
            @AuthenticationPrincipal UserDetails userDetails,
            @RequestBody Map<String, Object> body) {
        if (userDetails == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Unauthenticated"));
        }

        User user = userRepository.findByEmail(userDetails.getUsername())
                .orElseThrow(() -> new IllegalStateException("User not found"));

        if (body.containsKey("fullName") && body.get("fullName") != null) {
            String fullName = body.get("fullName").toString().trim();
            if (!fullName.isBlank()) user.setFullName(fullName);
        }
        if (body.containsKey("phone")) {
            user.setPhone(body.get("phone") != null ? body.get("phone").toString().trim() : null);
        }
        if (body.containsKey("county")) {
            user.setCounty(body.get("county") != null ? body.get("county").toString().trim() : null);
        }
        if (body.containsKey("bio")) {
            user.setBio(body.get("bio") != null ? body.get("bio").toString().trim() : null);
        }
        if (body.containsKey("gender")) {
            user.setGender(body.get("gender") != null ? body.get("gender").toString().trim() : null);
        }
        if (body.containsKey("birthday")) {
            user.setBirthday(body.get("birthday") != null ? body.get("birthday").toString().trim() : null);
        }
        if (body.containsKey("whatsappPhone")) {
            user.setWhatsappPhone(body.get("whatsappPhone") != null ? body.get("whatsappPhone").toString().trim() : null);
        }
        if (body.containsKey("avatarUrl") && body.get("avatarUrl") != null) {
            user.setAvatarUrl(body.get("avatarUrl").toString().trim());
        }

        User saved = userRepository.save(user);
        Map<String, Object> dto = new HashMap<>();
        dto.put("id", saved.getId());
        dto.put("email", saved.getEmail());
        dto.put("fullName", saved.getFullName());
        dto.put("phone", saved.getPhone());
        dto.put("role", saved.getRole().name());
        dto.put("identityStatus", saved.getIdentityStatus().name());
        dto.put("agentStatus", saved.getAgentStatus().name());
        dto.put("verified", saved.getIdentityStatus() == IdentityStatus.VERIFIED_IDENTITY);
        dto.put("active", saved.getActive() == null || saved.getActive());
        dto.put("avatarUrl", saved.getAvatarUrl());
        dto.put("county", saved.getCounty());
        dto.put("bio", saved.getBio());
        dto.put("gender", saved.getGender());
        dto.put("birthday", saved.getBirthday());
        dto.put("whatsappPhone", saved.getWhatsappPhone());
        dto.put("agencyName", saved.getAgencyName());
        dto.put("agencyLicenseNumber", saved.getAgencyLicenseNumber());
        return ResponseEntity.ok(dto);
    }

    @PatchMapping("/me/password")
    public ResponseEntity<?> updatePassword(
            @AuthenticationPrincipal UserDetails userDetails,
            @RequestBody Map<String, String> body) {
        if (userDetails == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Unauthenticated"));
        }

        String currentPassword = body.get("currentPassword");
        String newPassword = body.get("newPassword");
        if (currentPassword == null || newPassword == null || newPassword.length() < 6) {
            return ResponseEntity.badRequest().body(Map.of("error", "Current password and a new password (min 6 chars) are required"));
        }

        User user = userRepository.findByEmail(userDetails.getUsername())
                .orElseThrow(() -> new IllegalStateException("User not found"));

        if (!passwordEncoder.matches(currentPassword, user.getPassword())) {
            return ResponseEntity.badRequest().body(Map.of("error", "Current password is incorrect"));
        }

        user.setPassword(passwordEncoder.encode(newPassword));
        userRepository.save(user);
        return ResponseEntity.ok(Map.of("message", "Password updated successfully"));
    }

    @GetMapping("/me/favorites")
    public ResponseEntity<?> getFavorites(@AuthenticationPrincipal UserDetails userDetails) {
        if (userDetails == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Unauthenticated"));
        }
        User user = userRepository.findByEmail(userDetails.getUsername())
                .orElseThrow(() -> new IllegalStateException("User not found"));

        Set<Long> favIds = user.getFavoritePropertyIds() != null ? user.getFavoritePropertyIds() : Collections.emptySet();
        if (favIds.isEmpty()) {
            return ResponseEntity.ok(Collections.emptyList());
        }
        List<Property> props = propertyRepository.findAllById(favIds);
        List<Map<String, Object>> result = props.stream().map(p -> {
            Map<String, Object> map = new HashMap<>();
            map.put("id", p.getId());
            map.put("title", p.getTitle());
            map.put("price", p.getPrice());
            map.put("imageUrl", p.getImageUrl());
            map.put("county", p.getCounty());
            map.put("sublocation", p.getSublocation());
            map.put("location", (p.getSublocation() != null ? p.getSublocation() + ", " : "") + (p.getCounty() != null ? p.getCounty() : ""));
            return map;
        }).collect(Collectors.toList());
        return ResponseEntity.ok(result);
    }

    @PutMapping("/me/favorites/{propertyId}")
    public ResponseEntity<?> addFavorite(
            @AuthenticationPrincipal UserDetails userDetails,
            @PathVariable Long propertyId) {
        if (userDetails == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Unauthenticated"));
        }
        User user = userRepository.findByEmail(userDetails.getUsername())
                .orElseThrow(() -> new IllegalStateException("User not found"));
        if (user.getFavoritePropertyIds() == null) {
            user.setFavoritePropertyIds(new HashSet<>());
        }
        user.getFavoritePropertyIds().add(propertyId);
        userRepository.save(user);
        return ResponseEntity.ok(Map.of("saved", true, "favoritePropertyIds", user.getFavoritePropertyIds()));
    }

    @DeleteMapping("/me/favorites/{propertyId}")
    public ResponseEntity<?> removeFavorite(
            @AuthenticationPrincipal UserDetails userDetails,
            @PathVariable Long propertyId) {
        if (userDetails == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Unauthenticated"));
        }
        User user = userRepository.findByEmail(userDetails.getUsername())
                .orElseThrow(() -> new IllegalStateException("User not found"));
        if (user.getFavoritePropertyIds() != null) {
            user.getFavoritePropertyIds().remove(propertyId);
            userRepository.save(user);
        }
        return ResponseEntity.ok(Map.of("saved", false, "favoritePropertyIds", user.getFavoritePropertyIds() != null ? user.getFavoritePropertyIds() : Collections.emptySet()));
    }
}

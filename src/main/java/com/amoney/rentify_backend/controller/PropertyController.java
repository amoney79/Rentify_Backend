package com.amoney.rentify_backend.controller;

import com.amoney.rentify_backend.model.Property;
import com.amoney.rentify_backend.model.PropertyReview;
import com.amoney.rentify_backend.model.PropertyVerificationStatus;
import com.amoney.rentify_backend.model.Role;
import com.amoney.rentify_backend.model.User;
import com.amoney.rentify_backend.repository.PropertyRepository;
import com.amoney.rentify_backend.repository.PropertyReviewRepository;
import com.amoney.rentify_backend.repository.UserRepository;
import com.amoney.rentify_backend.service.AzureBlobStorageService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/properties")
public class PropertyController {

    private final PropertyRepository propertyRepository;
    private final PropertyReviewRepository reviewRepository;
    private final UserRepository userRepository;
    private final AzureBlobStorageService blobStorageService;

    public PropertyController(
            PropertyRepository propertyRepository,
            PropertyReviewRepository reviewRepository,
            UserRepository userRepository,
            AzureBlobStorageService blobStorageService) {
        this.propertyRepository = propertyRepository;
        this.reviewRepository = reviewRepository;
        this.userRepository = userRepository;
        this.blobStorageService = blobStorageService;
    }

    /**
     * Public Marketplace Feed: Returns only publicly visible listings with optional search/filter parameters.
     */
    @GetMapping("/public")
    public ResponseEntity<?> getPublicListings(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String county,
            @RequestParam(required = false) String sublocation,
            @RequestParam(required = false) String propertyType,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) BigDecimal minPrice,
            @RequestParam(required = false) BigDecimal maxPrice,
            @RequestParam(required = false) Integer bedrooms,
            @RequestParam(required = false) String amenities) {
        List<Property> list = propertyRepository.findByIsPubliclyVisibleTrue();
        return ResponseEntity.ok(filterProperties(list, q, county, sublocation, propertyType, category, minPrice, maxPrice, bedrooms, amenities)
                .stream()
                .map(this::toDto)
                .collect(Collectors.toList()));
    }

    @GetMapping
    public ResponseEntity<?> getAllProperties(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String county,
            @RequestParam(required = false) String sublocation,
            @RequestParam(required = false) String propertyType,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) BigDecimal minPrice,
            @RequestParam(required = false) BigDecimal maxPrice,
            @RequestParam(required = false) Integer bedrooms,
            @RequestParam(required = false) String amenities) {
        List<Property> list = propertyRepository.findAll();
        return ResponseEntity.ok(filterProperties(list, q, county, sublocation, propertyType, category, minPrice, maxPrice, bedrooms, amenities)
                .stream()
                .map(this::toDto)
                .collect(Collectors.toList()));
    }

    @GetMapping("/mine")
    public ResponseEntity<?> getMyProperties(@AuthenticationPrincipal UserDetails userDetails) {
        if (userDetails == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Unauthenticated"));
        }
        User landlord = userRepository.findByEmail(userDetails.getUsername())
                .orElseThrow(() -> new IllegalStateException("User not found"));
        List<Property> list = propertyRepository.findByLandlordId(landlord.getId());
        list.sort(Comparator.comparing(Property::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder())));
        return ResponseEntity.ok(list.stream().map(this::toDto).collect(Collectors.toList()));
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getPropertyById(@PathVariable Long id) {
        Optional<Property> opt = propertyRepository.findById(id);
        if (opt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Property not found: " + id));
        }
        Property property = opt.get();
        long nextViews = (property.getViewsCount() != null ? property.getViewsCount() : 0L) + 1L;
        property.setViewsCount(nextViews);
        propertyRepository.save(property);
        return ResponseEntity.ok(toDto(property));
    }

    @PostMapping("/upload-image")
    public ResponseEntity<?> uploadPropertyImage(
            @AuthenticationPrincipal UserDetails userDetails,
            @RequestParam("file") MultipartFile file) {
        if (userDetails == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Unauthenticated"));
        }
        String blobName = blobStorageService.uploadFile(file, "property_img");
        String url = blobStorageService.generateSasUrl(blobName);
        return ResponseEntity.ok(Map.of(
                "blobName", blobName,
                "url", url,
                "fileName", file.getOriginalFilename() != null ? file.getOriginalFilename() : blobName
        ));
    }

    @PostMapping
    public ResponseEntity<?> createProperty(
            @AuthenticationPrincipal UserDetails userDetails,
            @RequestBody Map<String, Object> body) {
        if (userDetails == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Unauthenticated"));
        }

        User landlord = userRepository.findByEmail(userDetails.getUsername())
                .orElseThrow(() -> new IllegalStateException("User not found"));

        List<String> amenities = new ArrayList<>();
        Object rawAmenities = body.get("amenities");
        if (rawAmenities instanceof Collection<?>) {
            for (Object item : (Collection<?>) rawAmenities) {
                if (item != null && !item.toString().isBlank()) {
                    amenities.add(item.toString().trim());
                }
            }
        }

        int featuredDays = body.get("featuredDays") != null ? Integer.parseInt(body.get("featuredDays").toString()) : 0;
        LocalDateTime featuredUntil = featuredDays > 0 ? LocalDateTime.now().plusDays(featuredDays) : null;

        boolean verifiedPartner = landlord.getIdentityStatus() == com.amoney.rentify_backend.model.IdentityStatus.VERIFIED_IDENTITY
                && (landlord.getRole() == Role.ROLE_LANDLORD || landlord.getRole() == Role.ROLE_AGENT || landlord.getRole() == Role.ROLE_ADMIN);

        Property property = Property.builder()
                .landlord(landlord)
                .title((String) body.get("title"))
                .description((String) body.get("description"))
                .propertyType(body.get("propertyType") != null ? body.get("propertyType").toString() : "Apartment")
                .county((String) body.get("county"))
                .sublocation((String) body.get("sublocation"))
                .address((String) body.get("address"))
                .price(body.get("price") != null ? new BigDecimal(body.get("price").toString()) : BigDecimal.ZERO)
                .bedrooms(body.get("bedrooms") != null ? Integer.valueOf(body.get("bedrooms").toString()) : 1)
                .bathrooms(body.get("bathrooms") != null ? Integer.valueOf(body.get("bathrooms").toString()) : 1)
                .imageUrl((String) body.get("imageUrl"))
                .amenities(amenities)
                .availability(body.get("availability") != null ? body.get("availability").toString().toUpperCase() : "AVAILABLE")
                .featuredUntil(featuredUntil)
                .verificationStatus(verifiedPartner ? PropertyVerificationStatus.VERIFIED_OWNERSHIP : PropertyVerificationStatus.UNVERIFIED)
                .isPubliclyVisible(verifiedPartner)
                .build();

        Property saved = propertyRepository.save(property);
        return ResponseEntity.ok(toDto(saved));
    }

    @PatchMapping("/{id}/availability")
    public ResponseEntity<?> updateAvailability(
            @PathVariable Long id,
            @AuthenticationPrincipal UserDetails userDetails,
            @RequestBody(required = false) Map<String, String> body) {
        if (userDetails == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Unauthenticated"));
        }
        User currentUser = userRepository.findByEmail(userDetails.getUsername())
                .orElseThrow(() -> new IllegalStateException("User not found"));
        Property property = propertyRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Property not found: " + id));

        boolean isOwner = property.getLandlord() != null && property.getLandlord().getId().equals(currentUser.getId());
        boolean isAdmin = currentUser.getRole() == Role.ROLE_ADMIN;
        if (!isOwner && !isAdmin) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Not authorized to update this property"));
        }

        String requested = body != null ? body.get("availability") : null;
        String current = property.getAvailability() != null ? property.getAvailability() : "AVAILABLE";
        String next = requested != null && !requested.isBlank()
                ? requested.trim().toUpperCase()
                : ("AVAILABLE".equalsIgnoreCase(current) ? "OCCUPIED" : "AVAILABLE");

        property.setAvailability(next);
        property.setUpdatedAt(LocalDateTime.now());
        Property saved = propertyRepository.save(property);
        return ResponseEntity.ok(toDto(saved));
    }

    @PostMapping("/{id}/promote")
    public ResponseEntity<?> promoteProperty(
            @PathVariable Long id,
            @AuthenticationPrincipal UserDetails userDetails,
            @RequestBody Map<String, Object> body) {
        if (userDetails == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Unauthenticated"));
        }
        User currentUser = userRepository.findByEmail(userDetails.getUsername())
                .orElseThrow(() -> new IllegalStateException("User not found"));
        Property property = propertyRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Property not found: " + id));

        boolean isOwner = property.getLandlord() != null && property.getLandlord().getId().equals(currentUser.getId());
        boolean isAdmin = currentUser.getRole() == Role.ROLE_ADMIN;
        if (!isOwner && !isAdmin) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Not authorized to promote this property"));
        }

        int days = body.get("days") != null ? Math.max(1, Integer.parseInt(body.get("days").toString())) : 3;
        property.setFeaturedUntil(LocalDateTime.now().plusDays(days));
        property.setUpdatedAt(LocalDateTime.now());
        return ResponseEntity.ok(toDto(propertyRepository.save(property)));
    }

    @GetMapping("/{id}/reviews")
    public ResponseEntity<?> getPropertyReviews(@PathVariable Long id) {
        List<PropertyReview> reviews = reviewRepository.findByPropertyIdOrderByCreatedAtDesc(id);
        double avg = reviews.isEmpty() ? 0.0 : reviews.stream().mapToInt(r -> r.getRating() != null ? r.getRating() : 5).average().orElse(0.0);
        List<Map<String, Object>> items = reviews.stream().map(this::toReviewDto).collect(Collectors.toList());
        return ResponseEntity.ok(Map.of(
                "averageRating", Math.round(avg * 10.0) / 10.0,
                "totalReviews", reviews.size(),
                "items", items
        ));
    }

    @PostMapping("/{id}/reviews")
    public ResponseEntity<?> addPropertyReview(
            @PathVariable Long id,
            @AuthenticationPrincipal UserDetails userDetails,
            @RequestBody Map<String, Object> body) {
        if (userDetails == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Sign in to post a review"));
        }
        User author = userRepository.findByEmail(userDetails.getUsername())
                .orElseThrow(() -> new IllegalStateException("User not found"));
        Property property = propertyRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Property not found: " + id));

        int rating = body.get("rating") != null ? Integer.parseInt(body.get("rating").toString()) : 5;
        rating = Math.max(1, Math.min(5, rating));
        String comment = body.get("comment") != null ? body.get("comment").toString().trim() : "";
        if (comment.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Review comment is required"));
        }

        PropertyReview review = PropertyReview.builder()
                .property(property)
                .author(author)
                .rating(rating)
                .comment(comment)
                .build();

        return ResponseEntity.ok(toReviewDto(reviewRepository.save(review)));
    }

    private List<Property> filterProperties(
            List<Property> list,
            String q,
            String county,
            String sublocation,
            String propertyType,
            String category,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            Integer bedrooms,
            String amenitiesParam) {

        String query = q != null ? q.trim().toLowerCase(Locale.ROOT) : "";
        String countyNorm = county != null ? county.trim().toLowerCase(Locale.ROOT) : "";
        String subNorm = sublocation != null ? sublocation.trim().toLowerCase(Locale.ROOT).replace("-", " ") : "";
        String typeNorm = propertyType != null ? propertyType.trim().toLowerCase(Locale.ROOT) : "";
        String catNorm = category != null ? category.trim().toLowerCase(Locale.ROOT) : "";
        List<String> requiredAmenities = amenitiesParam == null || amenitiesParam.isBlank()
                ? Collections.emptyList()
                : Arrays.stream(amenitiesParam.split(","))
                        .map(s -> s.trim().toLowerCase(Locale.ROOT))
                        .filter(s -> !s.isBlank())
                        .collect(Collectors.toList());

        return list.stream().filter(p -> {
            if (!query.isBlank()) {
                String haystack = String.join(" ",
                        safe(p.getTitle()),
                        safe(p.getDescription()),
                        safe(p.getPropertyType()),
                        safe(p.getCounty()),
                        safe(p.getSublocation()),
                        safe(p.getAddress())
                ).toLowerCase(Locale.ROOT);
                if (!haystack.contains(query)) return false;
            }
            if (!countyNorm.isBlank() && !safe(p.getCounty()).toLowerCase(Locale.ROOT).contains(countyNorm)) {
                return false;
            }
            if (!subNorm.isBlank()) {
                String subHaystack = (safe(p.getSublocation()) + " " + safe(p.getAddress())).toLowerCase(Locale.ROOT);
                if (!subHaystack.contains(subNorm)) return false;
            }
            if (!typeNorm.isBlank() && !"all".equals(typeNorm)) {
                String pt = safe(p.getPropertyType()).toLowerCase(Locale.ROOT);
                if (!pt.contains(typeNorm) && !typeNorm.contains(pt)) return false;
            }
            if (!catNorm.isBlank() && !matchesCategory(p, catNorm)) {
                return false;
            }
            if (minPrice != null && p.getPrice() != null && p.getPrice().compareTo(minPrice) < 0) {
                return false;
            }
            if (maxPrice != null && p.getPrice() != null && p.getPrice().compareTo(maxPrice) > 0) {
                return false;
            }
            if (bedrooms != null && bedrooms > 0 && (p.getBedrooms() == null || p.getBedrooms() < bedrooms)) {
                return false;
            }
            if (!requiredAmenities.isEmpty()) {
                List<String> propAmenities = p.getAmenities() == null ? Collections.emptyList()
                        : p.getAmenities().stream().map(a -> a.toLowerCase(Locale.ROOT)).collect(Collectors.toList());
                for (String req : requiredAmenities) {
                    if (propAmenities.stream().noneMatch(a -> a.contains(req))) return false;
                }
            }
            return true;
        }).collect(Collectors.toList());
    }

    private boolean matchesCategory(Property p, String category) {
        String pt = safe(p.getPropertyType()).toLowerCase(Locale.ROOT);
        String title = safe(p.getTitle()).toLowerCase(Locale.ROOT);
        switch (category) {
            case "apartments":
                return pt.contains("apartment") || pt.contains("penthouse") || title.contains("apartment") || title.contains("loft") || title.contains("studio");
            case "houses":
                return pt.contains("villa") || pt.contains("house") || pt.contains("mansion") || title.contains("house") || title.contains("villa");
            case "shared":
                return pt.contains("bedsitter") || pt.contains("shared") || pt.contains("room") || title.contains("bedsitter");
            case "furnished":
                return pt.contains("studio") || title.contains("studio") || title.contains("furnished") || title.contains("airbnb");
            case "office":
                return pt.contains("office") || title.contains("office");
            case "land":
                return pt.contains("land") || pt.contains("plot");
            case "luxury":
                return pt.contains("penthouse") || pt.contains("villa") || title.contains("luxury") || (p.getPrice() != null && p.getPrice().compareTo(new BigDecimal("60000")) >= 0);
            default:
                return true;
        }
    }

    private String safe(String val) {
        return val != null ? val : "";
    }

    private Map<String, Object> toReviewDto(PropertyReview r) {
        Map<String, Object> map = new HashMap<>();
        map.put("id", r.getId());
        map.put("propertyId", r.getProperty() != null ? r.getProperty().getId() : null);
        map.put("authorId", r.getAuthor() != null ? r.getAuthor().getId() : null);
        map.put("authorName", r.getAuthor() != null ? r.getAuthor().getFullName() : "Anonymous");
        map.put("authorAvatar", r.getAuthor() != null ? r.getAuthor().getAvatarUrl() : null);
        map.put("rating", r.getRating());
        map.put("comment", r.getComment());
        map.put("createdAt", r.getCreatedAt() != null ? r.getCreatedAt().toString() : null);
        return map;
    }

    private Map<String, Object> toDto(Property p) {
        Map<String, Object> map = new HashMap<>();
        map.put("id", p.getId());
        map.put("title", p.getTitle());
        map.put("description", p.getDescription());
        map.put("propertyType", p.getPropertyType());
        map.put("county", p.getCounty());
        map.put("sublocation", p.getSublocation());
        map.put("address", p.getAddress());
        map.put("location", buildLocation(p));
        map.put("price", p.getPrice());
        map.put("bedrooms", p.getBedrooms());
        map.put("bathrooms", p.getBathrooms());
        map.put("imageUrl", p.getImageUrl());
        map.put("amenities", p.getAmenities() != null ? p.getAmenities() : Collections.emptyList());
        map.put("availability", p.getAvailability() != null ? p.getAvailability() : "AVAILABLE");
        map.put("viewsCount", p.getViewsCount() != null ? p.getViewsCount() : 0L);
        map.put("featuredUntil", p.getFeaturedUntil() != null ? p.getFeaturedUntil().toString() : null);
        map.put("isFeatured", p.getFeaturedUntil() != null && p.getFeaturedUntil().isAfter(LocalDateTime.now()));
        map.put("verificationStatus", p.getVerificationStatus() != null ? p.getVerificationStatus().name() : "UNVERIFIED");
        map.put("isPubliclyVisible", p.getIsPubliclyVisible());
        if (p.getLandlord() != null) {
            map.put("landlordId", p.getLandlord().getId());
            map.put("landlordName", p.getLandlord().getFullName());
            map.put("landlordRole", p.getLandlord().getRole().name());
            map.put("landlordIdentityStatus", p.getLandlord().getIdentityStatus().name());
            map.put("landlordAgentStatus", p.getLandlord().getAgentStatus().name());
            map.put("landlordAvatar", p.getLandlord().getAvatarUrl());
        }
        map.put("createdAt", p.getCreatedAt() != null ? p.getCreatedAt().toString() : null);
        return map;
    }

    private String buildLocation(Property p) {
        if (p.getSublocation() != null && !p.getSublocation().isBlank() && p.getCounty() != null && !p.getCounty().isBlank()) {
            return p.getSublocation() + ", " + p.getCounty();
        }
        if (p.getAddress() != null && !p.getAddress().isBlank()) return p.getAddress();
        if (p.getCounty() != null && !p.getCounty().isBlank()) return p.getCounty();
        return "Kenya";
    }
}

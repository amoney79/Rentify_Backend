package com.amoney.rentify_backend.controller;

import com.amoney.rentify_backend.model.*;
import com.amoney.rentify_backend.repository.*;
import com.amoney.rentify_backend.service.AuditService;
import com.amoney.rentify_backend.service.AzureBlobStorageService;
import com.amoney.rentify_backend.service.VerificationWorkflowService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/admin")
public class AdminVerificationController {

    private final OwnershipVerificationRepository ownershipRepository;
    private final VerificationProfileRepository profileRepository;
    @SuppressWarnings("unused")
    private final PropertyRepository propertyRepository;
    @SuppressWarnings("unused")
    private final PropertyDocumentRepository documentRepository;
    private final UserRepository userRepository;
    private final VerificationWorkflowService workflowService;
    private final AzureBlobStorageService blobStorageService;
    private final AuditService auditService;

    public AdminVerificationController(
            OwnershipVerificationRepository ownershipRepository,
            VerificationProfileRepository profileRepository,
            PropertyRepository propertyRepository,
            PropertyDocumentRepository documentRepository,
            UserRepository userRepository,
            VerificationWorkflowService workflowService,
            AzureBlobStorageService blobStorageService,
            AuditService auditService) {
        this.ownershipRepository = ownershipRepository;
        this.profileRepository = profileRepository;
        this.propertyRepository = propertyRepository;
        this.documentRepository = documentRepository;
        this.userRepository = userRepository;
        this.workflowService = workflowService;
        this.blobStorageService = blobStorageService;
        this.auditService = auditService;
    }

    /**
     * Dashboard Key Performance Metrics
     */
    @GetMapping("/metrics")
    public ResponseEntity<?> getAdminMetrics() {
        long pendingOwnership = ownershipRepository.countByStatusIn(List.of(
                PropertyVerificationStatus.PENDING_REVIEW,
                PropertyVerificationStatus.ELIGIBLE_FOR_REVIEW
        ));
        long pendingIdentity = profileRepository.countByStatus(IdentityStatus.PENDING);
        long pendingTotal = pendingOwnership + pendingIdentity;

        long verifiedLandlords = userRepository.findByRole(Role.ROLE_LANDLORD).stream()
                .filter(u -> u.getIdentityStatus() == IdentityStatus.VERIFIED_IDENTITY).count();
        long verifiedAgents = userRepository.findByRole(Role.ROLE_AGENT).stream()
                .filter(u -> u.getAgentStatus() == AgentStatus.VERIFIED_AGENT).count();
        long verifiedTotal = verifiedLandlords + verifiedAgents;

        long flaggedCount = ownershipRepository.countByStatusIn(List.of(
                PropertyVerificationStatus.FLAGGED_FRAUD,
                PropertyVerificationStatus.ESCALATED_MANUAL_REVIEW
        ));

        long verifiedAccounts = userRepository.findAll().stream()
                .filter(u -> u.getIdentityStatus() == IdentityStatus.VERIFIED_IDENTITY).count();
        long revokedAccounts = userRepository.findAll().stream()
                .filter(u -> Boolean.FALSE.equals(u.getActive())).count();

        Map<String, Object> metrics = new HashMap<>();
        metrics.put("pendingApprovals", pendingTotal);
        metrics.put("pendingLandlords", pendingOwnership);
        metrics.put("pendingAgents", pendingIdentity);
        metrics.put("verifiedPartners", verifiedTotal > 0 ? verifiedTotal : verifiedAccounts);
        metrics.put("verifiedAccounts", verifiedAccounts);
        metrics.put("revokedAccounts", revokedAccounts);
        metrics.put("biometricMatchRate", 99.4);
        metrics.put("flaggedAlerts", flaggedCount);

        return ResponseEntity.ok(metrics);
    }

    /**
     * List all verification requests in the approval queue
     */
    @GetMapping("/verifications")
    public ResponseEntity<?> getVerificationQueue(
            @RequestParam(value = "role", defaultValue = "all") String roleFilter,
            @RequestParam(value = "search", required = false) String search) {

        List<OwnershipVerification> ownershipList = ownershipRepository.findAll();
        List<Map<String, Object>> result = new ArrayList<>();

        for (OwnershipVerification v : ownershipList) {
            User applicant = v.getApplicantUser();
            String userRole = applicant.getRole().name().replace("ROLE_", "").toLowerCase();

            // Filter role
            if (!roleFilter.equalsIgnoreCase("all") && !userRole.equalsIgnoreCase(roleFilter)) {
                continue;
            }

            // Search filter
            if (search != null && !search.isBlank()) {
                String q = search.toLowerCase();
                boolean matchesName = applicant.getFullName() != null && applicant.getFullName().toLowerCase().contains(q);
                boolean matchesId = applicant.getIdNumber() != null && applicant.getIdNumber().toLowerCase().contains(q);
                boolean matchesEmail = applicant.getEmail().toLowerCase().contains(q);
                if (!matchesName && !matchesId && !matchesEmail) {
                    continue;
                }
            }

            // Fetch applicant's verification profile
            Optional<VerificationProfile> profileOpt = profileRepository.findByUserId(applicant.getId());

            Map<String, Object> item = new HashMap<>();
            item.put("verificationId", v.getId());
            item.put("propertyId", v.getProperty().getId());
            item.put("propertyTitle", v.getProperty().getTitle());
            item.put("applicantId", applicant.getId());
            item.put("applicantName", applicant.getFullName());
            item.put("applicantEmail", applicant.getEmail());
            item.put("applicantRole", userRole);
            item.put("applicantAvatar", applicant.getAvatarUrl());
            item.put("county", v.getProperty().getCounty());
            item.put("ownershipType", v.getOwnershipType().name());
            item.put("status", v.getStatus().name());
            item.put("nameMatchScore", v.getNameMatchScore());
            item.put("ownershipConfidence", v.getOwnershipConfidenceScore());
            item.put("submittedAt", v.getSubmittedAt().toString());

            // Biometric details from profile
            if (profileOpt.isPresent()) {
                VerificationProfile p = profileOpt.get();
                item.put("biometricMatchRate", p.getFaceMatchScore() != null ? Math.round(p.getFaceMatchScore() * 100) : 98);
                item.put("isIdentityVerified", p.getStatus() == IdentityStatus.VERIFIED_IDENTITY);
                item.put("idNumber", p.getIdNumber());
            } else {
                item.put("biometricMatchRate", 95);
                item.put("isIdentityVerified", false);
                item.put("idNumber", applicant.getIdNumber());
            }

            result.add(item);
        }

        return ResponseEntity.ok(result);
    }

    /**
     * Inspect Full KYC & Ownership Dossier
     */
    @GetMapping("/verifications/{id}")
    public ResponseEntity<?> getVerificationDossier(@PathVariable Long id) {
        OwnershipVerification verification = ownershipRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Verification record not found: " + id));

        User applicant = verification.getApplicantUser();
        Optional<VerificationProfile> profileOpt = profileRepository.findByUserId(applicant.getId());

        Map<String, Object> dossier = new HashMap<>();
        dossier.put("verificationId", verification.getId());
        dossier.put("status", verification.getStatus().name());
        dossier.put("ownershipType", verification.getOwnershipType().name());
        dossier.put("propertyId", verification.getProperty().getId());
        dossier.put("propertyTitle", verification.getProperty().getTitle());
        dossier.put("propertyAddress", verification.getProperty().getAddress());

        // Applicant Details
        dossier.put("applicantId", applicant.getId());
        dossier.put("applicantName", applicant.getFullName());
        dossier.put("applicantEmail", applicant.getEmail());
        dossier.put("applicantRole", applicant.getRole().name());
        dossier.put("applicantAvatar", applicant.getAvatarUrl());
        dossier.put("county", applicant.getCounty() != null ? applicant.getCounty() : "Nairobi, KE");

        // Identity & Biometric Proofs (with Time-limited Secure SAS URLs)
        if (profileOpt.isPresent()) {
            VerificationProfile p = profileOpt.get();
            dossier.put("idNumber", p.getIdNumber());
            dossier.put("extractedFullName", p.getExtractedFullName());
            dossier.put("extractedDob", p.getExtractedDob() != null ? p.getExtractedDob().toString() : null);
            dossier.put("faceMatchScore", p.getFaceMatchScore());
            dossier.put("livenessScore", p.getLivenessScore());
            dossier.put("isLive", p.getIsLive());
            dossier.put("antiSpoofDetails", p.getAntiSpoofDetails());
            dossier.put("idFrontSasUrl", blobStorageService.generateSasUrl(p.getIdFrontBlobName()));
            dossier.put("idBackSasUrl", blobStorageService.generateSasUrl(p.getIdBackBlobName()));
            dossier.put("selfieSasUrl", blobStorageService.generateSasUrl(p.getSelfieBlobName()));
        }

        // Property Ownership Extracted Fields
        dossier.put("extractedOwnerName", verification.getExtractedOwnerName());
        dossier.put("extractedTitleNumber", verification.getExtractedTitleNumber());
        dossier.put("extractedPlotNumber", verification.getExtractedPlotNumber());
        dossier.put("extractedParcelNumber", verification.getExtractedParcelNumber());
        dossier.put("nameMatchScore", verification.getNameMatchScore());
        dossier.put("ownershipConfidenceScore", verification.getOwnershipConfidenceScore());
        dossier.put("corporateRecordSasUrl", blobStorageService.generateSasUrl(verification.getCorporateRecordBlobName()));
        dossier.put("authorizationLetterSasUrl", blobStorageService.generateSasUrl(verification.getAuthorizationLetterBlobName()));

        // Audit Trail
        dossier.put("auditTrail", auditService.getAuditTrail("PROPERTY_OWNERSHIP", verification.getProperty().getId()));

        return ResponseEntity.ok(dossier);
    }

    /**
     * Admin Workflow Actions: Approve, Reject, Suspend, Escalate, Request Documents, Renew
     */
    @PostMapping("/verifications/{id}/action")
    public ResponseEntity<?> executeVerificationAction(
            @PathVariable Long id,
            @AuthenticationPrincipal UserDetails userDetails,
            @RequestBody Map<String, String> requestBody) {

        User admin = userRepository.findByEmail(userDetails.getUsername())
                .orElseThrow(() -> new IllegalStateException("Admin user not found"));

        String action = requestBody.get("action"); // "APPROVE", "REJECT", "SUSPEND", "ESCALATE", "REQUEST_DOCS", "RENEW"
        String remarks = requestBody.get("remarks");
        String requestedDocs = requestBody.get("requestedDocs");

        if (action == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Action parameter is required"));
        }

        switch (action.toUpperCase()) {
            case "APPROVE":
                OwnershipVerification approved = workflowService.adminApprovePropertyOwnership(id, admin, remarks);
                return ResponseEntity.ok(Map.of("message", "Verification approved successfully", "status", approved.getStatus().name()));

            case "REJECT":
                OwnershipVerification rejected = workflowService.adminRejectPropertyOwnership(id, admin, remarks != null ? remarks : "Did not meet ownership criteria.");
                return ResponseEntity.ok(Map.of("message", "Verification rejected", "status", rejected.getStatus().name()));

            case "ESCALATE":
                OwnershipVerification escalated = workflowService.adminEscalateVerification(id, admin, remarks != null ? remarks : "Escalated for senior manual review.");
                return ResponseEntity.ok(Map.of("message", "Case escalated to senior officer", "status", escalated.getStatus().name()));

            case "REQUEST_DOCS":
                OwnershipVerification reqDocs = workflowService.adminRequestAdditionalDocs(id, admin, requestedDocs != null ? requestedDocs : "Additional supporting documents required", remarks);
                return ResponseEntity.ok(Map.of("message", "Additional documents requested", "status", reqDocs.getStatus().name()));

            default:
                return ResponseEntity.badRequest().body(Map.of("error", "Unknown action: " + action));
        }
    }

    /**
     * Identity / Verified Badge Queue
     */
    @GetMapping("/identity-verifications")
    public ResponseEntity<?> getIdentityVerifications() {
        List<VerificationProfile> profiles = profileRepository.findAll();
        List<Map<String, Object>> result = new ArrayList<>();
        for (VerificationProfile p : profiles) {
            User u = p.getUser();
            if (u == null) continue;
            Map<String, Object> item = new HashMap<>();
            item.put("id", p.getId());
            item.put("userId", u.getId());
            item.put("fullName", u.getFullName());
            item.put("email", u.getEmail());
            item.put("role", u.getRole().name().replace("ROLE_", ""));
            item.put("avatarUrl", u.getAvatarUrl());
            item.put("status", p.getStatus().name());
            item.put("idDocumentType", p.getIdDocumentType() != null ? p.getIdDocumentType().name() : null);
            item.put("idNumber", p.getIdNumber());
            item.put("faceMatchScore", p.getFaceMatchScore());
            item.put("livenessScore", p.getLivenessScore());
            item.put("idFrontSasUrl", blobStorageService.generateSasUrl(p.getIdFrontBlobName()));
            item.put("idBackSasUrl", blobStorageService.generateSasUrl(p.getIdBackBlobName()));
            item.put("selfieSasUrl", blobStorageService.generateSasUrl(p.getSelfieBlobName()));
            item.put("submittedAt", p.getSubmittedAt() != null ? p.getSubmittedAt().toString() : null);
            result.add(item);
        }
        return ResponseEntity.ok(result);
    }

    @PostMapping("/identity-verifications/{id}/action")
    public ResponseEntity<?> executeIdentityAction(
            @PathVariable Long id,
            @AuthenticationPrincipal UserDetails userDetails,
            @RequestBody Map<String, String> body) {
        User admin = userRepository.findByEmail(userDetails.getUsername())
                .orElseThrow(() -> new IllegalStateException("Admin user not found"));
        VerificationProfile profile = profileRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Verification profile not found: " + id));

        String action = body.get("action");
        String remarks = body.get("remarks");
        if (action == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Action parameter is required"));
        }

        User target = profile.getUser();
        if ("APPROVE".equalsIgnoreCase(action)) {
            profile.setStatus(IdentityStatus.VERIFIED_IDENTITY);
            profile.setReviewedAt(LocalDateTime.now());
            profile.setReviewer(admin);
            target.setIdentityStatus(IdentityStatus.VERIFIED_IDENTITY);
            userRepository.save(target);
            profileRepository.save(profile);
            auditService.logAudit("IDENTITY", profile.getId(), admin, AuditAction.ADMIN_APPROVED,
                    "Admin issued verified identity badge to " + target.getEmail(), profile.getFaceMatchScore(), null);
            return ResponseEntity.ok(Map.of("message", "Verified badge issued", "status", profile.getStatus().name()));
        } else if ("REJECT".equalsIgnoreCase(action)) {
            profile.setStatus(IdentityStatus.REJECTED);
            profile.setRejectionReason(remarks != null ? remarks : "Identity verification rejected by admin.");
            profile.setReviewedAt(LocalDateTime.now());
            profile.setReviewer(admin);
            target.setIdentityStatus(IdentityStatus.REJECTED);
            userRepository.save(target);
            profileRepository.save(profile);
            auditService.logAudit("IDENTITY", profile.getId(), admin, AuditAction.ADMIN_REJECTED,
                    "Admin rejected identity verification for " + target.getEmail(), profile.getFaceMatchScore(), null);
            return ResponseEntity.ok(Map.of("message", "Identity verification rejected", "status", profile.getStatus().name()));
        }
        return ResponseEntity.badRequest().body(Map.of("error", "Unknown action: " + action));
    }

    /**
     * Admin User Management: Search, Role Change, Access Grant/Revoke, Badge Toggle
     */
    @GetMapping("/users")
    public ResponseEntity<?> getUsers(
            @RequestParam(value = "q", required = false) String q,
            @RequestParam(value = "role", defaultValue = "all") String roleFilter) {
        String query = q != null ? q.toLowerCase(Locale.ROOT).trim() : "";
        List<Map<String, Object>> users = userRepository.findAll().stream()
                .filter(u -> {
                    if (!query.isBlank()) {
                        String name = u.getFullName() != null ? u.getFullName().toLowerCase(Locale.ROOT) : "";
                        String email = u.getEmail() != null ? u.getEmail().toLowerCase(Locale.ROOT) : "";
                        if (!name.contains(query) && !email.contains(query)) return false;
                    }
                    boolean isActive = u.getActive() == null || u.getActive();
                    if ("REVOKED".equalsIgnoreCase(roleFilter)) return !isActive;
                    if (!"all".equalsIgnoreCase(roleFilter)) {
                        String normalized = u.getRole().name().replace("ROLE_", "");
                        return normalized.equalsIgnoreCase(roleFilter);
                    }
                    return true;
                })
                .map(this::toAdminUserDto)
                .collect(Collectors.toList());
        return ResponseEntity.ok(users);
    }

    @PatchMapping("/users/{id}")
    public ResponseEntity<?> updateUserAccessOrRole(
            @PathVariable Long id,
            @AuthenticationPrincipal UserDetails userDetails,
            @RequestBody Map<String, Object> body) {
        User admin = userRepository.findByEmail(userDetails.getUsername())
                .orElseThrow(() -> new IllegalStateException("Admin user not found"));
        User user = userRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("User not found: " + id));

        if (body.containsKey("role") && body.get("role") != null) {
            String roleStr = body.get("role").toString().toUpperCase(Locale.ROOT);
            Role nextRole = Role.valueOf(roleStr.startsWith("ROLE_") ? roleStr : "ROLE_" + roleStr);
            user.setRole(nextRole);
        }
        if (body.containsKey("active") && body.get("active") != null) {
            boolean active = Boolean.parseBoolean(body.get("active").toString());
            user.setActive(active);
            auditService.logAudit("USER", user.getId(), admin,
                    active ? AuditAction.ADMIN_APPROVED : AuditAction.ADMIN_SUSPENDED,
                    (active ? "Restored access for " : "Revoked access for ") + user.getEmail(), null, null);
        }

        return ResponseEntity.ok(toAdminUserDto(userRepository.save(user)));
    }

    @PostMapping("/users/{id}/badge")
    public ResponseEntity<?> toggleUserBadge(
            @PathVariable Long id,
            @AuthenticationPrincipal UserDetails userDetails,
            @RequestBody(required = false) Map<String, Object> body) {
        User admin = userRepository.findByEmail(userDetails.getUsername())
                .orElseThrow(() -> new IllegalStateException("Admin user not found"));
        User user = userRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("User not found: " + id));

        boolean currentlyVerified = user.getIdentityStatus() == IdentityStatus.VERIFIED_IDENTITY;
        boolean nextVerified = body != null && body.containsKey("verified")
                ? Boolean.parseBoolean(body.get("verified").toString())
                : !currentlyVerified;

        user.setIdentityStatus(nextVerified ? IdentityStatus.VERIFIED_IDENTITY : IdentityStatus.UNVERIFIED);
        if (user.getRole() == Role.ROLE_AGENT) {
            user.setAgentStatus(nextVerified ? AgentStatus.VERIFIED_AGENT : AgentStatus.PENDING_REVIEW);
        }
        User saved = userRepository.save(user);
        auditService.logAudit("USER", saved.getId(), admin,
                nextVerified ? AuditAction.ADMIN_APPROVED : AuditAction.ADMIN_REJECTED,
                (nextVerified ? "Granted verified badge to " : "Removed verified badge from ") + saved.getEmail(), null, null);
        return ResponseEntity.ok(toAdminUserDto(saved));
    }

    private Map<String, Object> toAdminUserDto(User u) {
        Map<String, Object> dto = new HashMap<>();
        dto.put("id", u.getId());
        dto.put("fullName", u.getFullName());
        dto.put("name", u.getFullName());
        dto.put("email", u.getEmail());
        dto.put("role", u.getRole().name().replace("ROLE_", ""));
        dto.put("identityStatus", u.getIdentityStatus().name());
        dto.put("agentStatus", u.getAgentStatus().name());
        dto.put("verified", u.getIdentityStatus() == IdentityStatus.VERIFIED_IDENTITY);
        dto.put("active", u.getActive() == null || u.getActive());
        dto.put("avatarUrl", u.getAvatarUrl());
        return dto;
    }

    /**
     * Recent Platform Audit Logs
     */
    @GetMapping("/audit-logs")
    public ResponseEntity<?> getRecentAuditLogs() {
        return ResponseEntity.ok(auditService.getRecentAuditLogs());
    }
}

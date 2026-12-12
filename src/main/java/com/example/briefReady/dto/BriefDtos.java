package com.example.briefReady.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;

public final class BriefDtos {

    private BriefDtos() {}

    public record AnalyzeRequest(
            @NotBlank(message = "Project request cannot be empty")
            @Size(max = 10000, message = "Request must be under 10,000 characters")
            String rawRequest
    ) {}

    public record AuditItem(
            String id,
            String status,                  // CONFIRMED, UNCLEAR, MISSING
            String layer,                   // FRONTEND, BACKEND, ASSETS_ACCESS, DEPLOYMENT, TIMELINE, DEFINITION_OF_DONE
            String statement,
            @Nullable String exactQuote,    // Null for MISSING; verified verbatim substring for CONFIRMED/UNCLEAR
            int startIndex,                 // Character offset in rawRequest (-1 if not found)
            int endIndex,
            String riskReason,
            List<String> fallbackChips
    ) {}

    public record BriefField(
            String key,
            String label,
            String value,                   // Confirmed statement or "To be confirmed"
            String status,                  // CONFIRMED, PROPOSED, TBC
            @Nullable String sourceQuote
    ) {}

    public record ChecklistItem(
            String id,
            String task,
            String statusNote,              // "Confirmed" or "To be confirmed"
            boolean completed
    ) {}

    public record ClientQuestion(
            String id,
            int priority,
            String category,
            String questionText,
            List<String> quickChips,
            String clientAnswer,
            boolean needsAdvice
    ) {}

    public record BriefResponse(
            String sessionToken,
            String engagementType,          // GREENFIELD_BUILD, EXISTING_FRONTEND, EXISTING_BACKEND, EXISTING_FULLSTACK
            int readinessScore,
            String riskLevel,
            String originalRequest,
            List<AuditItem> auditItems,
            List<BriefField> briefFields,
            List<ChecklistItem> checklist,
            List<ClientQuestion> questions
    ) {}

    public record ClientReplySubmission(
            @Nullable Map<String, String> answers,
            @Nullable Map<String, Boolean> needsAdvice
    ) {}
}
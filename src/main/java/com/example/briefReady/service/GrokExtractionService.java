package com.example.briefReady.service;


import com.example.briefReady.dto.BriefDtos.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;

import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.*;



import com.example.briefReady.dto.BriefDtos.*;


import java.util.*;

@Service
public class GrokExtractionService {

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final QuoteVerifierService quoteVerifier;

    @Value("${GROQ_URL:https://api.groq.com/openai/v1/chat/completions}")
    private String apiUrl;

    @Value("${GROQ_API_KEY:}")
    private String apiKey;

    @Value("${GROQ_MODEL:openai/gpt-oss-20b}")
    private String model;

    private static final String SYSTEM_PROMPT = """
            You are BriefReady, a strict project-scope auditor. Analyze the client request inside <client_request> tags.
            RULES:
            1. NEVER invent, guess, or assume unstated requirements, page counts, tech stacks, or timelines.
            2. Classify engagementType as GREENFIELD_BUILD, EXISTING_FRONTEND, EXISTING_BACKEND, or EXISTING_FULLSTACK.
            3. Extract items across relevant engineering layers (FRONTEND, BACKEND, ASSETS_ACCESS, DEPLOYMENT, TIMELINE, DEFINITION_OF_DONE).
            4. Status rules:
               - CONFIRMED: Explicitly stated fact. MUST include exactQuote copied character-for-character from input.
               - UNCLEAR: Vague/subjective words (e.g., "modern", "quickly", "simple", "ASAP", "looks old"). MUST include exactQuote.
               - MISSING: Important unsettled decisions (pages/scope, features, content/code ownership, deadline, definition of done). Include 2-3 short fallbackChips.
            5. Return ONLY valid JSON matching this schema:
            {
              "engagementType": "GREENFIELD_BUILD",
              "auditItems": [
                {"status":"CONFIRMED","layer":"FRONTEND","statement":"...","exactQuote":"...","riskReason":"","fallbackChips":[]}
              ],
              "questions": [
                {"priority":1,"category":"Scope","questionText":"...","quickChips":["Option A","Option B"]}
              ]
            }
            """;

    public GrokExtractionService(ObjectMapper objectMapper, QuoteVerifierService quoteVerifier) {
        this.restClient = RestClient.create();
        this.objectMapper = objectMapper;
        this.quoteVerifier = quoteVerifier;
    }

    public BriefResponse analyzeRequest(String rawRequest, String sessionToken) {
        try {
            if (apiKey != null && !apiKey.isBlank()) {
                return callGrokAndBuild(rawRequest, sessionToken);
            }
        } catch (Exception e) {
            System.err.println("Groq API call failed: " + e.getMessage());
            e.printStackTrace();
        }
        return buildDeterministicFallback(rawRequest, sessionToken);
    }

    private BriefResponse callGrokAndBuild(String rawRequest, String sessionToken) throws Exception {
        // UPDATED PART 1: Added response_format json_object + low reasoning_effort for fast, clean JSON
        Map<String, Object> body = Map.of(
                "model", model,
                "temperature", 0.1,
                "response_format", Map.of("type", "json_object"),
                "reasoning_effort", "low",
                "messages", List.of(
                        Map.of("role", "system", "content", SYSTEM_PROMPT),
                        Map.of("role", "user", "content", "<client_request>\n" + rawRequest + "\n</client_request>")
                )
        );

        String responseStr = restClient.post()
                .uri(apiUrl)
                .header("Authorization", "Bearer " + apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(String.class);

        JsonNode root = objectMapper.readTree(responseStr);
        String content = root.path("choices").get(0).path("message").path("content").asText();

        // UPDATED PART 2: Strip any <think>...</think> reasoning tags or markdown fences before parsing JSON
        content = content.replaceAll("(?s)<think>.*?</think>", "")
                .replaceAll("^```json\\s*", "")
                .replaceAll("```\\s*$", "")
                .trim();

        JsonNode parsed = objectMapper.readTree(content);
        String engagementType = parsed.path("engagementType").asText("GREENFIELD_BUILD");

        List<AuditItem> rawItems = new ArrayList<>();
        for (JsonNode n : parsed.path("auditItems")) {
            List<String> chips = new ArrayList<>();
            n.path("fallbackChips").forEach(c -> chips.add(c.asText()));
            rawItems.add(new AuditItem(
                    UUID.randomUUID().toString().substring(0, 8),
                    n.path("status").asText("MISSING"),
                    n.path("layer").asText("FRONTEND"),
                    n.path("statement").asText(),
                    n.path("exactQuote").isNull() ? null : n.path("exactQuote").asText(),
                    -1, -1,
                    n.path("riskReason").asText(""),
                    chips
            ));
        }

        List<AuditItem> verifiedItems = quoteVerifier.verifyAndSanitize(rawRequest, rawItems);

        List<ClientQuestion> questions = new ArrayList<>();
        int idx = 1;
        for (JsonNode q : parsed.path("questions")) {
            List<String> qChips = new ArrayList<>();
            q.path("quickChips").forEach(c -> qChips.add(c.asText()));
            questions.add(new ClientQuestion(
                    "q-" + idx,
                    q.path("priority").asInt(idx++),
                    q.path("category").asText("Scope"),
                    q.path("questionText").asText(),
                    qChips,
                    "",
                    false
            ));
        }

        return assembleBriefResponse(rawRequest, sessionToken, engagementType, verifiedItems, questions);
    }

    private BriefResponse assembleBriefResponse(String rawRequest, String sessionToken,
                                                String engagementType, List<AuditItem> items,
                                                List<ClientQuestion> questions) {
        long confirmedCount = items.stream().filter(i -> "CONFIRMED".equals(i.status())).count();
        long unclearCount = items.stream().filter(i -> "UNCLEAR".equals(i.status())).count();
        long missingCount = items.stream().filter(i -> "MISSING".equals(i.status())).count();

        int total = Math.max(1, (int) (confirmedCount + unclearCount + missingCount));
        int score = (int) Math.min(100, Math.round(((confirmedCount * 1.0 + unclearCount * 0.4) / total) * 100));
        String riskLevel = score >= 70 ? "Low Risk — Ready to Quote"
                : score >= 40 ? "Moderate Risk — Clarify Key Gaps"
                : "High Scope Risk — Discovery Required";

        List<BriefField> fields = new ArrayList<>();
        List<ChecklistItem> checklist = new ArrayList<>();
        int cIdx = 1;

        for (AuditItem item : items) {
            if ("CONFIRMED".equals(item.status())) {
                fields.add(new BriefField(item.id(), item.layer() + " Requirement", item.statement(), "CONFIRMED", item.exactQuote()));
                checklist.add(new ChecklistItem("chk-" + cIdx++, item.statement(), "Confirmed", false));
            } else if ("UNCLEAR".equals(item.status())) {
                fields.add(new BriefField(item.id(), item.layer() + " (Needs Clarity)", "To be confirmed — Ambiguous wording: \"" + item.exactQuote() + "\"", "TBC", item.exactQuote()));
                checklist.add(new ChecklistItem("chk-" + cIdx++, "Clarify & implement: " + item.statement(), "To be confirmed", false));
            } else {
                fields.add(new BriefField(item.id(), item.layer() + " Decision", "To be confirmed — " + item.statement(), "TBC", null));
                checklist.add(new ChecklistItem("chk-" + cIdx++, item.statement(), "To be confirmed", false));
            }
        }

        return new BriefResponse(sessionToken, engagementType, score, riskLevel, rawRequest, items, fields, checklist, questions);
    }

    private BriefResponse buildDeterministicFallback(String rawRequest, String sessionToken) {
        List<AuditItem> raw = new ArrayList<>();
        String lower = rawRequest.toLowerCase();
        if (lower.contains("website") || lower.contains("site") || lower.contains("app")) {
            String word = lower.contains("website") ? "website" : (lower.contains("site") ? "site" : "app");
            raw.add(new AuditItem("1", "CONFIRMED", "FRONTEND", "Deliverable identified: " + word, word, -1, -1, "", List.of()));
        }
        for (String vague : List.of("modern", "quickly", "simple", "asap", "clean", "fast")) {
            if (lower.contains(vague)) {
                raw.add(new AuditItem(UUID.randomUUID().toString().substring(0, 6), "UNCLEAR", "TIMELINE",
                        "Subjective/unquantified term '" + vague + "' requires concrete definition",
                        vague, -1, -1, "Ambiguous scope or timeline expectation", List.of()));
            }
        }
        raw.add(new AuditItem("m1", "MISSING", "FRONTEND", "Exact page count, screens, and core features", null, -1, -1, "Core scope unstated", List.of("1-Page Landing", "3-5 Pages", "Custom Web App")));
        raw.add(new AuditItem("m2", "MISSING", "ASSETS_ACCESS", "Ownership of written copy, images, or existing code access", null, -1, -1, "Missing assets stall delivery", List.of("Client provides assets", "Builder creates assets")));
        raw.add(new AuditItem("m3", "MISSING", "TIMELINE", "Specific target launch date and definition of done", null, -1, -1, "No firm deadline agreed", List.of("1-2 Weeks", "3-4 Weeks")));

        List<AuditItem> verified = quoteVerifier.verifyAndSanitize(rawRequest, raw);
        List<ClientQuestion> questions = List.of(
                new ClientQuestion("q-1", 1, "Scope", "What exact pages or core features must be included in this release?", List.of("1-Page Landing", "3-5 Pages", "Feature Update"), "", false),
                new ClientQuestion("q-2", 2, "Ownership", "Will you provide the written text, images, or existing repository access?", List.of("Client provides", "Builder creates"), "", false),
                new ClientQuestion("q-3", 3, "Timeline", "What specific launch date or deadline are you targeting?", List.of("Within 1 week", "2-4 weeks"), "", false)
        );
        return assembleBriefResponse(rawRequest, sessionToken, "GREENFIELD_BUILD", verified, questions);
    }
}
package com.example.briefReady.contorller;

import com.example.briefReady.dto.BriefDtos.*;
import com.example.briefReady.service.GrokExtractionService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@RestController
@RequestMapping("/api/v1")
public class BriefAuditController {

    private final GrokExtractionService grokService;
    private final Map<String, BriefResponse> sessionStore = new ConcurrentHashMap<>();

    public BriefAuditController(GrokExtractionService grokService) {
        this.grokService = grokService;
    }

    @PostMapping("/briefs/analyze")
    public ResponseEntity<BriefResponse> analyze(@Valid @RequestBody AnalyzeRequest request) {
        String token = UUID.randomUUID().toString().substring(0, 10);
        BriefResponse response = grokService.analyzeRequest(request.rawRequest().trim(), token);
        sessionStore.put(token, response);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/reply/{token}")
    public ResponseEntity<BriefResponse> getSession(@PathVariable String token) {
        BriefResponse session = sessionStore.get(token);
        return session != null ? ResponseEntity.ok(session) : ResponseEntity.notFound().build();
    }

    @PostMapping("/reply/{token}")
    public ResponseEntity<BriefResponse> submitClientReply(
            @PathVariable String token,
            @RequestBody ClientReplySubmission submission) {
        BriefResponse existing = sessionStore.get(token);
        if (existing == null) {
            return ResponseEntity.notFound().build();
        }

        List<ClientQuestion> updatedQuestions = new ArrayList<>();
        List<BriefField> updatedFields = new ArrayList<>(existing.briefFields());

        for (ClientQuestion q : existing.questions()) {
            boolean adviceRequested = submission.needsAdvice() != null
                    && Boolean.TRUE.equals(submission.needsAdvice().get(q.id()));
            String answer = submission.answers() != null
                    ? submission.answers().getOrDefault(q.id(), "").trim() : "";

            updatedQuestions.add(new ClientQuestion(
                    q.id(), q.priority(), q.category(), q.questionText(),
                    q.quickChips(), answer, adviceRequested
            ));

            if (!answer.isEmpty()) {
                updatedFields.add(new BriefField(
                        "reply-" + q.id(), q.category() + " (Client Reply)",
                        answer, "CONFIRMED", answer
                ));
            } else if (adviceRequested) {
                updatedFields.add(new BriefField(
                        "advice-" + q.id(), q.category() + " (Advice Requested)",
                        "To be confirmed — Client requested builder recommendation",
                        "PROPOSED", null
                ));
            }
        }

        int newScore = Math.min(100, existing.readinessScore() + (updatedFields.size() - existing.briefFields().size()) * 15);
        BriefResponse updated = new BriefResponse(
                existing.sessionToken(), existing.engagementType(), newScore,
                newScore >= 70 ? "Low Risk — Ready to Quote" : "Updated with Client Input",
                existing.originalRequest(), existing.auditItems(), updatedFields,
                existing.checklist(), updatedQuestions
        );
        sessionStore.put(token, updated);
        return ResponseEntity.ok(updated);
    }

    @GetMapping("/samples")
    public List<Map<String, String>> samples() {
        return List.of(
                Map.of("title", "1-Line Website Ping", "text", "Build a modern website quickly."),
                Map.of("title", "Existing Backend Feature", "text", "Hey, update our existing app so when a Stripe subscription payment fails, it updates the user status in our database and sends a warning email ASAP."),
                Map.of("title", "Dashboard UI Revamp", "text", "Our dashboard looks dated and lags on mobile. We want a cleaner UI revamp before our investor demo next month.")
        );
    }
}

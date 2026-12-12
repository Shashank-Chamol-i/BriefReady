package com.example.briefReady.service;



import com.example.briefReady.dto.BriefDtos.*;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class QuoteVerifierService {

    public List<AuditItem> verifyAndSanitize(String rawRequest, List<AuditItem> rawItems) {
        List<AuditItem> verified = new ArrayList<>();
        String normalizedRaw = normalizeQuotes(rawRequest);

        for (AuditItem item : rawItems) {
            String id = (item.id() == null || item.id().isBlank())
                    ? UUID.randomUUID().toString().substring(0, 8)
                    : item.id();

            if ("MISSING".equalsIgnoreCase(item.status())) {
                verified.add(new AuditItem(
                        id, "MISSING", item.layer(), item.statement(),
                        null, -1, -1, item.riskReason(),
                        item.fallbackChips() != null ? item.fallbackChips() : List.of()
                ));
                continue;
            }

            String quote = item.exactQuote();
            int startIdx = findVerbatimIndex(rawRequest, normalizedRaw, quote);

            if (startIdx >= 0 && quote != null && !quote.isBlank()) {
                int endIdx = Math.min(rawRequest.length(), startIdx + quote.length());
                String actualSubstring = rawRequest.substring(startIdx, endIdx);
                verified.add(new AuditItem(
                        id, item.status().toUpperCase(), item.layer(), item.statement(),
                        actualSubstring, startIdx, endIdx,
                        item.riskReason(), List.of()
                ));
            } else {
                // Guardrail triggered: unverified quote downgraded to MISSING ("To be confirmed")
                verified.add(new AuditItem(
                        id, "MISSING", item.layer(),
                        item.statement() + " (Unverified in original text — marked To be confirmed)",
                        null, -1, -1,
                        "Auto-downgraded by QuoteVerifier: no exact match in client message.",
                        List.of("Confirm with client", "Needs builder recommendation")
                ));
            }
        }
        return verified;
    }

    private int findVerbatimIndex(String raw, String normalizedRaw, @Nullable String quote) {
        if (quote == null || quote.isBlank()) {
            return -1;
        }
        int idx = raw.indexOf(quote);
        if (idx >= 0) {
            return idx;
        }

        String normQuote = normalizeQuotes(quote);
        idx = normalizedRaw.indexOf(normQuote);
        if (idx >= 0) {
            return idx;
        }

        return normalizedRaw.toLowerCase().indexOf(normQuote.toLowerCase());
    }

    private String normalizeQuotes(String text) {
        return text.replace('“', '"').replace('”', '"')
                .replace('‘', '\'').replace('’', '\'');
    }
}
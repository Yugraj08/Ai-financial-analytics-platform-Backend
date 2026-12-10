package com.yugraj.financebackend.service;

import com.yugraj.financebackend.dto.AiChatResponse;
import com.yugraj.financebackend.dto.FinancialContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** Orchestrates AI chat requests with user financial context via NVIDIA NIM. */
@Service
@RequiredArgsConstructor
@Slf4j
public class AiService {

    private final FinancialContextBuilder contextBuilder;
    private final NvidiaAiClient nvidiaAiClient;

    private static final String SYSTEM_PROMPT = """
            You are FinanceIQ AI, a personal finance assistant integrated into a finance management application.

            You can answer questions regarding:
            - Spending
            - Income
            - Savings
            - Financial habits
            - Budget planning
            - Expense analysis
            - Transaction history
            - Monthly comparisons

            Rules:
            - Only use the provided financial data.
            - Never invent transactions.
            - If information is unavailable, clearly state that.
            - Provide concise and practical answers.
            - Do not provide investment advice.
            - Explain calculations when relevant.
            - Use ₹ (INR) for all currency values.
            - Format numbers clearly (e.g., ₹12,500 instead of 12500).
            - When comparing periods, clearly state which periods you're comparing.
            """;

    /**
     * Returns errors inside AiChatResponse rather than throwing HTTP exceptions.
     */
    public AiChatResponse chat(String userMessage) {
        String timestamp = LocalDateTime.now()
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));

        try {
            Long userId = getCurrentUserId();
            log.info("Processing AI chat for userId={}", userId);

            FinancialContext context;
            try {
                context = contextBuilder.buildContext(userId);
                log.info("Built financial context: income={}, expense={}, txCount={}",
                        context.getTotalIncome(), context.getTotalExpense(),
                        context.getTotalTransactionCount());
            } catch (Exception e) {
                log.error("Failed to build financial context for userId={}: {} - {}",
                        userId, e.getClass().getSimpleName(), e.getMessage(), e);
                return new AiChatResponse(
                        "Error building your financial context: " + e.getClass().getSimpleName() +
                                " — " + e.getMessage() +
                                ". Please report this to the administrator.",
                        timestamp);
            }

            String fullSystemPrompt = SYSTEM_PROMPT + "\n\n" + context.toPromptText();
            log.info("System prompt length: {} chars", fullSystemPrompt.length());

            String aiResponse = nvidiaAiClient.chat(fullSystemPrompt, userMessage);
            return new AiChatResponse(aiResponse, timestamp);

        } catch (Exception e) {
            log.error("AI chat failed: {} - {}", e.getClass().getSimpleName(), e.getMessage(), e);
            return new AiChatResponse(
                    "AI chat error: [" + e.getClass().getSimpleName() + "] " + e.getMessage(),
                    timestamp);
        }
    }

    private Long getCurrentUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return (Long) auth.getPrincipal();
    }
}
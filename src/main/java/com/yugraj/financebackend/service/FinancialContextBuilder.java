package com.yugraj.financebackend.service;

import com.yugraj.financebackend.dto.*;
import com.yugraj.financebackend.model.Record;
import com.yugraj.financebackend.model.User;
import com.yugraj.financebackend.repository.RecordRepository;
import com.yugraj.financebackend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.*;

/** Builds a summarized financial snapshot injected into the AI system prompt. */
@Component
@RequiredArgsConstructor
@Slf4j
public class FinancialContextBuilder {

    private final RecordRepository recordRepository;
    private final UserRepository userRepository;

    public FinancialContext buildContext(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new RuntimeException("User not found"));

        Double totalIncome = recordRepository.getTotalIncome(userId);
        Double totalExpense = recordRepository.getTotalExpense(userId);
        totalIncome = (totalIncome != null) ? totalIncome : 0.0;
        totalExpense = (totalExpense != null) ? totalExpense : 0.0;
        Double balance = totalIncome - totalExpense;

        List<Record> recentRecords = recordRepository.findByUserIdOrderByDateDesc(
                userId, PageRequest.of(0, 20)
        );

        Map<String, Double> expenseByCat = new LinkedHashMap<>();
        Map<String, Double> incomeByCat = new LinkedHashMap<>();

        List<Record> allUserRecords = recordRepository.findByUserIdOrderByDateDesc(
                userId, PageRequest.of(0, 1000)
        );

        for (Record r : allUserRecords) {
            if (r.getType() == null || r.getAmount() == null) {
                continue;
            }
            String cat = r.getCategory() != null ? r.getCategory() : "Other";
            if ("EXPENSE".equals(r.getType().name())) {
                expenseByCat.merge(cat, r.getAmount(), Double::sum);
            } else {
                incomeByCat.merge(cat, r.getAmount(), Double::sum);
            }
        }

        List<CategorySummaryDTO> topExpense = expenseByCat.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .limit(10)
                .map(e -> new CategorySummaryDTO(e.getKey(), e.getValue()))
                .toList();

        List<CategorySummaryDTO> topIncome = incomeByCat.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .limit(10)
                .map(e -> new CategorySummaryDTO(e.getKey(), e.getValue()))
                .toList();

        List<RecentTransactionDTO> recentTxDTOs = recentRecords.stream()
                .map(r -> new RecentTransactionDTO(
                        r.getCategory(),
                        r.getAmount(),
                        r.getType() != null ? r.getType().name() : "UNKNOWN",
                        r.getDate() != null ? r.getDate().toString() : "",
                        r.getNote()
                ))
                .toList();

        LocalDate now = LocalDate.now();
        return FinancialContext.builder()
                .userName(user.getName() != null ? user.getName() : user.getEmail())
                .role(user.getRole().name())
                .totalIncome(totalIncome)
                .totalExpense(totalExpense)
                .balance(balance)
                .topExpenseCategories(topExpense)
                .topIncomeCategories(topIncome)
                .recentTransactions(recentTxDTOs)
                .currentMonth(now.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH))
                .currentYear(String.valueOf(now.getYear()))
                .totalTransactionCount(allUserRecords.size())
                .build();
    }
}

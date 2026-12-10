package com.yugraj.financebackend.service;

import com.yugraj.financebackend.dto.FinancialContext;
import com.yugraj.financebackend.model.Record;
import com.yugraj.financebackend.model.RecordType;
import com.yugraj.financebackend.model.Role;
import com.yugraj.financebackend.model.User;
import com.yugraj.financebackend.repository.RecordRepository;
import com.yugraj.financebackend.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FinancialContextBuilderTest {

    @Mock
    private RecordRepository recordRepository;

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private FinancialContextBuilder builder;

    @Test
    void buildContextSkipsRecordsWithNullAmountOrTypeWithoutThrowing() {
        User user = User.builder()
                .id(1L)
                .name("Yugraj")
                .email("yugraj@example.com")
                .role(Role.ANALYST)
                .build();

        Record validExpense = Record.builder()
                .amount(500.0)
                .type(RecordType.EXPENSE)
                .category("Food")
                .date(LocalDate.of(2026, 12, 1))
                .note("Lunch")
                .build();

        Record corruptRecord = Record.builder()
                .amount(null)
                .type(null)
                .category("Misc")
                .build();

        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(recordRepository.getTotalIncome(1L)).thenReturn(2000.0);
        when(recordRepository.getTotalExpense(1L)).thenReturn(500.0);
        when(recordRepository.findByUserIdOrderByDateDesc(eq(1L), any(Pageable.class)))
                .thenReturn(List.of(validExpense, corruptRecord));

        FinancialContext ctx = builder.buildContext(1L);

        assertEquals(2000.0, ctx.getTotalIncome());
        assertEquals(500.0, ctx.getTotalExpense());
        assertEquals(1500.0, ctx.getBalance());
        assertEquals(1, ctx.getTopExpenseCategories().size());
        assertEquals("Food", ctx.getTopExpenseCategories().get(0).getCategory());
    }
}

package com.shopstack.service;

import com.shopstack.repository.RefundRepository;
import com.shopstack.utils.PaymentStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The refund sweep must isolate one failing refund from the rest of the batch.
 */
@ExtendWith(MockitoExtension.class)
class RefundReconciliationSchedulerTest {

    @Mock
    private RefundRepository refundRepository;

    @Mock
    private RefundReconciliationService reconciliationService;

    private RefundReconciliationScheduler scheduler;

    @BeforeEach
    void setUp() {
        scheduler = new RefundReconciliationScheduler(refundRepository, reconciliationService, 10);
    }

    @Test
    void reconcilesEveryDueRefund() {
        when(refundRepository.findDueIds(eq(PaymentStatus.PENDING), any(), any()))
                .thenReturn(List.of(1L, 2L));

        scheduler.reconcile();

        verify(reconciliationService).reconcile(1L);
        verify(reconciliationService).reconcile(2L);
    }

    @Test
    void aFailureDoesNotStopTheBatch() {
        when(refundRepository.findDueIds(eq(PaymentStatus.PENDING), any(), any()))
                .thenReturn(List.of(1L, 2L));
        org.mockito.Mockito.doThrow(new IllegalStateException("database"))
                .when(reconciliationService).reconcile(1L);

        scheduler.reconcile();

        verify(reconciliationService).reconcile(2L);
    }
}

package com.shopstack.service.impl;

import com.shopstack.kafka.events.NotificationRequestedEvent;
import com.shopstack.model.Notification;
import com.shopstack.model.NotificationContent;
import com.shopstack.repository.NotificationRepository;
import com.shopstack.service.NotificationSender;
import com.shopstack.service.NotificationSenderFactory;
import com.shopstack.service.NotificationTemplate;
import com.shopstack.utils.ContactType;
import com.shopstack.utils.NotificationStatus;
import com.shopstack.utils.NotificationType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.retry.backoff.NoBackOffPolicy;
import org.springframework.retry.policy.SimpleRetryPolicy;
import org.springframework.retry.support.RetryTemplate;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Test class for NotificationServiceImpl.
 */
@ExtendWith(MockitoExtension.class)
class NotificationServiceImplTest {

    @Mock
    private NotificationRepository notificationRepository;

    @Mock
    private NotificationSenderFactory senderFactory;

    @Mock
    private Map<NotificationType, NotificationTemplate> templates;

    @Mock
    private NotificationSender notificationSender;

    @Mock
    private NotificationTemplate notificationTemplate;

    private NotificationServiceImpl notificationService;

    private NotificationRequestedEvent testEvent;
    private Map<String, Object> payload;

    @BeforeEach
    void setUp() {
        RetryTemplate retryTemplate = new RetryTemplate();
        retryTemplate.setRetryPolicy(new SimpleRetryPolicy(3));
        retryTemplate.setBackOffPolicy(new NoBackOffPolicy());
        notificationService = new NotificationServiceImpl(
                notificationRepository, senderFactory, templates, retryTemplate);

        payload = new HashMap<>();
        payload.put("amount", 100.0);
        payload.put("orderId", 1);
        payload.put("paymentId", 123);

        testEvent = new NotificationRequestedEvent(
                "result-1",
                NotificationType.PAYMENT_SUCCESS,
                ContactType.EMAIL,
                "test@example.com",
                payload
        );
    }

    @Test
    void testSendNotificationSuccess() {
        NotificationContent content = new NotificationContent(
                "Payment Successful",
                "Your payment was successful"
        );

        when(templates.get(NotificationType.PAYMENT_SUCCESS)).thenReturn(notificationTemplate);
        when(notificationTemplate.build(payload)).thenReturn(content);
        when(senderFactory.getSender("EMAIL")).thenReturn(notificationSender);
        when(notificationRepository.save(any(Notification.class))).thenAnswer(i -> i.getArguments()[0]);

        notificationService.sendNotification(testEvent);

        ArgumentCaptor<Notification> notificationCaptor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository, atLeast(1)).save(notificationCaptor.capture());
        verify(notificationSender).send("test@example.com", content);

        Notification savedNotification = notificationCaptor.getValue();
        assertNotNull(savedNotification);
        assertEquals("result-1", savedNotification.getEventId());
        assertEquals(NotificationType.PAYMENT_SUCCESS, savedNotification.getNotificationType());
        assertEquals("test@example.com", savedNotification.getContact());
        assertEquals(ContactType.EMAIL, savedNotification.getContactType());
        assertEquals(NotificationStatus.SENT, savedNotification.getStatus());
    }

    @Test
    void testSendNotificationRetriesUntilSmtpAcceptsTheEmail() {
        NotificationContent content = new NotificationContent("Subject", "Body");
        when(templates.get(NotificationType.PAYMENT_SUCCESS)).thenReturn(notificationTemplate);
        when(notificationTemplate.build(payload)).thenReturn(content);
        when(senderFactory.getSender("EMAIL")).thenReturn(notificationSender);
        when(notificationRepository.save(any(Notification.class))).thenAnswer(i -> i.getArguments()[0]);
        doThrow(new IllegalStateException("smtp down"))
                .doThrow(new IllegalStateException("smtp still down"))
                .doNothing()
                .when(notificationSender).send("test@example.com", content);

        notificationService.sendNotification(testEvent);

        verify(notificationSender, times(3)).send("test@example.com", content);
        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository, atLeast(1)).save(captor.capture());
        assertEquals(NotificationStatus.SENT, captor.getValue().getStatus());
        assertEquals(3, captor.getValue().getRetryCount());
    }

    @Test
    void testSendNotificationMarksFailedAndPropagatesWhenSmtpKeepsFailing() {
        NotificationContent content = new NotificationContent("Subject", "Body");
        when(templates.get(NotificationType.PAYMENT_SUCCESS)).thenReturn(notificationTemplate);
        when(notificationTemplate.build(payload)).thenReturn(content);
        when(senderFactory.getSender("EMAIL")).thenReturn(notificationSender);
        when(notificationRepository.save(any(Notification.class))).thenAnswer(i -> i.getArguments()[0]);
        doThrow(new IllegalStateException("smtp down"))
                .when(notificationSender).send(anyString(), any(NotificationContent.class));

        assertThrows(NotificationServiceImpl.NotificationDeliveryException.class,
                () -> notificationService.sendNotification(testEvent));

        verify(notificationSender, times(3)).send("test@example.com", content);
        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository, atLeast(1)).save(captor.capture());
        assertEquals(NotificationStatus.FAILED, captor.getValue().getStatus());
        assertNotNull(captor.getValue().getLastError());
        assertEquals(3, captor.getValue().getRetryCount());
    }

    @Test
    void testAlreadySentEventIsDeduplicated() {
        Notification sent = Notification.builder()
                .eventId("result-1")
                .status(NotificationStatus.SENT)
                .contact("test@example.com")
                .contactType(ContactType.EMAIL)
                .notificationType(NotificationType.PAYMENT_SUCCESS)
                .payload("{}")
                .build();
        when(notificationRepository.findFirstByEventId("result-1")).thenReturn(Optional.of(sent));

        notificationService.sendNotification(testEvent);

        verifyNoInteractions(senderFactory, notificationSender);
        verify(notificationRepository, never()).save(any(Notification.class));
    }

    @Test
    void testFailedEventIsRetriedOnTheSameRow() {
        Notification failed = Notification.builder()
                .eventId("result-1")
                .status(NotificationStatus.FAILED)
                .contact("test@example.com")
                .contactType(ContactType.EMAIL)
                .notificationType(NotificationType.PAYMENT_SUCCESS)
                .payload("{}")
                .build();
        NotificationContent content = new NotificationContent("Subject", "Body");
        when(notificationRepository.findFirstByEventId("result-1")).thenReturn(Optional.of(failed));
        when(templates.get(NotificationType.PAYMENT_SUCCESS)).thenReturn(notificationTemplate);
        when(notificationTemplate.build(payload)).thenReturn(content);
        when(senderFactory.getSender("EMAIL")).thenReturn(notificationSender);
        when(notificationRepository.save(any(Notification.class))).thenAnswer(i -> i.getArguments()[0]);

        notificationService.sendNotification(testEvent);

        verify(notificationSender).send("test@example.com", content);
        assertEquals(NotificationStatus.SENT, failed.getStatus());
        assertEquals(1, failed.getRetryCount());
    }

    @Test
    void testSendNotificationTemplateNotFound() {
        when(templates.get(NotificationType.PAYMENT_SUCCESS)).thenReturn(null);
        when(notificationRepository.save(any(Notification.class))).thenAnswer(i -> i.getArguments()[0]);

        assertThrows(NotificationServiceImpl.NotificationDeliveryException.class,
                () -> notificationService.sendNotification(testEvent));

        verify(notificationRepository, atLeast(1)).save(any(Notification.class));
    }

    @Test
    void testSendNotificationWithDifferentContactType() {
        NotificationRequestedEvent smsEvent = new NotificationRequestedEvent(
                "result-sms",
                NotificationType.USER_REGISTERED,
                ContactType.SMS,
                "+574567890",
                payload
        );

        NotificationContent content = new NotificationContent(
                "Welcome",
                "Welcome to our platform"
        );

        when(templates.get(NotificationType.USER_REGISTERED)).thenReturn(notificationTemplate);
        when(notificationTemplate.build(payload)).thenReturn(content);
        when(senderFactory.getSender("SMS")).thenReturn(notificationSender);
        when(notificationRepository.save(any(Notification.class))).thenAnswer(i -> i.getArguments()[0]);

        notificationService.sendNotification(smsEvent);

        ArgumentCaptor<Notification> notificationCaptor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository, atLeast(1)).save(notificationCaptor.capture());
        verify(notificationSender).send("+574567890", content);

        Notification savedNotification = notificationCaptor.getValue();
        assertEquals(ContactType.SMS, savedNotification.getContactType());
        assertEquals("+574567890", savedNotification.getContact());
    }
}

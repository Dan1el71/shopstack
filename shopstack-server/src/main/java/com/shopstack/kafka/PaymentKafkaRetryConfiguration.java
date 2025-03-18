package com.shopstack.kafka;

import org.apache.kafka.common.TopicPartition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

/**
 * Bounded retries for payment result events. A poison record is published to
 * {@code payment.result.DLT} instead of blocking the consumer forever.
 */
@Configuration
public class PaymentKafkaRetryConfiguration {

    /**
     * Three retries with one second between attempts, then the DLT.
     *
     * @param kafkaTemplate producer used for the dead-letter record.
     * @return error handler for the payment result listener.
     */
    @Bean
    public DefaultErrorHandler paymentKafkaErrorHandler(KafkaTemplate<?, ?> kafkaTemplate) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(
                kafkaTemplate,
                (record, exception) -> new TopicPartition(record.topic() + ".DLT", -1));
        DefaultErrorHandler handler = new DefaultErrorHandler(
                recoverer, new FixedBackOff(1_000L, 3L));
        handler.setCommitRecovered(true);
        return handler;
    }
}

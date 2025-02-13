package com.shopstack.kafka;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

/**
 * Bounds redeliveries of a notification event. After three attempts the record
 * is logged and skipped instead of blocking the partition forever.
 */
@Configuration
@Slf4j
public class NotificationKafkaRetryConfiguration {

    @Bean
    public DefaultErrorHandler notificationKafkaErrorHandler() {
        return new DefaultErrorHandler((record, exception) ->
                log.error("Notification event {} exhausted retries",
                        record.value(), exception),
                new FixedBackOff(1_000L, 3L));
    }
}

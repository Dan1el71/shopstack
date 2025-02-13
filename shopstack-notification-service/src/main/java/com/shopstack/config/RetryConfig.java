package com.shopstack.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.retry.RetryCallback;
import org.springframework.retry.RetryContext;
import org.springframework.retry.RetryListener;
import org.springframework.retry.backoff.ExponentialBackOffPolicy;
import org.springframework.retry.policy.SimpleRetryPolicy;
import org.springframework.retry.support.RetryTemplate;

/**
 * Configuration for Spring Retry.
 */
@Configuration
@Slf4j
public class RetryConfig {

    /**
     * Retry template used explicitly by the notification service. A private
     * {@code @Retryable} method never worked: Spring's proxy does not intercept
     * self-invocations, so this template is the actual retry boundary.
     *
     * @return template with three attempts and exponential backoff.
     */
    @Bean
    public RetryTemplate notificationRetryTemplate() {
        RetryTemplate template = new RetryTemplate();
        template.setRetryPolicy(new SimpleRetryPolicy(3));
        ExponentialBackOffPolicy backOffPolicy = new ExponentialBackOffPolicy();
        backOffPolicy.setInitialInterval(1000);
        backOffPolicy.setMultiplier(2);
        backOffPolicy.setMaxInterval(4000);
        template.setBackOffPolicy(backOffPolicy);
        template.registerListener(retryListener());
        return template;
    }

    /**
     * Creates a retry listener to log retry attempts.
     *
     * @return the retry listener
     */
    @Bean
    public RetryListener retryListener() {
        return new RetryListener() {
            @Override
            public <T, E extends Throwable> boolean open(RetryContext context, RetryCallback<T, E> callback) {
                return true;
            }

            @Override
            public <T, E extends Throwable> void close(RetryContext context, RetryCallback<T, E> callback, Throwable throwable) {
                // No action needed on close
            }

            @Override
            public <T, E extends Throwable> void onError(RetryContext context, RetryCallback<T, E> callback, Throwable throwable) {
                log.warn("Retry attempt {} failed: {}", context.getRetryCount(), throwable.getMessage());
            }
        };
    }
}

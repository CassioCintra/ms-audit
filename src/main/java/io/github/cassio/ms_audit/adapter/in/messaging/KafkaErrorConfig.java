package io.github.cassio.ms_audit.adapter.in.messaging;

import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.TopicPartition;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.listener.RetryListener;
import org.springframework.transaction.TransactionException;
import org.springframework.util.backoff.ExponentialBackOff;

import java.time.Duration;

@Slf4j
@Configuration
public class KafkaErrorConfig {

    private static final int PARTITION_CHOSEN_BY_PRODUCER = -1;

    @Bean
    public CommonErrorHandler kafkaErrorHandler(
            KafkaOperations<?, ?> kafka,
            @Value("${audit.kafka.dead-letter-suffix}") String deadLetterSuffix,
            @Value("${audit.kafka.retry.initial-interval}") Duration initialInterval,
            @Value("${audit.kafka.retry.max-interval}") Duration maxInterval,
            @Value("${audit.kafka.retry.max-attempts}") long maxAttempts) {
        var deadLetters = new DeadLetterPublishingRecoverer(kafka,
                (event, ex) -> new TopicPartition(event.topic() + deadLetterSuffix, PARTITION_CHOSEN_BY_PRODUCER));

        var untilTheDatabaseReturns = exponential(initialInterval, maxInterval);
        var limited = exponential(initialInterval, maxInterval);
        limited.setMaxAttempts(maxAttempts);

        var errorHandler = new DefaultErrorHandler(deadLetters, limited);
        errorHandler.setBackOffFunction((event, ex) -> isDatabaseUnavailable(ex) ? untilTheDatabaseReturns : limited);
        errorHandler.addNotRetryableExceptions(DataIntegrityViolationException.class);
        errorHandler.setRetryListeners(new LoggingRetryListener());
        return errorHandler;
    }

    private static ExponentialBackOff exponential(Duration initialInterval, Duration maxInterval) {
        var backOff = new ExponentialBackOff(initialInterval.toMillis(), 2);
        backOff.setMaxInterval(maxInterval.toMillis());
        return backOff;
    }

    private static boolean isDatabaseUnavailable(Throwable failure) {
        for (var cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof TransactionException
                    || cause instanceof TransientDataAccessException
                    || cause instanceof DataAccessResourceFailureException) return true;
        }
        return false;
    }

    private static class LoggingRetryListener implements RetryListener {

        @Override
        public void failedDelivery(ConsumerRecord<?, ?> event, Exception ex, int attempt) {
            log.warn("Event not recorded [topic={}, partition={}, offset={}, attempt={}, error={}]",
                    event.topic(), event.partition(), event.offset(), attempt, rootMessage(ex));
        }

        @Override
        public void recovered(ConsumerRecord<?, ?> event, Exception ex) {
            log.error("Event sent to the dead letter topic [topic={}, partition={}, offset={}, error={}]",
                    event.topic(), event.partition(), event.offset(), rootMessage(ex));
        }

        @Override
        public void recoveryFailed(ConsumerRecord<?, ?> event, Exception original, Exception failure) {
            log.error("Dead letter topic unavailable, will retry [topic={}, partition={}, offset={}, error={}]",
                    event.topic(), event.partition(), event.offset(), rootMessage(failure));
        }

        private static String rootMessage(Throwable failure) {
            var cause = failure;
            while (cause.getCause() != null) cause = cause.getCause();
            return cause.getMessage();
        }
    }
}

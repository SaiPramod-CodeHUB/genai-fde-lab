package com.saipramod.day10;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.boot.autoconfigure.kafka.ConcurrentKafkaListenerContainerFactoryConfigurer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.ContainerProperties;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

/**
 * Kafka wiring. Why this shape, and what the alternative is:
 *
 * <ul>
 *   <li><b>One partition</b> for {@code payments-dedupe}: the lab needs a
 *       deterministic read order so the crash point is predictable. In
 *       production you would partition by key for scale and accept that
 *       order is per-partition only (Day 8).</li>
 *   <li><b>MANUAL_IMMEDIATE ack</b>: the offset commits the moment
 *       {@code acknowledge()} is called, not at the next poll. Without it,
 *       the "crash before commit" in Proof A would not be reproducible —
 *       the offset might already have been committed by the time of the
 *       crash.</li>
 *   <li><b>DefaultErrorHandler + DeadLetterPublishingRecoverer</b>: 2 retries
 *       at 1 s, then the failed record is published to
 *       {@code payments-dedupe-dlt} and the offset is committed past it.
 *       The alternative — retrying forever in place — is the Day 9 poison
 *       stall, now in code.</li>
 * </ul>
 */
@Configuration
public class DedupeConfig {

    /**
     * Plain ObjectMapper. Boot's JacksonAutoConfiguration only creates one
     * when spring-web is on the classpath (its builder lives there); this
     * app has no web layer, so the bean is declared explicitly.
     */
    @Bean
    public ObjectMapper objectMapper() {
        return new ObjectMapper();
    }

    @Bean
    public NewTopic paymentsTopic() {
        return new NewTopic("payments-dedupe", 1, (short) 1);
    }

    @Bean
    public NewTopic paymentsDlt() {
        return new NewTopic("payments-dedupe-dlt", 1, (short) 1);
    }

    @Bean
    public ConcurrentKafkaListenerContainerFactory<Object, Object> kafkaListenerContainerFactory(
            ConcurrentKafkaListenerContainerFactoryConfigurer configurer,
            ConsumerFactory<Object, Object> consumerFactory,
            KafkaTemplate<String, String> kafkaTemplate) {
        ConcurrentKafkaListenerContainerFactory<Object, Object> factory =
                new ConcurrentKafkaListenerContainerFactory<>();
        configurer.configure(factory, consumerFactory);
        factory.getContainerProperties().setAckMode(ContainerProperties.AckMode.MANUAL_IMMEDIATE);
        factory.setCommonErrorHandler(new DefaultErrorHandler(
                new DeadLetterPublishingRecoverer(kafkaTemplate),
                new FixedBackOff(1000L, 2L)));
        return factory;
    }
}

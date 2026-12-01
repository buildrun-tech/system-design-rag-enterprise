package tech.buildrun.notebooklm.config;

import io.awspring.cloud.autoconfigure.core.AwsClientBuilderConfigurer;
import io.awspring.cloud.autoconfigure.core.AwsConnectionDetails;
import io.awspring.cloud.autoconfigure.sqs.SqsAsyncClientCustomizer;
import io.awspring.cloud.autoconfigure.sqs.SqsProperties;
import io.awspring.cloud.sqs.operations.SqsTemplate;
import io.awspring.cloud.sqs.support.converter.MessagingMessageConverter;
import org.springframework.beans.factory.ObjectProvider;
import software.amazon.awssdk.services.sqs.SqsAsyncClient;
import software.amazon.awssdk.services.sqs.model.Message;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tech.buildrun.notebooklm.core.port.in.PurgeOutboxPort;
import tech.buildrun.notebooklm.core.port.in.RelayOutboxPort;
import tech.buildrun.notebooklm.core.port.out.MessagePublisherPort;
import tech.buildrun.notebooklm.core.port.out.persistence.OutboxRepositoryPort;
import tech.buildrun.notebooklm.core.usecase.outbox.PurgeSentOutboxUseCase;
import tech.buildrun.notebooklm.core.usecase.outbox.RelayOutboxUseCase;

import java.time.Clock;
import java.time.Duration;
import java.util.stream.Stream;

@Configuration
@EnableScheduling
@EnableConfigurationProperties(OutboxProperties.class)
public class OutboxConfig {

    /**
     * SqsTemplate dedicado ao relay do outbox, com timeouts curtos só no client dele. O SqsAsyncClient
     * autoconfigurado (usado pelo listener, que faz long polling de 10s) fica sem override: não registrar
     * um bean SqsAsyncClient aqui, senão a autoconfig do client do consumer é desligada.
     */
    @Bean
    SqsTemplate sqsTemplate(AwsClientBuilderConfigurer configurer, SqsProperties sqsProperties,
                            ObjectProvider<AwsConnectionDetails> connectionDetails,
                            MessagingMessageConverter<Message> messageConverter) {
        SqsAsyncClientCustomizer timeouts = builder -> builder.overrideConfiguration(config -> config
                .apiCallTimeout(Duration.ofSeconds(10)).apiCallAttemptTimeout(Duration.ofSeconds(5)));
        SqsAsyncClient client = configurer.configureAsyncClient(SqsAsyncClient.builder(), sqsProperties,
                connectionDetails.getIfAvailable(), Stream.of(timeouts), Stream.empty()).build();
        return SqsTemplate.builder().sqsAsyncClient(client).messageConverter(messageConverter).build();
    }

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    RelayOutboxPort relayOutboxPort(OutboxRepositoryPort outbox, MessagePublisherPort publisher, Clock clock,
                                    OutboxProperties props, PlatformTransactionManager transactionManager) {
        RelayOutboxUseCase useCase = new RelayOutboxUseCase(outbox, publisher, clock, props.batchSize(),
                props.maxAttempts(), props.backoffBase(), props.backoffCap());
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        return () -> tx.execute(status -> useCase.relay());
    }

    @Bean
    PurgeOutboxPort purgeOutboxPort(OutboxRepositoryPort outbox, Clock clock, OutboxProperties props,
                                    PlatformTransactionManager transactionManager) {
        PurgeSentOutboxUseCase useCase = new PurgeSentOutboxUseCase(outbox, clock, props.retention());
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        return () -> tx.execute(status -> useCase.purge());
    }
}

package tech.buildrun.notebooklm.adapter.in.messaging;

import com.openai.errors.OpenAIIoException;
import com.openai.errors.OpenAIServiceException;
import io.awspring.cloud.sqs.annotation.SqsListener;
import io.awspring.cloud.sqs.listener.SqsHeaders;
import io.awspring.cloud.sqs.listener.Visibility;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;
import tech.buildrun.notebooklm.core.domain.exception.SourceIngestionException;
import tech.buildrun.notebooklm.core.domain.source.SourceErrorCode;
import tech.buildrun.notebooklm.core.port.in.IngestSourcePort;
import tech.buildrun.notebooklm.core.port.in.MarkSourceFailedPort;

import java.io.IOException;
import java.util.Set;
import java.util.UUID;

/**
 * Falhas permanentes (conteúdo ou status 400, 401, 402, 403, 404, 422 do provider) marcam a source como FAILED e são
 * ack'adas. As demais são relançadas para reentrega; só no último recebimento a source vira FAILED. Cada chunk
 * enriquecido renova o visibility timeout. O listener só existe se a fila de ingestão estiver configurada.
 */
@Component
@ConditionalOnExpression("T(org.springframework.util.StringUtils).hasText('${aws.sqs.ingestion-queue-url:}')")
public class SqsIngestionListener {

    private static final Logger log = LoggerFactory.getLogger(SqsIngestionListener.class);

    private static final int VISIBILITY_EXTENSION_SECONDS = 180;

    private static final Set<Integer> PERMANENT_PROVIDER_STATUS = Set.of(400, 401, 402, 403, 404, 422);

    private final IngestSourcePort ingestSource;

    private final MarkSourceFailedPort markSourceFailed;
    private final int maxReceiveCount;

    public SqsIngestionListener(IngestSourcePort ingestSource, MarkSourceFailedPort markSourceFailed,
                                @Value("${aws.sqs.ingestion-max-receive-count:5}") int maxReceiveCount) {
        this.ingestSource = ingestSource;
        this.markSourceFailed = markSourceFailed;
        this.maxReceiveCount = maxReceiveCount;
    }

    @SqsListener("${aws.sqs.ingestion-queue-url}")
    public void process(IngestionPayload message, Visibility visibility,
                        @Header(name = SqsHeaders.MessageSystemAttributes.SQS_APPROXIMATE_RECEIVE_COUNT,
                                required = false) String receiveCount) {
        MDC.put("requestId", message.requestId() != null ? message.requestId() : UUID.randomUUID().toString());
        if (message.userId() != null) {
            MDC.put("userId", message.userId().toString());
        }
        long start = System.nanoTime();
        log.atInfo().setMessage("Consumer in").addKeyValue("consumer", "SqsIngestionListener.process")
                .addKeyValue("sourceId", message.sourceId()).log();
        try {
            ingestSource.ingest(message.sourceId(), () -> extendVisibility(visibility));
            log.atInfo().setMessage("Consumer out").addKeyValue("consumer", "SqsIngestionListener.process")
                    .addKeyValue("sourceId", message.sourceId())
                    .addKeyValue("durationMs", (System.nanoTime() - start) / 1_000_000).log();
        } catch (Exception e) {
            log.atError().setMessage("Source ingestion failed").addKeyValue("sourceId", message.sourceId()).setCause(e).log();
            SourceErrorCode code = classify(e);
            if (isPermanent(e)) {
                markSourceFailed.markFailed(message.sourceId(), code);
                log.atWarn().setMessage("Non-retryable error, message acknowledged")
                        .addKeyValue("sourceId", message.sourceId()).addKeyValue("errorCode", code).log();
                return;
            }
            if (receiveCount != null && Integer.parseInt(receiveCount) >= maxReceiveCount) {
                markSourceFailed.markFailed(message.sourceId(), code);
            }
            throw e;
        } finally {
            MDC.clear();
        }
    }

    private void extendVisibility(Visibility visibility) {
        if (visibility == null) return;
        try {
            visibility.changeTo(VISIBILITY_EXTENSION_SECONDS);
        } catch (RuntimeException e) {
            log.atWarn().setMessage("Could not extend SQS visibility timeout").setCause(e).log();
        }
    }

    private static boolean isPermanent(Throwable error) {
        SourceIngestionException ingestion = ingestionError(error);
        return ingestion != null ? !ingestion.code().temporary() : isPermanentProviderError(error);
    }

    static SourceErrorCode classify(Throwable error) {
        SourceIngestionException ingestion = ingestionError(error);
        if (ingestion != null) return ingestion.code();
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof OpenAIIoException || cause instanceof IOException
                    || cause instanceof OpenAIServiceException provider
                    && (provider.statusCode() == 429 || provider.statusCode() >= 500)) {
                return SourceErrorCode.TEMPORARY_ERROR;
            }
        }
        return SourceErrorCode.INTERNAL_ERROR;
    }

    private static SourceIngestionException ingestionError(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof SourceIngestionException ingestion) return ingestion;
        }
        return null;
    }

    static boolean isPermanentProviderError(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof OpenAIServiceException provider
                    && PERMANENT_PROVIDER_STATUS.contains(provider.statusCode())) {
                return true;
            }
        }
        return false;
    }
}

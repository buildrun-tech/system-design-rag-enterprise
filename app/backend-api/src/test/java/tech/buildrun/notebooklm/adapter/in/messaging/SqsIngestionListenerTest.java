package tech.buildrun.notebooklm.adapter.in.messaging;

import com.openai.core.http.Headers;
import com.openai.errors.UnexpectedStatusCodeException;
import io.awspring.cloud.sqs.listener.Visibility;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tech.buildrun.notebooklm.core.domain.exception.SourceIngestionException;
import tech.buildrun.notebooklm.core.domain.source.SourceErrorCode;
import tech.buildrun.notebooklm.core.port.in.IngestSourcePort;
import tech.buildrun.notebooklm.core.port.in.MarkSourceFailedPort;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class SqsIngestionListenerTest {

    private final IngestSourcePort ingest = mock(IngestSourcePort.class);
    private final MarkSourceFailedPort markFailed = mock(MarkSourceFailedPort.class);
    private final SqsIngestionListener listener = new SqsIngestionListener(ingest, markFailed, 3);
    private final UUID sourceId = UUID.randomUUID();
    private final IngestionPayload message = new IngestionPayload(sourceId, null, null);

    private static RuntimeException providerError(int status) {
        return new RuntimeException(UnexpectedStatusCodeException.builder().statusCode(status)
                .headers(Headers.builder().build()).build());
    }

    @Test
    void delegatesToUseCase() {
        listener.process(message, null, "1");

        verify(ingest).ingest(eq(sourceId), any(Runnable.class));
    }

    @Test
    void acknowledgesOnPermanentProviderError() {
        doThrow(providerError(402)).when(ingest).ingest(eq(sourceId), any());

        assertThatCode(() -> listener.process(message, null, "1")).doesNotThrowAnyException();
    }

    @Test
    void rethrowsOnTransientProviderError() {
        doThrow(providerError(503)).when(ingest).ingest(eq(sourceId), any());

        assertThatThrownBy(() -> listener.process(message, null, "1")).isInstanceOf(RuntimeException.class);
    }

    @Test
    void rethrowsOnUnknownError() {
        doThrow(new IllegalStateException("x")).when(ingest).ingest(eq(sourceId), any());

        assertThatThrownBy(() -> listener.process(message, null, "1")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void progressExtendsVisibilityAndSwallowsFailures() {
        Visibility visibility = mock(Visibility.class);
        doThrow(new IllegalStateException("sqs down")).when(visibility).changeTo(180);
        doThrow(new IllegalStateException("stop")).when(ingest).ingest(eq(sourceId), any());
        ArgumentCaptor<Runnable> progress = ArgumentCaptor.forClass(Runnable.class);

        assertThatThrownBy(() -> listener.process(message, visibility, "1")).isInstanceOf(IllegalStateException.class);
        verify(ingest).ingest(eq(sourceId), progress.capture());

        assertThatCode(() -> progress.getValue().run()).doesNotThrowAnyException();
        verify(visibility, times(1)).changeTo(180);
    }

    @Test
    void permanentIngestionErrorMarksFailedAndAcknowledges() {
        doThrow(new SourceIngestionException(SourceErrorCode.BLOCKED_URL)).when(ingest).ingest(eq(sourceId), any());

        listener.process(message, null, "1");

        verify(markFailed).markFailed(sourceId, SourceErrorCode.BLOCKED_URL);
    }

    @Test
    void temporaryErrorOnlyMarksFailedOnLastReceive() {
        doThrow(new SourceIngestionException(SourceErrorCode.PAGE_UNAVAILABLE)).when(ingest).ingest(eq(sourceId), any());

        assertThatThrownBy(() -> listener.process(message, null, "2")).isInstanceOf(SourceIngestionException.class);
        verify(markFailed, never()).markFailed(any(), any());

        assertThatThrownBy(() -> listener.process(message, null, "3")).isInstanceOf(SourceIngestionException.class);
        verify(markFailed).markFailed(sourceId, SourceErrorCode.PAGE_UNAVAILABLE);
    }

    @Test
    void unknownErrorOnLastReceiveBecomesInternalError() {
        doThrow(new IllegalStateException("x")).when(ingest).ingest(eq(sourceId), any());

        assertThatThrownBy(() -> listener.process(message, null, "3")).isInstanceOf(IllegalStateException.class);

        verify(markFailed).markFailed(sourceId, SourceErrorCode.INTERNAL_ERROR);
    }
}

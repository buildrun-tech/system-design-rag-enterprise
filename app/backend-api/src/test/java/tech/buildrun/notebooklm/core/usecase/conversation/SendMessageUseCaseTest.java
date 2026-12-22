package tech.buildrun.notebooklm.core.usecase.conversation;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tech.buildrun.notebooklm.core.domain.conversation.CitedChunk;
import tech.buildrun.notebooklm.core.domain.conversation.CitedSource;
import tech.buildrun.notebooklm.core.domain.conversation.DocumentSource;
import tech.buildrun.notebooklm.core.domain.conversation.Conversation;
import tech.buildrun.notebooklm.core.domain.conversation.ConversationMessage;
import tech.buildrun.notebooklm.core.domain.conversation.MessageRole;
import tech.buildrun.notebooklm.core.domain.conversation.ToolEvent;
import tech.buildrun.notebooklm.core.domain.exception.ConversationNotFoundException;
import tech.buildrun.notebooklm.core.domain.source.Source;
import tech.buildrun.notebooklm.core.domain.source.SourceStatus;
import tech.buildrun.notebooklm.core.domain.source.SourceType;
import tech.buildrun.notebooklm.core.port.in.MessageStreamListener;
import tech.buildrun.notebooklm.core.port.out.ai.ChatCompletionPort;
import tech.buildrun.notebooklm.core.port.out.ai.ChatStreamListener;
import tech.buildrun.notebooklm.core.port.out.history.ConversationHistoryPort;
import tech.buildrun.notebooklm.core.port.out.persistence.ConversationRepositoryPort;
import tech.buildrun.notebooklm.core.port.out.persistence.SourceRepositoryPort;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SendMessageUseCaseTest {

    private final UUID conversationId = UUID.randomUUID();
    private final UUID notebookId = UUID.randomUUID();
    private final UUID ownerId = UUID.randomUUID();

    private ConversationRepositoryPort conversations;
    private ConversationHistoryPort history;
    private SourceRepositoryPort sources;
    private final List<String> events = new ArrayList<>();
    private FakeChat chat;
    private SendMessageUseCase useCase;
    private MessageStreamListener listener;

    @BeforeEach
    void setUp() {
        conversations = mock(ConversationRepositoryPort.class);
        history = mock(ConversationHistoryPort.class);
        sources = mock(SourceRepositoryPort.class);
        chat = new FakeChat();
        useCase = new SendMessageUseCase(conversations, sources, history, chat);
        when(history.attachSourcesToLastReply(any(), any())).thenAnswer(invocation -> {
            List<CitedSource> cited = invocation.getArgument(1);
            events.add("attach");
            return ConversationMessage.restore(UUID.randomUUID(), conversationId, MessageRole.assistant, "reply", cited, null);
        });
        listener = new RecordingListener();
    }

    private Conversation conversation(Set<UUID> active) {
        Conversation c = Conversation.restore(conversationId, notebookId, active, null);
        when(conversations.findByIdAndOwnerId(conversationId, ownerId)).thenReturn(Optional.of(c));
        return c;
    }

    @Test
    void streamsAndAttachesSourcesToLastReply() {
        conversation(Set.of());
        UUID readyId = UUID.randomUUID();
        when(sources.findByNotebookIdAndStatus(notebookId, SourceStatus.READY))
                .thenReturn(List.of(Source.restore(readyId, notebookId, "doc.pdf", SourceType.FILE, "k", null, SourceStatus.READY, null, null, null)));
        CitedSource cited = new DocumentSource(readyId, "doc.pdf", List.of(new CitedChunk(0, "txt")));
        chat.script = l -> {
            l.onToolCall(new ToolEvent("1", "t", "T", ToolEvent.Status.start, "{}", null, null, null));
            l.onToken("De ");
            l.onToken("acordo");
            l.onComplete(List.of(cited));
        };

        useCase.send(conversationId, ownerId, "new question", listener);

        assertThat(chat.conversationId).isEqualTo(conversationId);
        assertThat(chat.question).isEqualTo("new question");
        assertThat(chat.sourceIds).containsExactly(readyId);
        verify(history).attachSourcesToLastReply(conversationId, List.of(cited));
        assertThat(events).containsExactly("start", "toolCall", "token:De ", "token:acordo", "attach", "done");
    }

    @Test
    void sseOutLogsOutcomeTtfbAndDuration() {
        var appender = new ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>();
        appender.start();
        var logger = (ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory.getLogger(SendMessageUseCase.class);
        logger.addAppender(appender);
        try {
            conversation(Set.of());
            chat.script = l -> { l.onToken("a"); l.onComplete(List.of()); };

            useCase.send(conversationId, ownerId, "hi", listener);

            var keys = appender.list.get(0).getKeyValuePairs().stream().map(kv -> kv.key).toList();
            assertThat(keys).contains("outcome", "ttfbMs", "durationMs");
        } finally {
            logger.detachAppender(appender);
        }
    }

    @Test
    void usesActiveSourcesWhenPresent() {
        UUID active = UUID.randomUUID();
        conversation(Set.of(active));
        chat.script = l -> { };

        useCase.send(conversationId, ownerId, "hi", listener);

        assertThat(chat.sourceIds).containsExactly(active);
        verify(sources, never()).findByNotebookIdAndStatus(any(), any());
    }

    @Test
    void throwsWhenConversationNotOwnedByUser() {
        when(conversations.findByIdAndOwnerId(conversationId, ownerId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.send(conversationId, ownerId, "hi", listener))
                .isInstanceOf(ConversationNotFoundException.class);

        verify(history, never()).attachSourcesToLastReply(any(), any());
    }

    @Test
    void forwardsErrorAndDoesNotAttachSourcesWhenLlmFails() {
        conversation(Set.of());
        chat.script = l -> l.onError(new RuntimeException("provider timeout"));

        useCase.send(conversationId, ownerId, "hi", listener);

        assertThat(events).containsExactly("start", "error");
        verify(history, never()).attachSourcesToLastReply(any(), any());
    }

    @Test
    void reportsErrorWhenSourcesCannotBeAttached() {
        conversation(Set.of());
        chat.script = l -> {
            org.mockito.Mockito.doThrow(new IllegalStateException("db down")).when(history).attachSourcesToLastReply(any(), any());
            l.onToken("x");
            l.onComplete(List.of());
        };

        useCase.send(conversationId, ownerId, "hi", listener);

        assertThat(events).containsExactly("start", "token:x", "error");
    }

    private final class RecordingListener implements MessageStreamListener {
        public void onStart(Runnable cancel) { events.add("start"); }
        public void onToken(String token) { events.add("token:" + token); }
        public void onToolCall(ToolEvent event) { events.add("toolCall"); }
        public void onDone(ConversationMessage assistantMessage) { events.add("done"); }
        public void onError(Throwable error) { events.add("error"); }
    }

    private static final class FakeChat implements ChatCompletionPort {
        java.util.function.Consumer<ChatStreamListener> script = l -> { };
        UUID conversationId;
        String question;
        List<UUID> sourceIds;

        @Override
        public void stream(UUID conversationId, String question, List<UUID> sourceIds, ChatStreamListener listener) {
            this.conversationId = conversationId;
            this.question = question;
            this.sourceIds = sourceIds;
            listener.onStart(() -> { });
            script.accept(listener);
        }
    }
}

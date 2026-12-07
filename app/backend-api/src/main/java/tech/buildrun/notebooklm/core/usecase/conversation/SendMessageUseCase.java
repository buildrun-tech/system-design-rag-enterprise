package tech.buildrun.notebooklm.core.usecase.conversation;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.buildrun.notebooklm.core.domain.conversation.CitedSource;
import tech.buildrun.notebooklm.core.domain.conversation.Conversation;
import tech.buildrun.notebooklm.core.domain.conversation.ConversationMessage;
import tech.buildrun.notebooklm.core.domain.conversation.ToolEvent;
import tech.buildrun.notebooklm.core.domain.exception.ConversationNotFoundException;
import tech.buildrun.notebooklm.core.domain.source.Source;
import tech.buildrun.notebooklm.core.domain.source.SourceStatus;
import tech.buildrun.notebooklm.core.port.in.MessageStreamListener;
import tech.buildrun.notebooklm.core.port.in.SendMessagePort;
import tech.buildrun.notebooklm.core.port.out.ai.ChatCompletionPort;
import tech.buildrun.notebooklm.core.port.out.ai.ChatStreamListener;
import tech.buildrun.notebooklm.core.port.out.history.ConversationHistoryPort;
import tech.buildrun.notebooklm.core.port.out.persistence.ConversationRepositoryPort;
import tech.buildrun.notebooklm.core.port.out.persistence.SourceRepositoryPort;

import java.util.List;
import java.util.UUID;

public class SendMessageUseCase implements SendMessagePort {

    private static final Logger log = LoggerFactory.getLogger(SendMessageUseCase.class);

    private final ConversationRepositoryPort conversations;
    private final SourceRepositoryPort sources;
    private final ConversationHistoryPort history;
    private final ChatCompletionPort chat;

    public SendMessageUseCase(ConversationRepositoryPort conversations, SourceRepositoryPort sources,
                              ConversationHistoryPort history, ChatCompletionPort chat) {
        this.conversations = conversations;
        this.sources = sources;
        this.history = history;
        this.chat = chat;
    }

    @Override
    public void send(UUID conversationId, UUID ownerId, String content, MessageStreamListener listener) {
        Conversation conversation = conversations.findByIdAndOwnerId(conversationId, ownerId)
                .orElseThrow(ConversationNotFoundException::new);

        List<UUID> sourceIds = activeSourceIds(conversation);


        chat.stream(conversationId, content, sourceIds, new AssistantReplyUseCase(conversation, listener));
    }

    private List<UUID> activeSourceIds(Conversation conversation) {
        return conversation.hasActiveSources()
                ? List.copyOf(conversation.activeSourceIds())
                : sources.findByNotebookIdAndStatus(conversation.notebookId(), SourceStatus.READY)
                        .stream().map(Source::id).toList();
    }

    private final class AssistantReplyUseCase implements ChatStreamListener {

        private final Conversation conversation;
        private final MessageStreamListener listener;
        private final StringBuilder response = new StringBuilder();
        private final long startedAt = System.nanoTime();
        private long firstTokenAt;

        private AssistantReplyUseCase(Conversation conversation, MessageStreamListener listener) {
            this.conversation = conversation;
            this.listener = listener;
        }

        @Override
        public void onStart(Runnable cancel) {
            listener.onStart(cancel);
        }

        @Override
        public void onToken(String token) {
            if (firstTokenAt == 0) firstTokenAt = System.nanoTime();
            listener.onToken(token);
            response.append(token);
        }

        @Override
        public void onToolCall(ToolEvent event) {
            listener.onToolCall(event);
        }

        @Override
        public void onComplete(List<CitedSource> citedSources) {
            ConversationMessage saved;
            try {
                saved = history.attachSourcesToLastReply(conversation.id(), citedSources);
            } catch (RuntimeException error) {
                listener.onError(error);
                return;
            }
            var out = log.atInfo().setMessage("SSE stream out").addKeyValue("conversationId", conversation.id())
                    .addKeyValue("messageId", saved.id()).addKeyValue("responseChars", response.length())
                    .addKeyValue("sources", citedSources.size()).addKeyValue("outcome", "ok")
                    .addKeyValue("durationMs", (System.nanoTime() - startedAt) / 1_000_000);
            if (firstTokenAt != 0) out = out.addKeyValue("ttfbMs", (firstTokenAt - startedAt) / 1_000_000);
            out.log();
            listener.onDone(saved);
        }

        @Override
        public void onError(Throwable error) {
            log.atError().setMessage("SSE stream failed").addKeyValue("conversationId", conversation.id())
                    .addKeyValue("outcome", "error")
                    .addKeyValue("durationMs", (System.nanoTime() - startedAt) / 1_000_000).setCause(error).log();
            listener.onError(error);
        }
    }
}

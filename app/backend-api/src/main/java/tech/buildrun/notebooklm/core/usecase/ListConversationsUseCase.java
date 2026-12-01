package tech.buildrun.notebooklm.core.usecase;

import tech.buildrun.notebooklm.core.domain.conversation.ConversationMessage;
import tech.buildrun.notebooklm.core.domain.exception.NotebookNotFoundException;
import tech.buildrun.notebooklm.core.port.in.ListConversationsPort;
import tech.buildrun.notebooklm.core.port.out.history.ConversationHistoryPort;
import tech.buildrun.notebooklm.core.port.out.persistence.ConversationRepositoryPort;
import tech.buildrun.notebooklm.core.port.out.persistence.NotebookRepositoryPort;

import java.util.List;
import java.util.UUID;

public class ListConversationsUseCase implements ListConversationsPort {

    private final NotebookRepositoryPort notebooks;
    private final ConversationRepositoryPort conversations;
    private final ConversationHistoryPort history;

    public ListConversationsUseCase(NotebookRepositoryPort notebooks, ConversationRepositoryPort conversations,
                                    ConversationHistoryPort history) {
        this.notebooks = notebooks;
        this.conversations = conversations;
        this.history = history;
    }

    @Override
    public List<ConversationSummary> execute(UUID notebookId, UUID ownerId) {
        notebooks.findByIdAndOwnerId(notebookId, ownerId).orElseThrow(NotebookNotFoundException::new);
        return conversations.findByNotebookIdAndOwnerIdOrderByCreatedAtDesc(notebookId, ownerId).stream()
                .map(conversation -> new ConversationSummary(conversation,
                        history.findFirst(conversation.id())
                                .map(ConversationMessage::preview)
                                .orElse(null)))
                .toList();
    }
}

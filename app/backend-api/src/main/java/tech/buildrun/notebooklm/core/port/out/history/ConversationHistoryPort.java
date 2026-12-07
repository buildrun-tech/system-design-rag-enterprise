package tech.buildrun.notebooklm.core.port.out.history;

import tech.buildrun.notebooklm.core.domain.conversation.CitedSource;
import tech.buildrun.notebooklm.core.domain.conversation.ConversationMessage;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Histórico de conversa. Fonte única: tabelas do Spring AI Session (escrita das mensagens é feita pelo advisor de memória). */
public interface ConversationHistoryPort {

    /** Mensagens em ordem cronológica, cada uma com as sources associadas (vazio se a sessão não existe). */
    List<ConversationMessage> findAll(UUID conversationId);

    Optional<ConversationMessage> findFirst(UUID conversationId);

    /** Associa as sources à última resposta do assistant e devolve essa mensagem (id = id do evento da resposta). */
    ConversationMessage attachSourcesToLastReply(UUID conversationId, List<CitedSource> sources);

    /** Remove a sessão e seus eventos; no-op se não existir. */
    void delete(UUID conversationId);
}

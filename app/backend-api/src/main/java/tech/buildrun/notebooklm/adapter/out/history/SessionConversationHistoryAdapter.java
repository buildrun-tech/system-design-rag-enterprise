package tech.buildrun.notebooklm.adapter.out.history;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.session.EventFilter;
import org.springframework.ai.session.EventType;
import org.springframework.ai.session.SessionEvent;
import org.springframework.ai.session.SessionService;
import org.springframework.stereotype.Component;
import tech.buildrun.notebooklm.core.domain.conversation.CitedChunk;
import tech.buildrun.notebooklm.core.domain.conversation.CitedSource;
import tech.buildrun.notebooklm.core.domain.conversation.DocumentSource;
import tech.buildrun.notebooklm.core.domain.conversation.WebSource;
import tech.buildrun.notebooklm.core.domain.conversation.ConversationMessage;
import tech.buildrun.notebooklm.core.domain.conversation.MessageRole;
import tech.buildrun.notebooklm.core.port.out.history.ConversationHistoryPort;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Component
public class SessionConversationHistoryAdapter implements ConversationHistoryPort {

    static final EventType SOURCES = EventType.of("SOURCES");
    private static final String MESSAGE_EVENT_ID = "messageEventId";
    private static final String SOURCES_KEY = "sources";

    private final SessionService sessionService;

    public SessionConversationHistoryAdapter(SessionService sessionService) {
        this.sessionService = sessionService;
    }

    @Override
    public List<ConversationMessage> findAll(UUID conversationId) {
        var events = sessionService.getEvents(conversationId.toString(), EventFilter.all());
        Map<String, List<CitedSource>> sourcesByMessage = new HashMap<>();
        for (var e : events) {
            if (SOURCES.equals(e.getType())) {
                sourcesByMessage.put(String.valueOf(e.getPayload().get(MESSAGE_EVENT_ID)), parseSources(e.getPayload().get(SOURCES_KEY)));
            }
        }
        return events.stream()
                .filter(e -> roleOf(e) != null)
                .map(e -> toMessage(conversationId, e, sourcesByMessage.getOrDefault(e.getId(), List.of())))
                .toList();
    }

    @Override
    public Optional<ConversationMessage> findFirst(UUID conversationId) {
        return findAll(conversationId).stream().findFirst();
    }

    @Override
    public ConversationMessage attachSourcesToLastReply(UUID conversationId, List<CitedSource> sources) {
        var sessionId = conversationId.toString();
        var events = sessionService.getEvents(sessionId, EventFilter.all());
        var last = events.reversed().stream()
                .filter(e -> roleOf(e) == MessageRole.assistant)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No assistant reply in conversation " + conversationId));
        if (!sources.isEmpty()) {
            sessionService.appendEvent(SessionEvent.builder()
                    .sessionId(sessionId)
                    .type(SOURCES)
                    .payload(MESSAGE_EVENT_ID, last.getId())
                    .payload(SOURCES_KEY, serialize(sources))
                    .build());
        }
        return toMessage(conversationId, last, sources);
    }

    @Override
    public void delete(UUID conversationId) {
        sessionService.delete(conversationId.toString());
    }

    /** Pedido de tool sem texto é passo interno do loop, não mensagem do chat. */
    private static MessageRole roleOf(SessionEvent e) {
        if (!EventType.MESSAGE.equals(e.getType()) || !e.hasMessage()) {
            return null;
        }
        if (e.getMessage() instanceof AssistantMessage reply && reply.hasToolCalls()
                && (reply.getText() == null || reply.getText().isBlank())) {
            return null;
        }
        MessageType t = e.getMessageType();
        return switch (t) {
            case USER -> MessageRole.user;
            case ASSISTANT -> MessageRole.assistant;
            default -> null;
        };
    }

    private static ConversationMessage toMessage(UUID conversationId, SessionEvent e, List<CitedSource> sources) {
        return ConversationMessage.restore(eventUuid(e.getId()), conversationId, roleOf(e),
                e.getMessage().getText(), sources, e.getTimestamp());
    }

    private static UUID eventUuid(String id) {
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException ex) {
            return UUID.nameUUIDFromBytes(id.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static List<Map<String, Object>> serialize(List<CitedSource> sources) {
        return sources.stream().map(s -> switch (s) {
            case DocumentSource d -> Map.<String, Object>of(
                    "type", "document",
                    "sourceId", d.sourceId().toString(),
                    "name", d.name(),
                    "chunks", d.chunks().stream().map(c -> Map.<String, Object>of(
                            "index", c.chunkIndex(), "snippet", c.snippet())).toList());
            case WebSource w -> Map.<String, Object>of(
                    "type", "web", "url", w.url(), "title", w.title(), "snippet", w.snippet());
        }).toList();
    }

    /** Item sem `type` (gravado antes do tipo existir) é document. */
    @SuppressWarnings("unchecked")
    private static List<CitedSource> parseSources(Object raw) {
        if (!(raw instanceof List<?> list)) {
            return List.of();
        }
        return list.stream().map(o -> {
            var m = (Map<String, Object>) o;
            if ("web".equals(m.get("type"))) {
                return (CitedSource) new WebSource((String) m.get("url"), (String) m.get("title"), (String) m.get("snippet"));
            }
            var chunks = ((List<Map<String, Object>>) m.get("chunks")).stream()
                    .map(c -> new CitedChunk(((Number) c.get("index")).intValue(), (String) c.get("snippet")))
                    .toList();
            return (CitedSource) new DocumentSource(UUID.fromString((String) m.get("sourceId")), (String) m.get("name"), chunks);
        }).toList();
    }
}

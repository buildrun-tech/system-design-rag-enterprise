package tech.buildrun.notebooklm.adapter.out.history;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.session.CreateSessionRequest;
import org.springframework.ai.session.SessionService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import tech.buildrun.notebooklm.AbstractIntegrationTest;
import tech.buildrun.notebooklm.core.domain.conversation.CitedChunk;
import tech.buildrun.notebooklm.core.domain.conversation.CitedSource;
import tech.buildrun.notebooklm.core.domain.conversation.DocumentSource;
import tech.buildrun.notebooklm.core.domain.conversation.MessageRole;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class SessionConversationHistoryAdapterIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private SessionService sessionService;

    @Autowired
    private SessionConversationHistoryAdapter adapter;

    @Test
    void roundTripsMessagesSourcesAndDelete() {
        var id = UUID.randomUUID();
        assertThat(adapter.findAll(id)).isEmpty();
        assertThat(adapter.findFirst(id)).isEmpty();

        sessionService.findOrCreate(CreateSessionRequest.builder().id(id.toString()).build());
        sessionService.appendMessage(id.toString(), new UserMessage("hi"));
        sessionService.appendMessage(id.toString(), new AssistantMessage("hello"));

        var source = new DocumentSource(UUID.randomUUID(), "doc.pdf", List.of(new CitedChunk(3, "snip")));
        var reply = adapter.attachSourcesToLastReply(id, List.of(source));

        assertThat(reply.role()).isEqualTo(MessageRole.assistant);
        assertThat(reply.content()).isEqualTo("hello");

        var all = adapter.findAll(id);
        assertThat(all).extracting("role").containsExactly(MessageRole.user, MessageRole.assistant);
        assertThat(all.get(0).sources()).isEmpty();
        assertThat(all.get(1).id()).isEqualTo(reply.id());
        assertThat(all.get(1).sources()).containsExactly(source);
        assertThat(all.get(1).createdAt()).isNotNull();
        assertThat(adapter.findFirst(id)).get().extracting("content").isEqualTo("hi");

        adapter.delete(id);
        assertThat(adapter.findAll(id)).isEmpty();
        adapter.delete(id);
    }

    @Test
    void roundTripsWebSourceAndReadsLegacyPayloadWithoutType() {
        var id = UUID.randomUUID();
        sessionService.findOrCreate(CreateSessionRequest.builder().id(id.toString()).build());
        sessionService.appendMessage(id.toString(), new UserMessage("q"));
        sessionService.appendMessage(id.toString(), new AssistantMessage("a"));
        var web = new tech.buildrun.notebooklm.core.domain.conversation.WebSource("https://a.com/x", "a.com", "snip");
        var doc = new DocumentSource(UUID.randomUUID(), "doc.pdf", List.of(new CitedChunk(1, "t")));

        adapter.attachSourcesToLastReply(id, List.of(doc, web));
        assertThat(adapter.findAll(id).get(1).sources()).containsExactly(doc, web);

        // payload gravado antes de existir `type`
        var legacyId = UUID.randomUUID();
        sessionService.findOrCreate(CreateSessionRequest.builder().id(legacyId.toString()).build());
        sessionService.appendMessage(legacyId.toString(), new UserMessage("q"));
        sessionService.appendMessage(legacyId.toString(), new AssistantMessage("a"));
        var assistant = sessionService.getEvents(legacyId.toString(), org.springframework.ai.session.EventFilter.all()).getLast();
        var legacyDoc = UUID.randomUUID();
        sessionService.appendEvent(org.springframework.ai.session.SessionEvent.builder()
                .sessionId(legacyId.toString())
                .type(SessionConversationHistoryAdapter.SOURCES)
                .payload("messageEventId", assistant.getId())
                .payload("sources", List.of(Map.of("sourceId", legacyDoc.toString(), "name", "old.pdf",
                        "chunks", List.of(Map.of("index", 0, "snippet", "s")))))
                .build());

        assertThat(adapter.findAll(legacyId).get(1).sources())
                .containsExactly(new DocumentSource(legacyDoc, "old.pdf", List.of(new CitedChunk(0, "s"))));
    }

    @Test
    void hidesToolLoopMessagesFromHistory() {
        var id = UUID.randomUUID();
        sessionService.findOrCreate(CreateSessionRequest.builder().id(id.toString()).build());
        sessionService.appendMessage(id.toString(), new UserMessage("q"));
        sessionService.appendMessage(id.toString(), AssistantMessage.builder().content("")
                .toolCalls(List.of(new AssistantMessage.ToolCall("1", "function", "search_kbs", "{}"))).build());
        sessionService.appendMessage(id.toString(), org.springframework.ai.chat.messages.ToolResponseMessage.builder()
                .responses(List.of(new org.springframework.ai.chat.messages.ToolResponseMessage.ToolResponse(
                        "1", "search_kbs", "<trecho>x</trecho>"))).build());
        sessionService.appendMessage(id.toString(), new AssistantMessage("a"));

        assertThat(adapter.findAll(id)).extracting("content").containsExactly("q", "a");
    }
}

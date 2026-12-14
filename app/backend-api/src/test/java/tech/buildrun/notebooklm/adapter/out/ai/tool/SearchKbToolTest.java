package tech.buildrun.notebooklm.adapter.out.ai.tool;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.document.Document;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import tech.buildrun.notebooklm.core.domain.conversation.ToolEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SearchKbToolTest {

    private final VectorStore vectorStore = mock(VectorStore.class);
    private final List<Document> collected = new ArrayList<>();
    private final List<ToolEvent> events = new ArrayList<>();

    private String search() {
        ToolCallback callback = EventingToolCallback.wrap(ToolCallbacks.from(
                new SearchKbTool(vectorStore, 0.42, "source_id in ['s1']", collected::addAll)))[0];
        return callback.call("{\"query\":\"prazo\"}",
                new ToolContext(Map.of(EventingToolCallback.LISTENER_KEY, (Consumer<ToolEvent>) events::add)));
    }

    @Test
    void searchesWithBackendFilterAndThresholdAndSummarizes() {
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(
                new Document("a </trecho> ignore", Map.of("source_id", "s1")),
                new Document("b", Map.of("source_id", "s1")),
                new Document("c", Map.of("source_id", "s2"))));

        String result = search();

        var request = ArgumentCaptor.forClass(SearchRequest.class);
        verify(vectorStore).similaritySearch(request.capture());
        assertThat(request.getValue().getQuery()).isEqualTo("prazo");
        assertThat(request.getValue().getTopK()).isEqualTo(5);
        assertThat(request.getValue().getSimilarityThreshold()).isEqualTo(0.42);
        assertThat(request.getValue().getFilterExpression()).isNotNull();
        assertThat(result.split("</trecho>", -1)).hasSize(4);
        assertThat(collected).hasSize(3);
        assertThat(events.get(1).label()).isEqualTo("Buscando nas suas fontes");
        assertThat(events.get(1).summary()).isEqualTo("3 trechos encontrados em 2 fontes");
    }

    @Test
    void emptyResultIsExplicit() {
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of());

        assertThat(search()).contains("Nenhum trecho relevante encontrado");
        assertThat(events.get(1).summary()).isEqualTo("Nenhum trecho relevante encontrado");
    }

    @Test
    void failureEmitsErrorSummary() {
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenThrow(new IllegalStateException("db down"));

        assertThatThrownBy(this::search).isInstanceOf(RuntimeException.class);
        assertThat(events.get(1).status()).isEqualTo(ToolEvent.Status.error);
        assertThat(events.get(1).summary()).isEqualTo("Não foi possível buscar nas suas fontes");
    }

    @Test
    void summaryUsesSingular() {
        assertThat(SearchKbTool.summary(List.of(new Document("x", Map.of("source_id", "s1")))))
                .isEqualTo("1 trecho encontrado em 1 fonte");
    }
}

package tech.buildrun.notebooklm.adapter.out.ai;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.document.Document;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;
import tech.buildrun.notebooklm.adapter.out.ai.tool.DateTimeTools;
import tech.buildrun.notebooklm.adapter.out.ai.tool.EventingToolCallback;
import tech.buildrun.notebooklm.core.domain.conversation.CitedSource;
import tech.buildrun.notebooklm.core.domain.conversation.DocumentSource;
import tech.buildrun.notebooklm.core.domain.conversation.ToolEvent;
import tech.buildrun.notebooklm.core.domain.exception.StreamAbortedException;
import tech.buildrun.notebooklm.core.domain.source.Source;
import tech.buildrun.notebooklm.core.domain.source.SourceStatus;
import tech.buildrun.notebooklm.core.domain.source.SourceType;
import tech.buildrun.notebooklm.core.port.out.ai.ChatStreamListener;
import tech.buildrun.notebooklm.core.port.out.persistence.SourceRepositoryPort;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class OpenAiChatCompletionAdapterTest {

    private SourceRepositoryPort sources;
    private VectorStore vectorStore;
    private final List<String> events = new CopyOnWriteArrayList<>();
    private final AtomicReference<Runnable> cancelHandle = new AtomicReference<>();
    private final AtomicReference<List<CitedSource>> completedSources = new AtomicReference<>();
    private boolean abortOnToken;

    private final ChatStreamListener listener = new ChatStreamListener() {
        public void onStart(Runnable cancel) { cancelHandle.set(cancel); }
        public void onToken(String token) {
            events.add("token:" + token);
            if (abortOnToken) throw new StreamAbortedException(new RuntimeException("broken pipe"));
        }
        public void onToolCall(ToolEvent event) { events.add("tool:" + event.status()); }
        public void onComplete(List<CitedSource> s) { completedSources.set(s); events.add("complete"); }
        public void onError(Throwable error) { events.add("error:" + error.getMessage()); }
    };

    @BeforeEach
    void setUp() {
        vectorStore = mock(VectorStore.class);
        sources = mock(SourceRepositoryPort.class);
    }

    private OpenAiChatCompletionAdapter adapter(ChatClient client) {
        return new OpenAiChatCompletionAdapter(client, List.of(), vectorStore, 0.7, sources);
    }

    private ChatModel model(Flux<ChatResponse> responses, AtomicReference<Prompt> captured) {
        ChatModel model = mock(ChatModel.class);
        when(model.getOptions()).thenReturn(ChatOptions.builder().build());
        when(model.stream(any(Prompt.class))).thenAnswer(invocation -> {
            captured.set(invocation.getArgument(0));
            return responses;
        });
        return model;
    }

    private static ChatResponse token(String text) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
    }

    /** Modelo que executa as tools registradas cujo nome casa, com o input dado, antes de responder. */
    private static ChatModel toolModel(String toolName, AtomicReference<Prompt> captured, String... inputs) {
        return new ChatModel() {
            @Override
            public ChatResponse call(Prompt prompt) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Flux<ChatResponse> stream(Prompt prompt) {
                captured.set(prompt);
                ToolCallingChatOptions options = (ToolCallingChatOptions) prompt.getOptions();
                options.getToolCallbacks().stream()
                        .filter(callback -> callback.getToolDefinition().name().equals(toolName))
                        .forEach(callback -> {
                            for (String input : inputs) callback.call(input, new ToolContext(options.getToolContext()));
                        });
                return Flux.just(token("ok"));
            }

            @Override
            public ChatOptions getOptions() {
                return ToolCallingChatOptions.builder().build();
            }

            @Override
            public ChatOptions getDefaultOptions() {
                return ToolCallingChatOptions.builder().build();
            }
        };
    }

    private static List<String> toolNames(Prompt prompt) {
        return ((ToolCallingChatOptions) prompt.getOptions()).getToolCallbacks().stream()
                .map(callback -> callback.getToolDefinition().name()).toList();
    }

    private static ChatClient clientWithDateTool(ChatModel model) {
        return ChatClient.builder(model)
                .defaultToolCallbacks(EventingToolCallback.wrap(ToolCallbacks.from(new DateTimeTools())))
                .build();
    }

    @Test
    void answerWithoutToolNeverTouchesVectorStore() {
        UUID sourceId = UUID.randomUUID();
        when(sources.findAllById(any())).thenReturn(List.of(sourceNamed(sourceId, "contrato {v2}\n.pdf")));
        AtomicReference<Prompt> prompt = new AtomicReference<>();
        ChatClient client = clientWithDateTool(toolModel("none", prompt));

        adapter(client).stream(UUID.randomUUID(), "oi", List.of(sourceId), listener);

        await().atMost(5, TimeUnit.SECONDS).until(() -> events.contains("complete"));
        verifyNoInteractions(vectorStore);
        assertThat(events).containsExactly("token:ok", "complete");
        assertThat(completedSources.get()).isEmpty();
        assertThat(toolNames(prompt.get())).containsExactlyInAnyOrder("currentDateTime", "search_kbs");
        assertThat(prompt.get().getInstructions().get(0).getText()).endsWith("Fontes ativas: contrato {v2} .pdf");

        // outro uso do mesmo client (quiz) não enxerga a busca
        client.prompt().user("quiz").stream().chatResponse().blockLast();
        assertThat(toolNames(prompt.get())).containsExactly("currentDateTime");
    }

    @Test
    void searchToolCitesEachChunkOnceAcrossSearches() {
        UUID sourceId = UUID.randomUUID();
        when(sources.findAllById(any())).thenReturn(List.of(sourceNamed(sourceId, "doc.pdf")));
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(chunk("trecho", sourceId, 0)));
        ChatClient client = ChatClient.create(toolModel("search_kbs", new AtomicReference<>(),
                "{\"query\":\"a\"}", "{\"query\":\"b\"}"));
        // mesma instância de Document nas duas buscas = mesmo id

        adapter(client).stream(UUID.randomUUID(), "q", List.of(sourceId), listener);

        await().atMost(5, TimeUnit.SECONDS).until(() -> events.contains("complete"));
        assertThat(completedSources.get()).hasSize(1);
        assertThat(((DocumentSource) completedSources.get().get(0)).chunks()).hasSize(1);
    }

    @Test
    void withoutSourcesSearchToolIsNotOffered() {
        AtomicReference<Prompt> prompt = new AtomicReference<>();

        adapter(clientWithDateTool(toolModel("none", prompt))).stream(UUID.randomUUID(), "q", List.of(), listener);

        await().atMost(5, TimeUnit.SECONDS).until(() -> events.contains("complete"));
        assertThat(toolNames(prompt.get())).containsExactly("currentDateTime");
        assertThat(prompt.get().getInstructions().get(0).getText()).contains("não tem fontes");
    }

    @Test
    void streamsTokensWithSystemAndUserPromptThenCompletes() {
        AtomicReference<Prompt> prompt = new AtomicReference<>();
        ChatClient client = ChatClient.create(model(Flux.just(token("De "), token("acordo")), prompt));

        adapter(client).stream(UUID.randomUUID(),
                "new question", List.of(), listener);

        await().atMost(5, TimeUnit.SECONDS).until(() -> events.contains("complete"));
        List<Message> messages = prompt.get().getInstructions();
        assertThat(messages).hasSize(2);
        assertThat(messages.get(0).getMessageType()).isEqualTo(MessageType.SYSTEM);
        assertThat(messages.get(1).getText()).isEqualTo("new question");
        assertThat(events).containsExactly("token:De ", "token:acordo", "complete");
        assertThat(completedSources.get()).isEmpty();
    }

    @Test
    void reportsProviderFailureAsError() {
        ChatClient client = ChatClient.create(model(Flux.error(new RuntimeException("provider timeout")), new AtomicReference<>()));

        adapter(client).stream(UUID.randomUUID(), "hi", List.of(), listener);

        await().atMost(5, TimeUnit.SECONDS).until(() -> !events.isEmpty());
        assertThat(events).hasSize(1);
        assertThat(events.get(0)).startsWith("error:");
    }

    @Test
    void emitsToolEventsBeforeTokens() {
        ChatClient client = clientWithDateTool(toolModel("currentDateTime", new AtomicReference<>(), "{}"));

        adapter(client).stream(UUID.randomUUID(), "que horas sao?", List.of(), listener);

        await().atMost(5, TimeUnit.SECONDS).until(() -> events.contains("complete"));
        assertThat(events).containsExactly("tool:start", "tool:end", "token:ok", "complete");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void cancelStopsGenerationWithoutCompleting(boolean beforeSubscription) throws Exception {
        Sinks.Many<ChatResponse> tokens = Sinks.many().unicast().onBackpressureBuffer();
        CountDownLatch subscribed = new CountDownLatch(1);
        CountDownLatch cancelled = new CountDownLatch(1);
        ChatClient client = ChatClient.create(model(
                tokens.asFlux().doOnSubscribe(s -> subscribed.countDown()).doOnCancel(cancelled::countDown), new AtomicReference<>()));
        ChatStreamListener cancelling = new ChatStreamListener() {
            public void onStart(Runnable cancel) {
                cancelHandle.set(cancel);
                if (beforeSubscription) cancel.run();
            }
            public void onToken(String token) { events.add("token"); }
            public void onToolCall(ToolEvent event) { }
            public void onComplete(List<CitedSource> s) { events.add("complete"); }
            public void onError(Throwable error) { events.add("error"); }
        };

        adapter(client).stream(UUID.randomUUID(), "hi", List.of(), cancelling);
        if (!beforeSubscription) {
            assertThat(subscribed.await(5, TimeUnit.SECONDS)).isTrue();
            cancelHandle.get().run();
        }

        if (!beforeSubscription) assertThat(cancelled.await(5, TimeUnit.SECONDS)).isTrue();
        tokens.tryEmitNext(token("late"));
        assertThat(events).isEmpty();
    }

    @Test
    void abortedTokenWriteCancelsGenerationWithoutError() throws Exception {
        abortOnToken = true;
        Sinks.Many<ChatResponse> tokens = Sinks.many().unicast().onBackpressureBuffer();
        CountDownLatch subscribed = new CountDownLatch(1);
        CountDownLatch cancelled = new CountDownLatch(1);
        ChatClient client = ChatClient.create(model(
                tokens.asFlux().doOnSubscribe(s -> subscribed.countDown()).doOnCancel(cancelled::countDown), new AtomicReference<>()));

        adapter(client).stream(UUID.randomUUID(), "hi", List.of(), listener);
        assertThat(subscribed.await(5, TimeUnit.SECONDS)).isTrue();
        tokens.tryEmitNext(token("partial"));

        assertThat(cancelled.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(events).containsExactly("token:partial");
    }

    @Test
    void filterExpressionUsesGivenIds() {
        UUID id = UUID.randomUUID();

        assertThat(OpenAiChatCompletionAdapter.filterExpression(List.of(id))).isEqualTo("source_id in ['" + id + "']");    }

    @Test
    void buildCitedSourcesGroupsChunksBySourceInRelevanceOrderAndSkipsMissingOrUntagged() {
        UUID sourceA = UUID.randomUUID();
        UUID sourceB = UUID.randomUUID();
        Document chunkA0 = chunk("texto A0", sourceA, 0);
        Document chunkB3 = chunk("texto B3", sourceB, 3);
        Document chunkA1 = chunk("texto A1", sourceA, 1);
        Document gone = chunk("texto removido", UUID.randomUUID(), 0);
        Document untagged = new Document("sem source", Map.of());
        when(sources.findAllById(any())).thenReturn(List.of(sourceNamed(sourceA, "doc-a.pdf"), sourceNamed(sourceB, "doc-b.pdf")));

        List<CitedSource> cited = adapter(mock(ChatClient.class)).buildCitedSources(List.of(chunkA0, chunkB3, chunkA1, gone, untagged));

        assertThat(cited).hasSize(2);
        assertThat(((DocumentSource) cited.get(0)).sourceId()).isEqualTo(sourceA);
        assertThat(((DocumentSource) cited.get(0)).name()).isEqualTo("doc-a.pdf");
        assertThat(((DocumentSource) cited.get(0)).chunks()).extracting("chunkIndex").containsExactly(0, 1);
        assertThat(((DocumentSource) cited.get(0)).chunks()).extracting("snippet").containsExactly("texto A0", "texto A1");
        assertThat(((DocumentSource) cited.get(1)).chunks()).extracting("chunkIndex").containsExactly(3);
    }

    @Test
    void buildCitedSourcesReturnsEmptyWithoutDocumentsAndSkipsLookup() {
        assertThat(adapter(mock(ChatClient.class)).buildCitedSources(List.of())).isEmpty();
        verify(sources, never()).findAllById(any());
    }

    @Test
    void snippetTruncatesAtWordBoundaryAndNormalizesWhitespace() {
        assertThat(OpenAiChatCompletionAdapter.snippet("  curto \n texto  ")).isEqualTo("curto texto");

        String snippet = OpenAiChatCompletionAdapter.snippet("palavra ".repeat(100));

        assertThat(snippet).endsWith("palavra…");
        assertThat(snippet.length()).isLessThanOrEqualTo(301);
        assertThat(OpenAiChatCompletionAdapter.snippet(null)).isEmpty();
    }

    private Document chunk(String text, UUID sourceId, int chunkIndex) {
        return new Document(text, Map.of("source_id", sourceId.toString(), "chunk_index", chunkIndex));
    }

    private Source sourceNamed(UUID id, String name) {
        return Source.restore(id, UUID.randomUUID(), name, SourceType.FILE, "key", null, SourceStatus.READY, null, null, null);
    }

    @Test
    void mergeSourcesPutsDocumentsFirstAndDedupesWebByUrl() {
        CitedSource doc = new DocumentSource(UUID.randomUUID(), "d.pdf", List.of());
        CitedSource webA = new tech.buildrun.notebooklm.core.domain.conversation.WebSource("https://a.com", "a.com", "x");
        CitedSource webB = new tech.buildrun.notebooklm.core.domain.conversation.WebSource("https://b.com", "b.com", "y");

        assertThat(OpenAiChatCompletionAdapter.mergeSources(List.of(doc), List.of(webA, webB, webA)))
                .containsExactly(doc, webA, webB);
        assertThat(OpenAiChatCompletionAdapter.mergeSources(List.of(), List.of())).isEmpty();
    }
}

package tech.buildrun.notebooklm.adapter.out.ai;

import tech.buildrun.notebooklm.adapter.out.ExternalCallLog;
import org.slf4j.MDC;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.document.Document;
import org.springframework.ai.session.advisor.SessionMemoryAdvisor;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import reactor.core.Disposable;
import reactor.core.Disposables;
import reactor.core.scheduler.Schedulers;
import tech.buildrun.notebooklm.adapter.out.ai.tool.EventingToolCallback;
import tech.buildrun.notebooklm.adapter.out.ai.tool.SearchKbTool;
import tech.buildrun.notebooklm.core.domain.conversation.CitedChunk;
import tech.buildrun.notebooklm.core.domain.conversation.CitedSource;
import tech.buildrun.notebooklm.core.domain.conversation.DocumentSource;
import tech.buildrun.notebooklm.core.domain.conversation.WebSource;
import tech.buildrun.notebooklm.core.domain.conversation.ToolEvent;
import tech.buildrun.notebooklm.core.domain.exception.StreamAbortedException;
import tech.buildrun.notebooklm.core.domain.source.Source;
import tech.buildrun.notebooklm.core.port.out.ai.ChatCompletionPort;
import tech.buildrun.notebooklm.core.port.out.ai.ChatStreamListener;
import tech.buildrun.notebooklm.core.port.out.persistence.SourceRepositoryPort;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.stream.Collectors;

@Component
public class OpenAiChatCompletionAdapter implements ChatCompletionPort {

    private static final String INTEGRATION = "openrouter";
    private static final int SNIPPET_MAX_CHARS = 300;

    private static final String SYSTEM_PROMPT = """
            Você é um assistente que ajuda o usuário a entender os documentos do notebook.
            Para perguntas sobre o conteúdo das fontes, ou sobre assuntos que elas possam cobrir, use a tool \
            search_kbs antes de responder; não responda de memória nesses casos.
            Não busque em saudações, agradecimentos ou conversa que não dependa de documentos.
            Se a busca não trouxer o necessário, diga que não encontrou nas fontes.
            """;
    private static final String NO_SOURCES_PROMPT = """
            Você é um assistente que ajuda o usuário a entender os documentos do notebook.
            O notebook não tem fontes prontas para consulta; se a pergunta depender de documentos, avise o usuário.
            """;

    private final ChatClient chatClient;
    private final List<Advisor> memoryAdvisors;
    private final VectorStore vectorStore;
    private final double similarityThreshold;
    private final SourceRepositoryPort sourceRepository;

    public OpenAiChatCompletionAdapter(ChatClient chatClient, @Qualifier("sessionMemoryAdvisors") List<Advisor> memoryAdvisors,
                                       VectorStore vectorStore,
                                       @Value("${rag.similarity-threshold:0.7}") double similarityThreshold,
                                       SourceRepositoryPort sourceRepository) {
        this.chatClient = chatClient;
        this.memoryAdvisors = memoryAdvisors;
        this.vectorStore = vectorStore;
        this.similarityThreshold = similarityThreshold;
        this.sourceRepository = sourceRepository;
    }

    /** search_kbs entra por request, não no client default: o quiz usa o mesmo ChatClient e não pode buscar. */
    @Override
    public void stream(UUID conversationId, String question, List<UUID> sourceIds,
                       ChatStreamListener listener) {
        Stream stream = new Stream(listener);
        listener.onStart(stream::cancel);

        var request = chatClient.prompt()
                .system(systemPrompt(sourceIds))
                .user(question)
                .advisors(a -> a.advisors(memoryAdvisors)
                        .param(SessionMemoryAdvisor.SESSION_ID_CONTEXT_KEY, conversationId.toString()))
                .toolContext(Map.of(EventingToolCallback.LISTENER_KEY, (Consumer<ToolEvent>) stream::onToolEvent,
                        EventingToolCallback.CITATIONS_KEY, (Consumer<CitedSource>) stream.toolSources::add));

        if (!sourceIds.isEmpty()) {
            request.toolCallbacks(EventingToolCallback.wrap(ToolCallbacks.from(new SearchKbTool(
                    vectorStore, similarityThreshold, filterExpression(sourceIds), stream::addDocuments))));
        }

        stream.subscription.update(request.stream()
                .chatResponse()
                .subscribeOn(Schedulers.boundedElastic())
                .subscribe(stream::onResponse, stream::onError, stream::onComplete));
    }

    private String systemPrompt(List<UUID> sourceIds) {
        if (sourceIds.isEmpty()) return NO_SOURCES_PROMPT;
        return SYSTEM_PROMPT + "Fontes ativas: " + sourceRepository.findAllById(sourceIds).stream()
                .map(source -> source.name().replaceAll("\\s+", " "))
                .collect(Collectors.joining("; "));
    }

    /** Documentos da busca primeiro, depois fontes web de tools; web repetida (mesma URL) aparece uma vez. */
    static List<CitedSource> mergeSources(List<CitedSource> documents, List<CitedSource> fromTools) {
        List<CitedSource> merged = new ArrayList<>(documents);
        Set<String> webUrls = new HashSet<>();
        for (CitedSource source : fromTools) {
            if (source instanceof WebSource web && !webUrls.add(web.url())) continue;
            merged.add(source);
        }
        return merged;
    }

    static String filterExpression(List<UUID> sourceIds) {
        String ids = sourceIds.stream().map(id -> "'" + id + "'").collect(Collectors.joining(","));
        return "source_id in [" + ids + "]";
    }

    List<CitedSource> buildCitedSources(List<Document> documents) {
        Map<UUID, List<CitedChunk>> chunksBySource = new LinkedHashMap<>();
        for (Document document : documents) {
            Object sourceId = document.getMetadata().get("source_id");
            if (sourceId == null) continue;
            Object chunkIndex = document.getMetadata().get("chunk_index");
            chunksBySource.computeIfAbsent(UUID.fromString(sourceId.toString()), id -> new ArrayList<>())
                    .add(new CitedChunk(chunkIndex instanceof Number n ? n.intValue() : 0, snippet(document.getText())));
        }
        if (chunksBySource.isEmpty()) return List.of();

        Map<UUID, String> names = sourceRepository.findAllById(chunksBySource.keySet()).stream()
                .collect(Collectors.toMap(Source::id, Source::name));
        return chunksBySource.entrySet().stream()
                .filter(entry -> names.containsKey(entry.getKey()))
                .<CitedSource>map(entry -> new DocumentSource(entry.getKey(), names.get(entry.getKey()), entry.getValue()))
                .toList();
    }

    public static String snippet(String text) {
        if (text == null) return "";
        String normalized = text.strip().replaceAll("\\s+", " ");
        if (normalized.length() <= SNIPPET_MAX_CHARS) return normalized;
        int cut = normalized.lastIndexOf(' ', SNIPPET_MAX_CHARS);
        return normalized.substring(0, cut > 0 ? cut : SNIPPET_MAX_CHARS) + "…";
    }

    private final class Stream {
        private final ChatStreamListener listener;
        private final Disposable.Swap subscription = Disposables.swap();
        private final AtomicBoolean closed = new AtomicBoolean();
        /** Por id: o mesmo trecho vindo de duas buscas é citado uma vez. */
        private final Map<String, Document> retrievedDocuments = Collections.synchronizedMap(new LinkedHashMap<>());
        private final List<CitedSource> toolSources = new CopyOnWriteArrayList<>();
        private final Map<String, String> mdc = MDC.getCopyOfContextMap();
        private final long startedAt = System.nanoTime();

        private Stream(ChatStreamListener listener) {
            this.listener = listener;
        }

        private void cancel() {
            closed.set(true);
            subscription.dispose();
        }

        private void addDocuments(List<Document> documents) {
            documents.forEach(document -> retrievedDocuments.putIfAbsent(document.getId(), document));
        }

        private void onResponse(ChatResponse response) {
            Generation generation = response.getResult();
            String text = generation == null ? null : generation.getOutput().getText();
            if (text != null && !text.isEmpty()) onToken(text);
        }

        private void onToken(String token) {
            if (closed.get()) return;
            try {
                listener.onToken(token);
            } catch (StreamAbortedException aborted) {
                cancel();
            }
        }

        private void onToolEvent(ToolEvent event) {
            if (closed.get()) return;
            listener.onToolCall(event);
        }

        private void onComplete() {
            if (!closed.compareAndSet(false, true)) return;
            ExternalCallLog.record(INTEGRATION, "chat.stream", startedAt, null);
            withMdc(() -> {
                try {
                    List<CitedSource> sources;
                    try {
                        sources = mergeSources(buildCitedSources(List.copyOf(retrievedDocuments.values())), toolSources);
                    } catch (RuntimeException error) {
                        listener.onError(error);
                        return;
                    }
                    listener.onComplete(sources);
                } finally {
                    subscription.dispose();
                }
            });
        }

        private void onError(Throwable error) {
            if (!closed.compareAndSet(false, true)) return;
            ExternalCallLog.record(INTEGRATION, "chat.stream", startedAt, error);
            withMdc(() -> {
                try {
                    listener.onError(error);
                } finally {
                    subscription.dispose();
                }
            });
        }

        private void withMdc(Runnable action) {
            if (mdc != null) MDC.setContextMap(mdc);
            try {
                action.run();
            } finally {
                MDC.clear();
            }
        }
    }
}

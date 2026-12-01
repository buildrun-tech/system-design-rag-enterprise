package tech.buildrun.notebooklm.config;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.session.EventFilter;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.session.advisor.SessionAdvisors;
import java.util.List;
import org.springframework.ai.rag.advisor.RetrievalAugmentationAdvisor;
import org.springframework.ai.rag.generation.augmentation.ContextualQueryAugmenter;
import org.springframework.ai.rag.preretrieval.query.transformation.CompressionQueryTransformer;
import org.springframework.ai.rag.preretrieval.query.transformation.RewriteQueryTransformer;
import org.springframework.ai.rag.retrieval.search.VectorStoreDocumentRetriever;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.ai.support.ToolCallbacks;
import tech.buildrun.notebooklm.adapter.out.ai.tool.DateTimeTools;
import tech.buildrun.notebooklm.adapter.out.ai.tool.EventingToolCallback;
import tech.buildrun.notebooklm.adapter.out.ai.tool.WebFetchTool;
import tech.buildrun.notebooklm.core.port.out.WebContentPort;

@Configuration
public class ChatClientConfig {

    private static final int RAG_TOP_K = 5;

    /** Tools só neste client: os builders dos transformers (clone) não precisam delas; EventingToolCallback publica start/end/error no listener SSE da request. */
    @Bean
    public ChatClient chatClient(ChatClient.Builder chatClientBuilder, WebContentPort webContentPort) {
        return chatClientBuilder
                .defaultToolCallbacks(EventingToolCallback.wrap(ToolCallbacks.from(new DateTimeTools(), new WebFetchTool(webContentPort))))
                .build();
    }

    private static final int MEMORY_LAST_N = 10;

    /** Memória por request (não no client default): quiz usa o mesmo client e não deve criar sessão. */
    @Bean("sessionMemoryAdvisors")
    public List<Advisor> sessionMemoryAdvisors(SessionService sessionService) {
        return SessionAdvisors.builder(sessionService)
                .memory(b -> b.eventFilter(EventFilter.lastN(MEMORY_LAST_N)))
                .build();
    }

    @Bean
    public CompressionQueryTransformer compressionQueryTransformer(ChatClient.Builder chatClientBuilder) {
        return CompressionQueryTransformer.builder()
                .chatClientBuilder(chatClientBuilder.clone())
                .build();
    }

    @Bean
    public RewriteQueryTransformer rewriteQueryTransformer(ChatClient.Builder chatClientBuilder) {
        return RewriteQueryTransformer.builder()
                .chatClientBuilder(chatClientBuilder.clone())
                .build();
    }

    @Bean
    public VectorStoreDocumentRetriever vectorStoreDocumentRetriever(VectorStore vectorStore,
            @Value("${rag.similarity-threshold:0.0}") double similarityThreshold) {
        return VectorStoreDocumentRetriever.builder()
                .vectorStore(vectorStore)
                .topK(RAG_TOP_K)
                .similarityThreshold(similarityThreshold)
                .build();
    }

    /** allowEmptyContext=true: responde sem grounding quando nenhum chunk é encontrado, em vez do padrão "fora da base de conhecimento". */
    @Bean
    public RetrievalAugmentationAdvisor retrievalAugmentationAdvisor(
            CompressionQueryTransformer compressionQueryTransformer,
            RewriteQueryTransformer rewriteQueryTransformer,
            VectorStoreDocumentRetriever vectorStoreDocumentRetriever) {

        return RetrievalAugmentationAdvisor.builder()
                .queryTransformers(compressionQueryTransformer, rewriteQueryTransformer)
                .documentRetriever(vectorStoreDocumentRetriever)
                .queryAugmenter(ContextualQueryAugmenter.builder().allowEmptyContext(true).build())
                .build();
    }
}

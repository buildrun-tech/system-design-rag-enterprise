package tech.buildrun.notebooklm.config;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.session.EventFilter;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.session.advisor.SessionAdvisors;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.ai.support.ToolCallbacks;
import tech.buildrun.notebooklm.adapter.out.ai.tool.DateTimeTools;
import tech.buildrun.notebooklm.adapter.out.ai.tool.EventingToolCallback;
import tech.buildrun.notebooklm.adapter.out.ai.tool.WebFetchTool;
import tech.buildrun.notebooklm.core.port.out.WebContentPort;

@Configuration
public class ChatClientConfig {

    /** Tools só neste client: search_kbs é registrada por request no adapter; EventingToolCallback publica start/end/error no listener SSE da request. */
    @Bean
    public ChatClient chatClient(ChatClient.Builder chatClientBuilder, WebContentPort webContentPort) {
        return chatClientBuilder
                .defaultToolCallbacks(EventingToolCallback.wrap(ToolCallbacks.from(new DateTimeTools(), new WebFetchTool(webContentPort))))
                .build();
    }

    /** ponytail: conta eventos, e um turno com busca tem 4 (user, tool call, tool, assistant); 20 mantém ~5 turnos. */
    private static final int MEMORY_LAST_N = 20;

    /** Memória por request (não no client default): quiz usa o mesmo client e não deve criar sessão. */
    @Bean("sessionMemoryAdvisors")
    public List<Advisor> sessionMemoryAdvisors(SessionService sessionService) {
        return SessionAdvisors.builder(sessionService)
                .memory(b -> b.eventFilter(EventFilter.lastN(MEMORY_LAST_N)))
                .build();
    }
}

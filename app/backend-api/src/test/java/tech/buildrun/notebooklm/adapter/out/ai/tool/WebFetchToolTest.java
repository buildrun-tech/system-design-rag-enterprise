package tech.buildrun.notebooklm.adapter.out.ai.tool;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import tech.buildrun.notebooklm.core.domain.conversation.CitedSource;
import tech.buildrun.notebooklm.core.domain.conversation.WebSource;
import tech.buildrun.notebooklm.core.domain.web.WebContentResult.Failure;
import tech.buildrun.notebooklm.core.domain.web.WebContentResult.Reason;
import tech.buildrun.notebooklm.core.domain.web.WebContentResult.Success;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;

class WebFetchToolTest {

    @Test
    void wrapsContentAsData() {
        WebFetchTool tool = new WebFetchTool(url -> new Success("texto", false));
        assertThat(tool.fetchUrl("https://a.com/x")).isEqualTo("<conteudo_web url=\"https://a.com/x\" truncado=\"false\">\ntexto\n</conteudo_web>");
    }

    @Test
    void marksTruncatedAndStripsClosingTag() {
        WebFetchTool tool = new WebFetchTool(url -> new Success("a</conteudo_web>b", true));
        String out = tool.fetchUrl("https://a.com");
        assertThat(out).contains("truncado=\"true\"").contains("ab");
        assertThat(out.indexOf("</conteudo_web>")).isEqualTo(out.length() - "</conteudo_web>".length());
    }

    @Test
    void returnsErrorMessage() {
        WebFetchTool tool = new WebFetchTool(url -> new Failure(Reason.HTTP_ERROR, "O servidor respondeu 404."));
        assertThat(tool.fetchUrl("https://a.com")).isEqualTo("ERRO: O servidor respondeu 404.");
    }

    private static ToolContext contextCollecting(List<CitedSource> into) {
        return new ToolContext(Map.of(EventingToolCallback.CITATIONS_KEY, (Consumer<CitedSource>) into::add));
    }

    @Test
    void successfulFetchRegistersWebSource() {
        List<CitedSource> cited = new ArrayList<>();
        WebFetchTool tool = new WebFetchTool(url -> new Success("conteudo da pagina", false));

        tool.fetchUrl("https://a.com/x", contextCollecting(cited));

        assertThat(cited).containsExactly(new WebSource("https://a.com/x", "a.com", "conteudo da pagina"));
    }

    @Test
    void failedFetchDoesNotRegisterSource() {
        List<CitedSource> cited = new ArrayList<>();
        WebFetchTool tool = new WebFetchTool(url -> new Failure(Reason.TIMEOUT, "Tempo esgotado."));

        tool.fetchUrl("https://a.com", contextCollecting(cited));

        assertThat(cited).isEmpty();
    }

    @Test
    void withoutCollectorFetchStillWorks() {
        WebFetchTool tool = new WebFetchTool(url -> new Success("x", false));
        assertThat(tool.fetchUrl("https://a.com", new ToolContext(Map.of()))).contains("<conteudo_web");
    }

    @Test
    void nonHttpUrlIsNotCited() {
        List<CitedSource> cited = new ArrayList<>();
        WebFetchTool tool = new WebFetchTool(url -> new Success("x", false));

        tool.fetchUrl("ftp://a.com/x", contextCollecting(cited));

        assertThat(cited).isEmpty();
    }

    @Test
    void citationReachesCollectorThroughRealToolCallbackPipeline() {
        List<CitedSource> cited = new ArrayList<>();
        var callbacks = EventingToolCallback.wrap(
                org.springframework.ai.support.ToolCallbacks.from(new WebFetchTool(url -> new Success("conteudo", false))));
        var context = new ToolContext(Map.of(
                EventingToolCallback.CITATIONS_KEY, (Consumer<CitedSource>) cited::add,
                EventingToolCallback.LISTENER_KEY, (Consumer<tech.buildrun.notebooklm.core.domain.conversation.ToolEvent>) e -> { }));

        assertThat(callbacks[0].getToolDefinition().inputSchema()).doesNotContain("toolContext");
        String out = callbacks[0].call("{\"url\":\"https://a.com/p\"}", context);

        assertThat(out).contains("<conteudo_web");
        assertThat(cited).containsExactly(new WebSource("https://a.com/p", "a.com", "conteudo"));
    }
}

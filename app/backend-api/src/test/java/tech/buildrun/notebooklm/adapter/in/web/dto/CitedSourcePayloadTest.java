package tech.buildrun.notebooklm.adapter.in.web.dto;

import org.junit.jupiter.api.Test;
import tech.buildrun.notebooklm.core.domain.conversation.CitedChunk;
import tech.buildrun.notebooklm.core.domain.conversation.DocumentSource;
import tech.buildrun.notebooklm.core.domain.conversation.WebSource;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class CitedSourcePayloadTest {

    @Test
    void documentKeepsLegacyFieldsAndGainsType() {
        UUID id = UUID.randomUUID();
        var payload = CitedSourcePayload.from(new DocumentSource(id, "a.pdf", List.of(new CitedChunk(2, "t"))));
        assertThat(payload).containsEntry("type", "document").containsEntry("sourceId", id).containsEntry("name", "a.pdf");
        assertThat(payload.get("chunks")).isEqualTo(List.of(new CitedChunk(2, "t")));
    }

    @Test
    void webHasUrlTitleSnippet() {
        var payload = CitedSourcePayload.from(new WebSource("https://a.com", "A", "s"));
        assertThat(payload).containsEntry("type", "web").containsEntry("url", "https://a.com")
                .containsEntry("title", "A").containsEntry("snippet", "s");
    }

    @Test
    void webSourceRejectsNonHttpSchemes() {
        assertThat(WebSource.of("javascript:alert(1)", "x", "y")).isEmpty();
        assertThat(WebSource.of("ftp://a.com/f", "x", "y")).isEmpty();
        assertThat(WebSource.of("not a url", "x", "y")).isEmpty();
        assertThat(WebSource.of("https://a.com/p", " ", "y")).get().extracting("title").isEqualTo("a.com");
    }
}

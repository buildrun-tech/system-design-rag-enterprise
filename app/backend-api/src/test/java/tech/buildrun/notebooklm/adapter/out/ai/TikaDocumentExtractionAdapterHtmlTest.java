package tech.buildrun.notebooklm.adapter.out.ai;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class TikaDocumentExtractionAdapterHtmlTest {

    @Test
    void keepsAccentsOfIso88591PageWithoutDeclaredCharset() {
        byte[] html = "<html><body><p>A ingestão da página não perdeu a acentuação. Informação é coração.</p></body></html>"
                .getBytes(StandardCharsets.ISO_8859_1);

        var chunks = new TikaDocumentExtractionAdapter()
                .extractAndSplit(new ByteArrayInputStream(html), "example.com/pagina");

        assertThat(chunks).singleElement()
                .satisfies(chunk -> assertThat(chunk.text()).contains("ingestão", "acentuação", "coração")
                        .doesNotContain("<p>"));
    }
}

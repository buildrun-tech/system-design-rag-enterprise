package tech.buildrun.notebooklm.adapter.out.web;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tech.buildrun.notebooklm.core.domain.exception.SourceIngestionException;
import tech.buildrun.notebooklm.core.domain.source.SourceErrorCode;
import tech.buildrun.notebooklm.core.domain.web.WebContentResult;
import tech.buildrun.notebooklm.core.domain.web.WebContentResult.Failure;
import tech.buildrun.notebooklm.core.domain.web.WebContentResult.Reason;
import tech.buildrun.notebooklm.core.domain.web.WebContentResult.Success;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HttpWebContentAdapterTest {

    private HttpServer server;
    private HttpWebContentAdapter adapter;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.start();
        UrlGuard guard = new UrlGuard(a -> a.getHostAddress().equals("127.0.0.2"));
        adapter = new HttpWebContentAdapter(guard, Duration.ofSeconds(2), Duration.ofMillis(500));
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private String url(String path) {
        return "http://127.0.0.1:" + server.getAddress().getPort() + path;
    }

    private void serve(String path, int status, String contentType, byte[] body) {
        server.createContext(path, ex -> {
            if (contentType != null) ex.getResponseHeaders().add("Content-Type", contentType);
            ex.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
            if (body.length > 0) ex.getResponseBody().write(body);
            ex.close();
        });
    }

    private void serve(String path, String contentType, String body) {
        serve(path, 200, contentType, body.getBytes(StandardCharsets.UTF_8));
    }

    private void redirect(String path, String location) {
        server.createContext(path, ex -> {
            ex.getResponseHeaders().add("Location", location);
            ex.sendResponseHeaders(302, -1);
            ex.close();
        });
    }

    private static Reason reasonOf(WebContentResult result) {
        assertThat(result).isInstanceOf(Failure.class);
        return ((Failure) result).reason();
    }

    @Test
    void readsHtmlAsText() {
        serve("/p", "text/html; charset=utf-8", "<html><body><h1>Titulo</h1><p>Paragrafo</p></body></html>");
        WebContentResult result = adapter.fetch(url("/p"));
        assertThat(result).isInstanceOf(Success.class);
        assertThat(((Success) result).content()).contains("Titulo").contains("Paragrafo").doesNotContain("<h1>");
        assertThat(((Success) result).truncated()).isFalse();
    }

    @Test
    void readsMarkdownAsIs() {
        serve("/m", "text/markdown", "# Ola\n\ntexto");
        assertThat(adapter.fetch(url("/m"))).isEqualTo(new Success("# Ola\n\ntexto", false));
    }

    @Test
    void truncatesLongText() {
        serve("/long", "text/plain", "a".repeat(25_000));
        Success success = (Success) adapter.fetch(url("/long"));
        assertThat(success.content()).hasSize(HttpWebContentAdapter.MAX_CHARS);
        assertThat(success.truncated()).isTrue();
    }

    @Test
    void followsRedirectToAllowedHost() {
        serve("/dest", "text/plain", "chegou");
        redirect("/r", "/dest");
        assertThat(adapter.fetch(url("/r"))).isEqualTo(new Success("chegou", false));
    }

    @Test
    void blocksRedirectToBlockedHost() {
        redirect("/r", "http://127.0.0.2:" + server.getAddress().getPort() + "/x");
        assertThat(reasonOf(adapter.fetch(url("/r")))).isEqualTo(Reason.BLOCKED_HOST);
    }

    @Test
    void failsOnRedirectLoop() {
        redirect("/loop", "/loop");
        assertThat(reasonOf(adapter.fetch(url("/loop")))).isEqualTo(Reason.NETWORK_ERROR);
    }

    @Test
    void mapsHttpErrors() {
        serve("/nf", 404, "text/html", "x".getBytes(StandardCharsets.UTF_8));
        serve("/boom", 500, "text/html", "x".getBytes(StandardCharsets.UTF_8));
        Failure notFound = (Failure) adapter.fetch(url("/nf"));
        assertThat(notFound.reason()).isEqualTo(Reason.HTTP_ERROR);
        assertThat(notFound.message()).contains("404");
        assertThat(((Failure) adapter.fetch(url("/boom"))).message()).contains("500");
    }

    @Test
    void rejectsUnsupportedContentType() {
        serve("/img", "image/png", "bytes");
        Failure failure = (Failure) adapter.fetch(url("/img"));
        assertThat(failure.reason()).isEqualTo(Reason.UNSUPPORTED_TYPE);
        assertThat(failure.message()).contains("image/png");
    }

    @Test
    void rejectsMissingContentType() {
        serve("/none", 200, null, "abc".getBytes(StandardCharsets.UTF_8));
        assertThat(reasonOf(adapter.fetch(url("/none")))).isEqualTo(Reason.UNSUPPORTED_TYPE);
    }

    @Test
    void rejectsBodyOverLimit() {
        serve("/big", 200, "text/plain", new byte[HttpWebContentAdapter.MAX_BYTES + 1]);
        assertThat(reasonOf(adapter.fetch(url("/big")))).isEqualTo(Reason.TOO_LARGE);
    }

    @Test
    void rejectsEmptyText() {
        serve("/empty", "text/html", "<html><body><script>var a=1;</script></body></html>");
        assertThat(reasonOf(adapter.fetch(url("/empty")))).isEqualTo(Reason.EMPTY_CONTENT);
    }

    @Test
    void mapsTimeout() {
        server.createContext("/slow", ex -> {
            try {
                Thread.sleep(1500);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            ex.close();
        });
        assertThat(reasonOf(adapter.fetch(url("/slow")))).isEqualTo(Reason.TIMEOUT);
    }

    @Test
    void mapsConnectionRefused() {
        int port = server.getAddress().getPort();
        server.stop(0);
        assertThat(reasonOf(adapter.fetch("http://127.0.0.1:" + port + "/"))).isEqualTo(Reason.NETWORK_ERROR);
    }

    @Test
    void rejectsInvalidUrls() {
        assertThat(reasonOf(adapter.fetch(null))).isEqualTo(Reason.INVALID_URL);
        assertThat(reasonOf(adapter.fetch("  "))).isEqualTo(Reason.INVALID_URL);
        assertThat(reasonOf(adapter.fetch("ht tp://x"))).isEqualTo(Reason.INVALID_URL);
        assertThat(reasonOf(adapter.fetch("file:///etc/passwd"))).isEqualTo(Reason.INVALID_URL);
    }

    private HttpWebContentAdapter downloader() {
        UrlGuard guard = new UrlGuard(a -> a.getHostAddress().equals("127.0.0.2"));
        return new HttpWebContentAdapter(guard, Duration.ofSeconds(2), Duration.ofMillis(500), false);
    }

    private void assertDownloadFails(String target, SourceErrorCode code) {
        assertThatThrownBy(() -> downloader().download(target))
                .isInstanceOfSatisfying(SourceIngestionException.class, e -> assertThat(e.code()).isEqualTo(code));
    }

    @Test
    void downloadReturnsRawBytes() {
        serve("/raw", "text/html", "<p>bruto</p>");
        assertThat(downloader().download(url("/raw")).content()).asString().isEqualTo("<p>bruto</p>");
    }

    @Test
    void downloadExtractsPageTitle() {
        serve("/t", "text/html; charset=utf-8",
                "<html><head><title>Guia de ingestão</title></head><body>x</body></html>");
        serve("/sem", "text/plain", "só texto");

        assertThat(downloader().download(url("/t")).title()).isEqualTo("Guia de ingestão");
        assertThat(downloader().download(url("/sem")).title()).isNull();
    }

    @Test
    void downloadMapsFailuresToErrorCodes() {
        serve("/404", 404, "text/html", new byte[0]);
        serve("/503", 503, "text/html", new byte[0]);
        serve("/403", 403, "text/html", new byte[0]);
        serve("/pdf", "application/pdf", "%PDF");
        serve("/big", 200, "text/html", new byte[HttpWebContentAdapter.MAX_DOWNLOAD_BYTES + 1]);
        redirect("/blocked", "http://127.0.0.2/x");

        assertDownloadFails(url("/404"), SourceErrorCode.PAGE_NOT_FOUND);
        assertDownloadFails(url("/503"), SourceErrorCode.PAGE_UNAVAILABLE);
        assertDownloadFails(url("/403"), SourceErrorCode.ACCESS_DENIED);
        assertDownloadFails(url("/pdf"), SourceErrorCode.UNSUPPORTED_CONTENT);
        assertDownloadFails(url("/big"), SourceErrorCode.CONTENT_TOO_LARGE);
        assertDownloadFails(url("/blocked"), SourceErrorCode.BLOCKED_URL);
        assertDownloadFails("http://host-que-nao-existe.invalid/", SourceErrorCode.INVALID_URL);
    }

    @Test
    void downloadRequiresHttpsByDefault() {
        assertThatThrownBy(() -> adapter.download(url("/raw")))
                .isInstanceOfSatisfying(SourceIngestionException.class,
                        e -> assertThat(e.code()).isEqualTo(SourceErrorCode.INVALID_URL));
    }
}

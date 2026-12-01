package tech.buildrun.notebooklm.adapter.out.web;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tech.buildrun.notebooklm.core.domain.web.WebContentResult.Reason;

import java.net.URI;

import static org.assertj.core.api.Assertions.assertThat;

class UrlGuardTest {

    private final UrlGuard guard = new UrlGuard();

    @ParameterizedTest
    @ValueSource(strings = {
            "http://localhost/x", "http://app.localhost/x", "http://db.internal/x", "http://printer.local/x",
            "http://127.0.0.1/x", "http://10.0.0.5/x", "http://172.16.0.1/x", "http://192.168.1.1/x",
            "http://169.254.169.254/latest/meta-data", "http://0.0.0.0/x", "http://[::1]/x", "http://[fc00::1]/x",
            "http://[::ffff:10.0.0.1]/x"})
    void blocksInternalDestinations(String url) {
        assertThat(guard.check(URI.create(url))).hasValueSatisfying(f -> assertThat(f.reason()).isEqualTo(Reason.BLOCKED_HOST));
    }

    @ParameterizedTest
    @ValueSource(strings = {"file:///etc/passwd", "ftp://example.com/x", "gopher://example.com"})
    void blocksNonHttpSchemes(String url) {
        assertThat(guard.check(URI.create(url))).hasValueSatisfying(f -> assertThat(f.reason()).isEqualTo(Reason.INVALID_URL));
    }

    @Test
    void blocksMissingHost() {
        assertThat(guard.check(URI.create("http:///x"))).hasValueSatisfying(f -> assertThat(f.reason()).isEqualTo(Reason.INVALID_URL));
    }

    @Test
    void allowsPublicAddress() {
        assertThat(guard.check(URI.create("http://93.184.216.34/x"))).isEmpty();
    }
}

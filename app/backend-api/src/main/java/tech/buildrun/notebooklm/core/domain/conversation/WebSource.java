package tech.buildrun.notebooklm.core.domain.conversation;

import java.net.URI;
import java.util.Optional;

public record WebSource(String url, String title, String snippet) implements CitedSource {

    /** Só http/https vira fonte; qualquer outra coisa (ou URL inválida) é descartada. */
    public static Optional<WebSource> of(String url, String title, String snippet) {
        try {
            URI uri = URI.create(url.strip());
            String scheme = uri.getScheme();
            if (uri.getHost() == null || scheme == null
                    || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))) {
                return Optional.empty();
            }
            String host = uri.getHost();
            return Optional.of(new WebSource(uri.toString(), title == null || title.isBlank() ? host : title,
                    snippet == null ? "" : snippet));
        } catch (RuntimeException invalid) {
            return Optional.empty();
        }
    }
}

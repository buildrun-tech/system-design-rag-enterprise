package tech.buildrun.notebooklm.adapter.out.web;

import org.apache.tika.exception.TikaException;
import org.apache.tika.io.TikaInputStream;
import org.apache.tika.metadata.Metadata;
import org.apache.tika.metadata.TikaCoreProperties;
import org.apache.tika.parser.AutoDetectParser;
import org.apache.tika.parser.ParseContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.tika.TikaDocumentReader;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;
import tech.buildrun.notebooklm.core.domain.exception.SourceIngestionException;
import tech.buildrun.notebooklm.core.domain.source.SourceErrorCode;
import tech.buildrun.notebooklm.core.domain.web.WebContentResult;
import tech.buildrun.notebooklm.core.domain.web.WebPage;
import tech.buildrun.notebooklm.core.domain.web.WebContentResult.Failure;
import tech.buildrun.notebooklm.core.domain.web.WebContentResult.Reason;
import tech.buildrun.notebooklm.core.domain.web.WebContentResult.Success;
import tech.buildrun.notebooklm.core.port.out.WebContentPort;
import tech.buildrun.notebooklm.core.port.out.WebPagePort;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;
import java.util.Set;

/**
 * Busca conteúdo web com redirects manuais e limites de tempo, bytes e caracteres.
 * ponytail: o read timeout cobre a chegada dos headers; um corpo enviado a conta-gotas não é interrompido.
 */
@Component
public class HttpWebContentAdapter implements WebContentPort, WebPagePort {

    private static final Logger logger = LoggerFactory.getLogger(HttpWebContentAdapter.class);

    static final int MAX_REDIRECTS = 3;
    static final int MAX_BYTES = 1024 * 1024;
    static final int MAX_CHARS = 20_000;
    static final int MAX_DOWNLOAD_BYTES = 5 * 1024 * 1024;
    private static final Set<String> PAGE_TYPES = Set.of("text/html", "application/xhtml+xml", "text/plain", "text/markdown");
    private static final Set<Integer> REDIRECTS = Set.of(301, 302, 303, 307, 308);
    private static final Set<String> TEXT_TYPES = Set.of("text/plain", "text/markdown", "application/json");

    private record Step(URI next, WebContentResult result) {}

    private record Page(URI next, byte[] body) {}

    private final UrlGuard guard;
    private final RestClient client;
    private final boolean httpsOnly;

    @Autowired
    public HttpWebContentAdapter(UrlGuard guard) {
        this(guard, Duration.ofSeconds(3), Duration.ofSeconds(10));
    }

    HttpWebContentAdapter(UrlGuard guard, Duration connectTimeout, Duration readTimeout) {
        this(guard, connectTimeout, readTimeout, true);
    }

    HttpWebContentAdapter(UrlGuard guard, Duration connectTimeout, Duration readTimeout, boolean httpsOnly) {
        this.guard = guard;
        this.httpsOnly = httpsOnly;
        HttpClient httpClient = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).connectTimeout(connectTimeout).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(readTimeout);
        this.client = RestClient.builder().requestFactory(factory)
                .defaultHeader(HttpHeaders.USER_AGENT, "NotebookLM-Agent/1.0")
                .defaultHeader(HttpHeaders.ACCEPT, "text/html,text/markdown,text/plain,application/json;q=0.9,*/*;q=0.1")
                .build();
    }

    @Override
    public WebContentResult fetch(String url) {
        WebContentResult result = doFetch(url);
        if (result instanceof Failure failure) logger.info("web fetch falhou reason={}", failure.reason());
        return result;
    }

    @Override
    public WebPage download(String url) {
        URI uri;
        try {
            uri = new URI(url);
        } catch (java.net.URISyntaxException e) {
            throw new SourceIngestionException(SourceErrorCode.INVALID_URL, e);
        }
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            if (httpsOnly && !"https".equalsIgnoreCase(uri.getScheme())) {
                throw new SourceIngestionException(SourceErrorCode.INVALID_URL);
            }
            Optional<Failure> blocked = guard.check(uri);
            if (blocked.isPresent()) {
                throw new SourceIngestionException(blocked.get().reason() == Reason.BLOCKED_HOST
                        ? SourceErrorCode.BLOCKED_URL : SourceErrorCode.INVALID_URL);
            }
            Page page;
            try {
                page = get(uri);
            } catch (ResourceAccessException e) {
                throw new SourceIngestionException(SourceErrorCode.PAGE_UNAVAILABLE, e);
            }
            if (page.body() != null) return new WebPage(page.body(), titleOf(page.body()));
            uri = page.next();
        }
        throw new SourceIngestionException(SourceErrorCode.INVALID_URL);
    }

    private static String titleOf(byte[] bytes) {
        Metadata metadata = new Metadata();
        try (TikaInputStream input = TikaInputStream.get(bytes)) {
            new AutoDetectParser().parse(input, new DefaultHandler(), metadata, new ParseContext());
        } catch (IOException | SAXException | TikaException e) {
            logger.info("título da página não extraído: {}", e.getClass().getSimpleName());
        }
        return metadata.get(TikaCoreProperties.TITLE);
    }

    private Page get(URI uri) {
        return client.get().uri(uri).exchange((request, response) -> {
            int status = response.getStatusCode().value();
            if (REDIRECTS.contains(status)) {
                String location = response.getHeaders().getFirst(HttpHeaders.LOCATION);
                if (location == null || location.isBlank()) throw new SourceIngestionException(SourceErrorCode.INVALID_URL);
                try {
                    return new Page(uri.resolve(location.strip()), null);
                } catch (IllegalArgumentException e) {
                    throw new SourceIngestionException(SourceErrorCode.INVALID_URL, e);
                }
            }
            if (response.getStatusCode().isError()) throw new SourceIngestionException(errorCodeFor(status));
            MediaType type = response.getHeaders().getContentType();
            if (type == null || !PAGE_TYPES.contains(type.getType() + "/" + type.getSubtype())) {
                throw new SourceIngestionException(SourceErrorCode.UNSUPPORTED_CONTENT);
            }
            byte[] bytes = response.getBody().readNBytes(MAX_DOWNLOAD_BYTES + 1);
            if (bytes.length > MAX_DOWNLOAD_BYTES) throw new SourceIngestionException(SourceErrorCode.CONTENT_TOO_LARGE);
            if (bytes.length == 0) throw new SourceIngestionException(SourceErrorCode.NO_READABLE_CONTENT);
            return new Page(null, bytes);
        });
    }

    private static SourceErrorCode errorCodeFor(int status) {
        return switch (status) {
            case 404, 410 -> SourceErrorCode.PAGE_NOT_FOUND;
            case 408, 429 -> SourceErrorCode.PAGE_UNAVAILABLE;
            default -> status >= 500 ? SourceErrorCode.PAGE_UNAVAILABLE : SourceErrorCode.ACCESS_DENIED;
        };
    }

    private WebContentResult doFetch(String url) {
        URI uri;
        try {
            if (url == null || url.isBlank()) return failure(Reason.INVALID_URL, "A URL é inválida: está vazia.");
            uri = new URI(url.strip());
        } catch (java.net.URISyntaxException e) {
            return failure(Reason.INVALID_URL, "A URL é inválida.");
        }
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            Optional<Failure> blocked = guard.check(uri);
            if (blocked.isPresent()) return blocked.get();
            Step step;
            try {
                step = call(uri);
            } catch (RuntimeException e) {
                return mapError(e);
            }
            if (step.result() != null) return step.result();
            uri = step.next();
        }
        return failure(Reason.NETWORK_ERROR, "A URL redireciona vezes demais (mais de " + MAX_REDIRECTS + ").");
    }

    private Step call(URI uri) {
        return client.get().uri(uri).exchange((request, response) -> {
            HttpStatusCode status = response.getStatusCode();
            HttpHeaders headers = response.getHeaders();
            if (REDIRECTS.contains(status.value())) {
                String location = headers.getFirst(HttpHeaders.LOCATION);
                if (location == null || location.isBlank()) {
                    return new Step(null, failure(Reason.HTTP_ERROR, "O servidor redirecionou sem informar o destino."));
                }
                try {
                    return new Step(uri.resolve(location.strip()), null);
                } catch (IllegalArgumentException e) {
                    return new Step(null, failure(Reason.HTTP_ERROR, "O servidor redirecionou para uma URL inválida."));
                }
            }
            if (status.isError()) return new Step(null, httpError(status.value()));
            return new Step(null, readBody(headers, response.getBody()));
        });
    }

    private WebContentResult readBody(HttpHeaders headers, java.io.InputStream body) throws IOException {
        MediaType type = headers.getContentType();
        String mime = type == null ? "desconhecido" : type.getType() + "/" + type.getSubtype();
        boolean html = mime.equals("text/html") || mime.equals("application/xhtml+xml");
        if (!html && !TEXT_TYPES.contains(mime)) {
            return failure(Reason.UNSUPPORTED_TYPE, "O tipo de conteúdo '" + mime + "' não é suportado (só HTML, Markdown, texto e JSON).");
        }
        byte[] bytes = body.readNBytes(MAX_BYTES + 1);
        if (bytes.length > MAX_BYTES) {
            return failure(Reason.TOO_LARGE, "O conteúdo é grande demais (limite de 1 MB).");
        }
        String text;
        if (html) {
            try {
                text = new TikaDocumentReader(new ByteArrayResource(bytes)).get().stream()
                        .map(Document::getText).reduce("", String::concat);
            } catch (RuntimeException e) {
                return failure(Reason.EMPTY_CONTENT, "Não foi possível extrair texto legível da página.");
            }
        } else {
            Charset charset = type != null && type.getCharset() != null ? type.getCharset() : StandardCharsets.UTF_8;
            text = new String(bytes, charset);
        }
        text = text.strip();
        if (text.isEmpty()) {
            return failure(Reason.EMPTY_CONTENT, "A página não tem texto legível (pode ser renderizada por JavaScript).");
        }
        boolean truncated = text.length() > MAX_CHARS;
        return new Success(truncated ? text.substring(0, MAX_CHARS) : text, truncated);
    }

    private static WebContentResult httpError(int status) {
        String detail = switch (status) {
            case 401, 403 -> "acesso negado";
            case 404 -> "página não encontrada";
            case 410 -> "página removida";
            case 429 -> "muitas requisições";
            default -> status >= 500 ? "erro no servidor" : "requisição recusada";
        };
        return failure(Reason.HTTP_ERROR, "O servidor respondeu " + status + " (" + detail + ").");
    }

    private static WebContentResult mapError(RuntimeException e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof HttpTimeoutException || t instanceof java.net.SocketTimeoutException) {
                return failure(Reason.TIMEOUT, "O servidor demorou demais para responder.");
            }
        }
        if (e.getCause() instanceof IOException) {
            return failure(Reason.NETWORK_ERROR, "Não foi possível acessar o servidor.");
        }
        return failure(Reason.NETWORK_ERROR, "Falha inesperada ao buscar a página.");
    }

    private static Failure failure(Reason reason, String message) {
        return new Failure(reason, message);
    }
}

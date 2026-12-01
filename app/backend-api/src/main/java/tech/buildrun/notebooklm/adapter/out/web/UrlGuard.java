package tech.buildrun.notebooklm.adapter.out.web;

import org.springframework.stereotype.Component;
import tech.buildrun.notebooklm.core.domain.web.WebContentResult.Failure;
import tech.buildrun.notebooklm.core.domain.web.WebContentResult.Reason;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Denylist contra SSRF: scheme, nomes internos e IPs resolvidos.
 * ponytail: valida o IP no DNS e a conexão resolve de novo (DNS rebinding possível); conectar no IP validado se o risco justificar.
 */
@Component
public class UrlGuard {

    private static final String NOT_ALLOWED = "O destino da URL não é permitido (endereço interno ou local).";

    private final Predicate<InetAddress> blocked;

    public UrlGuard() {
        this(UrlGuard::isInternal);
    }

    UrlGuard(Predicate<InetAddress> blocked) {
        this.blocked = blocked;
    }

    public Optional<Failure> check(URI uri) {
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("http") && !scheme.equals("https")) {
            return fail(Reason.INVALID_URL, "Só URLs http e https são suportadas.");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            return fail(Reason.INVALID_URL, "A URL é inválida: host ausente.");
        }
        String name = host.toLowerCase(Locale.ROOT);
        if (name.equals("localhost") || name.endsWith(".localhost") || name.endsWith(".internal") || name.endsWith(".local")) {
            return fail(Reason.BLOCKED_HOST, NOT_ALLOWED);
        }
        InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(host);
        } catch (UnknownHostException e) {
            return fail(Reason.NETWORK_ERROR, "Não foi possível encontrar o servidor '" + host + "'.");
        }
        for (InetAddress address : addresses) {
            if (blocked.test(address)) return fail(Reason.BLOCKED_HOST, NOT_ALLOWED);
        }
        return Optional.empty();
    }

    static boolean isInternal(InetAddress a) {
        return a.isLoopbackAddress() || a.isAnyLocalAddress() || a.isSiteLocalAddress() || a.isLinkLocalAddress()
                || a.isMulticastAddress() || (a instanceof Inet6Address && (a.getAddress()[0] & 0xFE) == 0xFC);
    }

    private static Optional<Failure> fail(Reason reason, String message) {
        return Optional.of(new Failure(reason, message));
    }
}

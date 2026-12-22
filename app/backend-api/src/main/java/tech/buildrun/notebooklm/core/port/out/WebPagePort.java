package tech.buildrun.notebooklm.core.port.out;

import tech.buildrun.notebooklm.core.domain.web.WebPage;

public interface WebPagePort {

    /** Falha com {@code SourceIngestionException}. */
    WebPage download(String url);
}

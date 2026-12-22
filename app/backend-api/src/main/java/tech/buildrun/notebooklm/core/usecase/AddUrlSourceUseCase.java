package tech.buildrun.notebooklm.core.usecase;

import tech.buildrun.notebooklm.core.domain.exception.InvalidSourceUrlException;
import tech.buildrun.notebooklm.core.domain.exception.NotebookNotFoundException;
import tech.buildrun.notebooklm.core.domain.source.IngestionRequest;
import tech.buildrun.notebooklm.core.domain.source.Source;
import tech.buildrun.notebooklm.core.domain.source.SourceType;
import tech.buildrun.notebooklm.core.port.in.AddUrlSourceCommand;
import tech.buildrun.notebooklm.core.port.in.AddUrlSourcePort;
import tech.buildrun.notebooklm.core.port.out.IngestionQueuePort;
import tech.buildrun.notebooklm.core.port.out.persistence.NotebookRepositoryPort;
import tech.buildrun.notebooklm.core.port.out.persistence.SourceRepositoryPort;

import java.net.URI;
import java.net.URISyntaxException;

public class AddUrlSourceUseCase implements AddUrlSourcePort {

    private static final int MAX_URL_LENGTH = 2048;

    private final SourceRepositoryPort sourceRepository;
    private final NotebookRepositoryPort notebookRepository;
    private final IngestionQueuePort ingestionQueue;

    public AddUrlSourceUseCase(SourceRepositoryPort sourceRepository, NotebookRepositoryPort notebookRepository,
                               IngestionQueuePort ingestionQueue) {
        this.sourceRepository = sourceRepository;
        this.notebookRepository = notebookRepository;
        this.ingestionQueue = ingestionQueue;
    }

    @Override
    public Source add(AddUrlSourceCommand command) {
        notebookRepository.findByIdAndOwnerId(command.notebookId(), command.ownerId())
                .orElseThrow(NotebookNotFoundException::new);

        URI uri = parse(command.url());
        String name = command.name() == null || command.name().isBlank()
                ? Source.defaultUrlName(uri)
                : Source.truncateName(command.name().strip());

        Source source = sourceRepository.save(
                Source.create(command.notebookId(), name, SourceType.URL, null, uri.toString()));
        ingestionQueue.enqueue(new IngestionRequest(source.id(), command.ownerId()));
        return source;
    }

    private static URI parse(String url) {
        if (url == null || url.isBlank() || url.length() > MAX_URL_LENGTH) {
            throw new InvalidSourceUrlException();
        }
        try {
            URI uri = new URI(url.strip());
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null) {
                throw new InvalidSourceUrlException();
            }
            return uri;
        } catch (URISyntaxException e) {
            throw new InvalidSourceUrlException();
        }
    }
}

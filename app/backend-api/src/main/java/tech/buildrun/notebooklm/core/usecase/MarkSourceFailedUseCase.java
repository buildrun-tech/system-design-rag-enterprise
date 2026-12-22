package tech.buildrun.notebooklm.core.usecase;

import tech.buildrun.notebooklm.core.domain.source.SourceErrorCode;
import tech.buildrun.notebooklm.core.port.in.MarkSourceFailedPort;
import tech.buildrun.notebooklm.core.port.out.persistence.SourceRepositoryPort;

import java.util.UUID;

public class MarkSourceFailedUseCase implements MarkSourceFailedPort {

    private final SourceRepositoryPort sourceRepository;

    public MarkSourceFailedUseCase(SourceRepositoryPort sourceRepository) {
        this.sourceRepository = sourceRepository;
    }

    @Override
    public void markFailed(UUID sourceId, SourceErrorCode code) {
        sourceRepository.findById(sourceId).filter(source -> !source.isReady()).ifPresent(source -> {
            source.markFailed(code);
            sourceRepository.save(source);
        });
    }
}

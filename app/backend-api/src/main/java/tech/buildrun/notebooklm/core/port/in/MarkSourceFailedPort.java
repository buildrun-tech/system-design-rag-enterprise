package tech.buildrun.notebooklm.core.port.in;

import tech.buildrun.notebooklm.core.domain.source.SourceErrorCode;

import java.util.UUID;

public interface MarkSourceFailedPort {

    void markFailed(UUID sourceId, SourceErrorCode code);
}

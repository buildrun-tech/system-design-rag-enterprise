package tech.buildrun.notebooklm.core.domain.exception;

import tech.buildrun.notebooklm.core.domain.source.SourceErrorCode;

public class SourceIngestionException extends RuntimeException {

    private final SourceErrorCode code;

    public SourceIngestionException(SourceErrorCode code) {
        this(code, null);
    }

    public SourceIngestionException(SourceErrorCode code, Throwable cause) {
        super(code.name(), cause);
        this.code = code;
    }

    public SourceErrorCode code() {
        return code;
    }
}

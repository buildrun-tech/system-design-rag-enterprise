package tech.buildrun.notebooklm.core.domain.exception;

public class InvalidSourceUrlException extends RuntimeException {

    public InvalidSourceUrlException() {
        super("Informe um link https válido.");
    }
}

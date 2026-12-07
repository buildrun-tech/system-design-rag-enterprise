package tech.buildrun.notebooklm.core.domain.web;

public sealed interface WebContentResult {

    enum Reason {
        INVALID_URL, BLOCKED_HOST, TIMEOUT, HTTP_ERROR, UNSUPPORTED_TYPE, TOO_LARGE, EMPTY_CONTENT, NETWORK_ERROR
    }

    record Success(String content, boolean truncated) implements WebContentResult {}

    record Failure(Reason reason, String message) implements WebContentResult {}
}

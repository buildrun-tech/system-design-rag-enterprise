package tech.buildrun.notebooklm.core.port.in;

import java.util.UUID;

public record AddUrlSourceCommand(UUID notebookId, UUID ownerId, String url, String name) {
}

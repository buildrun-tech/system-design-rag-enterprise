package tech.buildrun.notebooklm.core.port.out.ai;

import java.util.List;
import java.util.UUID;

public interface ChatCompletionPort {

    void stream(UUID conversationId, String question, List<UUID> sourceIds, ChatStreamListener listener);
}

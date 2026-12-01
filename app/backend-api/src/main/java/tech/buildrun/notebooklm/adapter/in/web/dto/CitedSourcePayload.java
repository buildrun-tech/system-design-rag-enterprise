package tech.buildrun.notebooklm.adapter.in.web.dto;

import tech.buildrun.notebooklm.core.domain.conversation.CitedSource;
import tech.buildrun.notebooklm.core.domain.conversation.DocumentSource;
import tech.buildrun.notebooklm.core.domain.conversation.WebSource;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Serialização de fontes para REST/SSE: item com `type` (document|web); campos de document inalterados. */
public final class CitedSourcePayload {

    private CitedSourcePayload() {
    }

    public static List<Map<String, Object>> from(List<CitedSource> sources) {
        return sources.stream().map(CitedSourcePayload::from).toList();
    }

    public static Map<String, Object> from(CitedSource source) {
        Map<String, Object> payload = new LinkedHashMap<>();
        switch (source) {
            case DocumentSource document -> {
                payload.put("type", "document");
                payload.put("sourceId", document.sourceId());
                payload.put("name", document.name());
                payload.put("chunks", document.chunks());
            }
            case WebSource web -> {
                payload.put("type", "web");
                payload.put("url", web.url());
                payload.put("title", web.title());
                payload.put("snippet", web.snippet());
            }
        }
        return payload;
    }
}

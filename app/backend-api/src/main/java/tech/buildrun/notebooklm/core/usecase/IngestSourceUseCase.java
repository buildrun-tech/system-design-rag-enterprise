package tech.buildrun.notebooklm.core.usecase;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.buildrun.notebooklm.core.domain.exception.SourceIngestionException;
import tech.buildrun.notebooklm.core.domain.exception.SourceNotFoundException;
import tech.buildrun.notebooklm.core.domain.source.DocumentChunk;
import tech.buildrun.notebooklm.core.domain.source.Source;
import tech.buildrun.notebooklm.core.domain.source.SourceErrorCode;
import tech.buildrun.notebooklm.core.domain.source.SourceType;
import tech.buildrun.notebooklm.core.port.in.IngestSourcePort;
import tech.buildrun.notebooklm.core.port.out.DocumentEnrichmentPort;
import tech.buildrun.notebooklm.core.domain.web.WebPage;
import tech.buildrun.notebooklm.core.port.out.ChunkStorePort;
import tech.buildrun.notebooklm.core.port.out.DocumentExtractionPort;
import tech.buildrun.notebooklm.core.port.out.FileStoragePort;
import tech.buildrun.notebooklm.core.port.out.WebPagePort;
import tech.buildrun.notebooklm.core.port.out.persistence.SourceRepositoryPort;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.UUID;

public class IngestSourceUseCase implements IngestSourcePort {

    private static final Logger log = LoggerFactory.getLogger(IngestSourceUseCase.class);

    private final SourceRepositoryPort sourceRepository;
    private final FileStoragePort fileStorage;
    private final DocumentExtractionPort extraction;
    private final DocumentEnrichmentPort enrichment;
    private final ChunkStorePort chunkStore;
    private final WebPagePort webPage;

    public IngestSourceUseCase(SourceRepositoryPort sourceRepository, FileStoragePort fileStorage,
                               DocumentExtractionPort extraction, DocumentEnrichmentPort enrichment,
                               ChunkStorePort chunkStore, WebPagePort webPage) {
        this.sourceRepository = sourceRepository;
        this.fileStorage = fileStorage;
        this.extraction = extraction;
        this.enrichment = enrichment;
        this.chunkStore = chunkStore;
        this.webPage = webPage;
    }

    @Override
    public void ingest(UUID sourceId, Runnable onProgress) {
        Source source = sourceRepository.findById(sourceId).orElseThrow(SourceNotFoundException::new);
        if (source.isReady()) {
            log.atInfo().setMessage("Source already READY, skipping").addKeyValue("sourceId", sourceId).log();
            return;
        }
        source.markProcessing();
        sourceRepository.save(source);

        if (source.type() == SourceType.URL && source.s3Key() == null) {
            storeSnapshot(source);
        }

        List<DocumentChunk> chunks;
        try (InputStream content = fileStorage.download(source.s3Key())) {
            chunks = extraction.extractAndSplit(content, source.name());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        if (chunks.isEmpty()) {
            throw new SourceIngestionException(SourceErrorCode.NO_READABLE_CONTENT);
        }

        long enrichStart = System.nanoTime();
        List<DocumentChunk> enriched = enrichment.enrich(chunks, onProgress);
        log.atInfo().setMessage("Source enrichment").addKeyValue("sourceId", sourceId)
                .addKeyValue("chunks", enriched.size())
                .addKeyValue("durationMs", (System.nanoTime() - enrichStart) / 1_000_000).log();

        log.atInfo().setMessage("Source ingestion").addKeyValue("sourceId", sourceId)
                .addKeyValue("s3Key", source.s3Key()).addKeyValue("chunks", enriched.size()).log();
        chunkStore.deleteBySourceId(sourceId);
        chunkStore.index(sourceId, enriched);
        source.markReady();
        sourceRepository.save(source);
    }

    private void storeSnapshot(Source source) {
        WebPage page = webPage.download(source.url());
        String key = "url-sources/%s/%s/page.html".formatted(source.notebookId(), source.id());
        fileStorage.store(key, new ByteArrayInputStream(page.content()));
        source.titled(page.title());
        source.storedAt(key);
        sourceRepository.save(source);
    }
}

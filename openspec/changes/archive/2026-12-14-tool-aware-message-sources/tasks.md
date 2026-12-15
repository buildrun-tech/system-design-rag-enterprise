## 1. Threshold de relevância (A, independente)

- [x] 1.1 Adicionar `rag.similarity-threshold` (propriedade tipada) e aplicá-lo em `VectorStoreDocumentRetriever` em `ChatClientConfig`
- [ ] 1.2 Tuning: rodar perguntas relevantes e irrelevantes ("que horas são?") contra um notebook real, registrar similaridades e fixar o default no `application.yml`
- [x] 1.3 Teste: sem chunks acima do threshold, `sources` vazio e prompt sem contexto
- [x] 1.4 Frontend: confirmar que `sources: []` não renderiza o bloco "Fontes"

## 2. Modelo de fonte com tipo (B)

- [x] 2.1 Core: `CitedSource` vira sealed interface (`DocumentSource`, `WebSource`) com `type`; ajustar `CitedChunk` e usos
- [x] 2.2 DTOs web e SSE `done`: serializar `type`; itens `document` mantêm campos atuais
- [x] 2.3 `SessionConversationHistoryAdapter`: gravar `type` no payload `SOURCES` e ler ausência de `type` como `document`
- [x] 2.4 Testes: round-trip `document`/`web`, leitura de payload legado sem `type`

## 3. Coletor de citações e fetchUrl (B, depende de `add-web-fetch-tool`)

- [x] 3.1 Criar o coletor de citações por request e a chave no `toolContext` (junto de `LISTENER_KEY`) no `OpenAiChatCompletionAdapter`
- [x] 3.2 `WebFetchTool` recebe `ToolContext` e registra `WebSource` (url final, title, snippet) só em sucesso; validar esquema `http/https`
- [x] 3.3 Adapter mescla `document` (retrieval) + `web` (coletor) no `onComplete`, `document` primeiro, dedup de web por URL
- [x] 3.4 Testes: fetch ok gera fonte; erro não gera; `currentDateTime` não gera; URL repetida aparece uma vez; quiz sem coletor não quebra

## 4. Frontend (B)

- [x] 4.1 `api/types.ts`: união `DocumentSource | WebSource`
- [x] 4.2 `MessageSources.tsx`: chip web como `<a>` (`target=_blank`, `rel=noopener noreferrer`), validar `http/https`, chave por `sourceId` ou `url`
- [x] 4.3 Estilos do chip web e verificação manual em tema claro/escuro

## 5. Docs e verificação

- [ ] 5.1 Atualizar `API.md` (campo `type` e exemplos `web`) e `DOMAIN.md` se citar `CitedSource`
- [ ] 5.2 `rtk mvn test` verde e fluxo manual: pergunta de data (sem fontes), pergunta sobre documento (fontes document), URL colada no chat (fonte web), recarregar página e conferir histórico

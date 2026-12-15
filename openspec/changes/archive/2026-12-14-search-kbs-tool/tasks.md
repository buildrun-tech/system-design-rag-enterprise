## 1. Antes de codar

- [ ] 1.1 Medir similaridade de perguntas reais (relevantes e irrelevantes) contra um notebook local e confirmar que `0.7` retorna os trechos relevantes; se não, parar e alinhar o valor
- [x] 1.2 Spike: verificar o que o Spring AI Session grava quando há tool call (efeito em `lastN(10)` e em `GET /messages`)
- [x] 1.3 Registrar a linha de base de `ttfbMs` para uma saudação e uma pergunta sobre documento

## 2. Tool search_kbs

- [x] 2.1 Criar `SearchKbTool` (`@Tool search_kbs(query)`): `VectorStore.similaritySearch` com `topK=5`, threshold e filtro fixado pelo backend na criação da tool; retorno delimitado e texto explícito quando vazio
- [x] 2.2 `EventingToolCallback`: setter de summary por execução no `toolContext`, com fallback para `ToolMessages`
- [x] 2.3 `ToolMessages`: entrada `search_kbs` (label, ok, error)
- [x] 2.4 Testes: filtro aplicado, threshold repassado, resultado vazio, summary dinâmico, erro

## 3. Pipeline de chat

- [x] 3.1 `OpenAiChatCompletionAdapter`: registrar `search_kbs` por request (só com `sourceIds`), coletar documentos e deduplicar antes de `buildCitedSources`
- [x] 3.2 Remover `startRetrieval`, `endRetrieval`, leitura de `DOCUMENT_CONTEXT` e o advisor de RAG
- [x] 3.3 System prompt: quando buscar, quando não buscar, dizer que não encontrou, nomes das sources ativas (ou que não há fontes)
- [x] 3.4 Aplicar o resultado do spike 1.2 no histórico, se necessário
- [x] 3.5 Testes: resposta sem tool não toca o `VectorStore`; com tool gera `sources`; duas buscas não duplicam; sem sources a tool não é registrada; quiz não recebe a tool

## 4. Limpeza e configuração

- [x] 4.1 `ChatClientConfig`: remover advisor, transformers e retriever e seus testes
- [x] 4.2 `pom.xml`: remover `spring-ai-rag`
- [x] 4.3 `application.yml`: default de `rag.similarity-threshold` para `0.7`

## 5. Docs e verificação

- [x] 5.1 Atualizar `API.md` (sai `retrieval`, entra `search_kbs`) e `ARCHITECTURE.md` (fluxo de chat)
- [x] 5.2 `rtk mvn test` verde
- [ ] 5.3 Avaliação manual com o modelo configurado: ~10 perguntas que exigem busca e ~10 que não exigem; registrar acertos da decisão de buscar
- [ ] 5.4 Comparar `ttfbMs` com a linha de base de 1.3

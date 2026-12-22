## ADDED Requirements

### Requirement: Vocabulário voltado ao usuário final
A UI SHALL usar português com acentuação correta e um termo único por conceito: "notebook", "fonte", "conversa", "quiz". Fora do modo DEV, a UI MUST NOT exibir enums de status, nomes técnicos de tools, identificadores, códigos de erro ou referências a ambiente ("dev local").

#### Scenario: Fonte em processamento
- **WHEN** uma source está em `PENDING` ou `PROCESSING`
- **THEN** a UI exibe "Na fila…" ou "Lendo o conteúdo…", e não o valor do enum

#### Scenario: Idioma do documento
- **WHEN** qualquer tela é carregada
- **THEN** o elemento `html` declara `lang="pt-BR"`

### Requirement: Erros da API em linguagem amigável
A UI SHALL traduzir erros da API pelo código da resposta. Código desconhecido, resposta sem corpo ou falha de rede SHALL usar uma mensagem genérica do contexto. A UI MUST NOT exibir o campo `message` da API.

#### Scenario: Código conhecido
- **WHEN** a API responde `415` com código `UNSUPPORTED_FILE_TYPE`
- **THEN** a UI exibe "Esse tipo de arquivo não é aceito. Use PDF, DOCX ou Markdown."

#### Scenario: Link inválido
- **WHEN** a API responde `400` com código `INVALID_URL`
- **THEN** a UI exibe "Informe um link https válido."

#### Scenario: Código desconhecido
- **WHEN** a API responde com um código sem tradução
- **THEN** a UI exibe a mensagem genérica da ação, sem o código nem o texto recebido

#### Scenario: Falha de rede
- **WHEN** a requisição não obtém resposta
- **THEN** a UI exibe a mensagem genérica da ação

### Requirement: Falha de carregamento distinta de lista vazia
Quando a carga de notebooks, fontes ou conversas falhar, a UI SHALL mostrar uma mensagem de erro com a ação "Tentar de novo", e MUST NOT mostrar o estado vazio.

#### Scenario: Falha ao carregar notebooks
- **WHEN** `GET /api/v1/notebooks` falha
- **THEN** a tela exibe "Não foi possível carregar seus notebooks." e o botão "Tentar de novo"

#### Scenario: Nova tentativa
- **WHEN** o usuário aciona "Tentar de novo"
- **THEN** a UI repete a requisição e, em caso de sucesso, exibe os dados

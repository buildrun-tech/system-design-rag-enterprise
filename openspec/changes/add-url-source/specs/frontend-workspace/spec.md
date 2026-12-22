## ADDED Requirements

### Requirement: Popup para adicionar source
O workspace SHALL oferecer um popup "Adicionar source" com envio de arquivo (PDF, DOCX, Markdown) ou de link `https`.

#### Scenario: Adicionar link
- **WHEN** o usuário informa um link e confirma
- **THEN** o popup fecha e a source aparece na lista em processamento

#### Scenario: Link recusado pela API
- **WHEN** a API responde erro ao adicionar o link
- **THEN** o popup continua aberto e mostra a mensagem recebida

### Requirement: Motivo da falha visível
A lista de sources SHALL mostrar, em texto, o `errorMessage` de cada source `FAILED`.

#### Scenario: Ingestão com falha
- **WHEN** o polling retorna uma source `FAILED`
- **THEN** o motivo aparece junto ao item, sem depender de hover

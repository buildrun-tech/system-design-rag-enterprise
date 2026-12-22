package tech.buildrun.notebooklm.core.domain.source;

/** Catálogo fechado de falhas de ingestão: só estas mensagens chegam ao usuário. */
public enum SourceErrorCode {
    INVALID_URL(false, "Não foi possível usar este endereço. Verifique o link."),
    BLOCKED_URL(false, "Este endereço não é permitido."),
    PAGE_NOT_FOUND(false, "Página não encontrada."),
    ACCESS_DENIED(false, "O site recusou o acesso à página."),
    PAGE_UNAVAILABLE(true, "O site não respondeu. Tente novamente mais tarde."),
    UNSUPPORTED_CONTENT(false, "O link não aponta para uma página de texto."),
    CONTENT_TOO_LARGE(false, "A página é grande demais (limite de 5 MB)."),
    NO_READABLE_CONTENT(false, "Não encontramos texto legível neste conteúdo."),
    TEMPORARY_ERROR(true, "Falha temporária no processamento. Remova e adicione novamente mais tarde."),
    INTERNAL_ERROR(false, "Erro interno ao processar. Se persistir, contate o suporte.");

    private final boolean temporary;
    private final String message;

    SourceErrorCode(boolean temporary, String message) {
        this.temporary = temporary;
        this.message = message;
    }

    public boolean temporary() { return temporary; }
    public String message() { return message; }
}

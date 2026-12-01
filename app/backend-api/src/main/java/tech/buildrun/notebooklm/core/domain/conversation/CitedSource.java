package tech.buildrun.notebooklm.core.domain.conversation;

/** Fonte que embasou uma resposta: chunks de documento do notebook ou conteúdo web obtido por tool. */
public sealed interface CitedSource permits DocumentSource, WebSource {
}

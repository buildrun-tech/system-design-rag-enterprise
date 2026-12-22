package tech.buildrun.notebooklm.core.domain.web;

/** Página baixada: bytes brutos e o título declarado, nulo quando não houver. */
public record WebPage(byte[] content, String title) {
}

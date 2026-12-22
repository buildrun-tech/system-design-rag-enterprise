package tech.buildrun.notebooklm.adapter.in.web.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record AddUrlSourceRequest(@NotNull @Pattern(regexp = "URL") String type, String url, String name) {
}

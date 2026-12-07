package tech.buildrun.notebooklm.core.port.out;

import tech.buildrun.notebooklm.core.domain.web.WebContentResult;

public interface WebContentPort {

    WebContentResult fetch(String url);
}

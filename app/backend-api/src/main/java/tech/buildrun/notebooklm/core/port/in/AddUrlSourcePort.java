package tech.buildrun.notebooklm.core.port.in;

import tech.buildrun.notebooklm.core.domain.source.Source;

public interface AddUrlSourcePort {

    Source add(AddUrlSourceCommand command);
}

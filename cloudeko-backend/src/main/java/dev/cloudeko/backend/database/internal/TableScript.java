package dev.cloudeko.backend.database.internal;

import java.util.List;

public record TableScript(List<String> before, List<String> statements, List<String> after) {
}

package com.zergatul.scripting.migration;

import com.zergatul.scripting.DiagnosticMessage;

import java.util.List;

/** On failure, code is the original script and diagnostics refer to its source ranges. */
public record MigrationResult(String code, List<DiagnosticMessage> diagnostics) {

    public MigrationResult {
        diagnostics = List.copyOf(diagnostics);
    }

    public boolean isSuccess() {
        return diagnostics.isEmpty();
    }
}
package com.zergatul.scripting.migration;

import com.zergatul.scripting.migration.legacy.lexer.Lexer;
import com.zergatul.scripting.migration.legacy.lexer.LexerInput;
import com.zergatul.scripting.migration.legacy.parser.Parser;

import java.util.List;

public final class ScriptMigrator {

    private ScriptMigrator() {}

    /**
     * Rewrites a complete legacy script to v2 syntax without resolving types
     * or compiling against a particular host API.
     */
    public static MigrationResult migrate(String code) {
        var tokens = new Lexer(new LexerInput(code)).lex();
        var parsed = new Parser(tokens).parse();
        if (!parsed.diagnostics().isEmpty()) {
            return new MigrationResult(code, parsed.diagnostics());
        }

        String migrated = new MigrationVisitor(code).migrate(parsed.unit());
        return new MigrationResult(migrated, List.of());
    }
}
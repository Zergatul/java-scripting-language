package com.zergatul.scripting.migration;

import com.zergatul.scripting.migration.legacy.lexer.Lexer;
import com.zergatul.scripting.migration.legacy.lexer.LexerInput;
import com.zergatul.scripting.migration.legacy.parser.Parser;

import java.util.List;

public final class ScriptMigrator {

    private ScriptMigrator() {}

    /**
     * Migrates type syntax in a complete legacy script. Name-first declarations
     * are still pending, so success does not imply the script compiles as v2.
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
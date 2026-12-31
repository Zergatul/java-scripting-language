package com.zergatul.scripting.tests.migration;

import com.zergatul.scripting.migration.legacy.lexer.Lexer;
import com.zergatul.scripting.migration.legacy.lexer.LexerErrors;
import com.zergatul.scripting.migration.legacy.lexer.LexerInput;
import com.zergatul.scripting.migration.legacy.parser.Parser;
import com.zergatul.scripting.migration.legacy.parser.ParserErrors;
import com.zergatul.scripting.migration.legacy.parser.ParserOutput;
import com.zergatul.scripting.migration.legacy.parser.nodes.*;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class LegacyParserTests {

    @Test
    public void legacyTypeAndDeclarationRangesTest() {
        String code = """
                // Keep this comment
                typealias Mapper = fn<(int, Java<java.lang.String>) => string>;
                static int limit = 2;
                int twice(int /* input */ value) => value * 2;
                int result = twice(limit);
                """.replace("\n", "\r\n");
        var unit = parseValid(code);
        var alias = (TypeAliasNode) unit.members.members.getFirst();
        var mapper = (FunctionTypeNode) alias.typeNode;
        assertEquals("fn<(int, Java<java.lang.String>) => string>", mapper.getRange().extract(code));
        var javaType = (JavaTypeNode) mapper.parameterTypes.getNodeAt(1);
        assertEquals("Java<java.lang.String>", javaType.getRange().extract(code));
        var function = (FunctionNode) unit.members.members.getLast();
        assertEquals("int /* input */ value", function.parameters.parameters.getNodeAt(0).getRange().extract(code));
        assertEquals("=>", function.arrow.getRawValue(code));
        var variable = (VariableDeclarationNode) unit.statements.statements.getFirst();
        assertEquals("int", variable.type.getRange().extract(code));
        assertEquals("result", variable.name.getRange().extract(code));
    }

    @Test
    public void fullScriptPreservesTokensTest() {
        parseValid("""
                class Item {
                    boolean present(Java<java.lang.Object> value) => !(value is null);
                    operator [+] Item(Item left, Item right) => left;
                }
                try {
                    if (value is Java<java.lang.String> name) {
                        int slot = -1;
                        ui.systemMessage(name);
                    }
                } finally {
                    cleanup();
                }
                """);
    }

    @Test
    public void newKeywordsRemainIdentifiersTest() {
        parseValid("int function = 1; int import = function; // legacy names");
    }

    @Test
    public void invalidNumberWithTriviaTest() {
        String hex = "int x = 0xZZ /* invalid */;";
        var trailing = parse(hex).diagnostics().getFirst();
        assertEquals(LexerErrors.InvalidNumber.code(), trailing.code);
        assertEquals("0xZZ", trailing.range.extract(hex));

        String decimal = "int x =\n    0t;";
        var leading = parse(decimal).diagnostics().getFirst();
        assertEquals(LexerErrors.InvalidNumber.code(), leading.code);
        assertEquals("0t", leading.range.extract(decimal));
    }

    @Test
    public void missingCatchBodyTest() {
        String code = "try {} catch (e) finally {}";
        var error = parse(code).diagnostics().getFirst();
        assertEquals(ParserErrors.OpenCurlyBracketExpected.code(), error.code);
        assertEquals("finally", error.range.extract(code));
    }

    @Test
    public void invalidScriptDiagnosticsTest() {
        String code = "int x = ;";
        var result = parse(code);
        assertEquals(1, result.diagnostics().size());
        var error = result.diagnostics().getFirst();
        assertEquals(ParserErrors.ExpressionExpected.code(), error.code);
        assertEquals(";", error.range.extract(code));
        assertEquals(LexerErrors.UnfinishedString.code(), parse("string x = \"unfinished").diagnostics().getFirst().code);
    }

    private CompilationUnitNode parseValid(String code) {
        var result = parse(code);
        assertTrue(result.diagnostics().isEmpty(), () -> result.diagnostics().toString());
        assertEquals(code, result.unit().asFullSource(code));
        return result.unit();
    }

    private ParserOutput parse(String code) {
        return new Parser(new Lexer(new LexerInput(code)).lex()).parse();
    }
}
package com.zergatul.scripting.tests.migration;

import com.zergatul.scripting.lexer.Lexer;
import com.zergatul.scripting.lexer.LexerInput;
import com.zergatul.scripting.migration.ScriptMigrator;
import com.zergatul.scripting.migration.legacy.lexer.LexerErrors;
import com.zergatul.scripting.migration.legacy.parser.ParserErrors;
import com.zergatul.scripting.parser.Parser;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.compile;
import static org.junit.jupiter.api.Assertions.*;

public class TypeMigrationTests {

    @Test
    public void functionTypePrecedenceTest() {
        check("""
                typealias Action = fn<() => void>;
                typealias Mapper = fn<int => int>;
                typealias Apply = fn<fn<int => string> => int>;
                typealias Curried = fn<int => fn<int => int>>;
                typealias Combine = fn<(fn<int => int>, int[]) => fn<() => void>>;
                typealias Nested = fn<(fn<int => void>) => void>;
                typealias Grid = fn<int => string>[][];
                typealias FromArray = fn<fn<int => int>[] => int>;
                typealias ToArray = fn<int => fn<int => int>[]>;
                """, """
                type Action = () => void;
                type Mapper = int => int;
                type Apply = (int => string) => int;
                type Curried = int => int => int;
                type Combine = (int => int, int[]) => () => void;
                type Nested = (int => void) => void;
                type Grid = (int => string)[][];
                type FromArray = (int => int)[] => int;
                type ToArray = int => (int => int)[];
                """);
    }

    @Test
    public void javaTypesAndStaticReferencesTest() {
        check("""
                typealias Entry = Java<java.util.Map$Entry>;
                typealias Factory = fn<Java<java.lang.String> => Java<java.lang.Object>>;
                let list = new Java<java.util.ArrayList>();
                let value = Java<java.util.Collections>.emptyList().size();
                let method = Java<java.lang.Math>.toIntExact;
                let field = Java<example.Outer$Inner>.#field;
                let name = #cast(list.get(0), Java<java.lang.String>);
                if (item is Java<java.lang.String>text) {
                    ui.log(text);
                }
                let other = item as Java<java.lang.String>;
                """, """
                type Entry = Java::java.util.Map$Entry;
                type Factory = Java::java.lang.String => Java::java.lang.Object;
                let list = new Java::java.util.ArrayList();
                let value = Java::java.util.Collections::emptyList().size();
                let method = Java::java.lang.Math::toIntExact;
                let field = Java::example.Outer$Inner::#field;
                let name = #cast(list.get(0), Java::java.lang.String);
                if (item is Java::java.lang.String text) {
                    ui.log(text);
                }
                let other = item as Java::java.lang.String;
                """);
    }

    @Test
    public void typeBoundariesInExpressionsTest() {
        check("let grid = new fn<int => int>[][3];", "let grid = new (int => int)[][3];");
        check("let less = x as Java<a.B> < y;", "let less = x as Java::a.B < y;");
    }

    @Test
    public void migratedArrayAndCallRunTest() {
        String migrated = check("""
                typealias Math = Java<java.lang.Math>;
                let items = new fn<int => int>[1];
                items[0] = x => x + 1;
                let other = new fn<int => int>[] { x => x * 2 };
                ints.add(items[0](Math.abs(-10)));
                ints.add(other[0](Java<java.lang.Math>.abs(-3)));
                """, """
                type Math = Java::java.lang.Math;
                let items = new (int => int)[1];
                items[0] = x => x + 1;
                let other = new (int => int)[] { x => x * 2 };
                ints.add(items[0](Math.abs(-10)));
                ints.add(other[0](Java::java.lang.Math::abs(-3)));
                """);
        Root.ints = new IntStorage();
        compile(Root.class, migrated).run();
        assertEquals(List.of(11, 6), Root.ints.list);
    }

    @Test
    public void preserveTriviaAndUnrelatedTextTest() {
        String untouched = "// typealias A = fn<int => int>;\r\n" +
                "let text = \"Java<java.lang.Math>.abs\";\r\n" +
                "let fn = int.tryParse; /* ü */";
        check(untouched, untouched);
        check("typealias F = fn</* arg */Java</* class */java.lang.String> => void>;\r\n" +
                        "let n = Java<java.lang.Math> /* call */ .abs(1);\r\n" + untouched,
                "type F = /* arg */Java::/* class */java.lang.String => void;\r\n" +
                        "let n = Java::java.lang.Math /* call */ ::abs(1);\r\n" + untouched);
        check("", "");
    }

    @Test
    public void errorsKeepOriginalSourceAndRangesTest() {
        String prefix = "typealias A = Java<java.lang.String>;\n";
        String code = prefix + "int x = ;";
        var result = ScriptMigrator.migrate(code);
        assertFalse(result.isSuccess());
        assertEquals(code, result.code());
        var error = result.diagnostics().getFirst();
        assertEquals(ParserErrors.ExpressionExpected.code(), error.code);
        assertEquals(code.lastIndexOf(';'), error.range.getPosition());

        String invalid = prefix + "let n = 0xZZ ;";
        var lexical = ScriptMigrator.migrate(invalid);
        assertFalse(lexical.isSuccess());
        assertEquals(invalid, lexical.code());
        assertEquals(LexerErrors.InvalidNumber.code(), lexical.diagnostics().getFirst().code);
    }

    private String check(String code, String expected) {
        var result = ScriptMigrator.migrate(code);
        assertTrue(result.isSuccess(), () -> result.diagnostics().toString());
        assertEquals(expected, result.code());
        var parsed = new Parser(new Lexer(new LexerInput(result.code())).lex()).parse();
        assertTrue(parsed.diagnostics().isEmpty(), () -> parsed.diagnostics().toString());
        return result.code();
    }

    public static class Root {
        public static IntStorage ints;
    }
}
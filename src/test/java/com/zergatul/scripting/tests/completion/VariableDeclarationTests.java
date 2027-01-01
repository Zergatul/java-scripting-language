package com.zergatul.scripting.tests.completion;

import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import com.zergatul.scripting.tests.completion.helpers.CompletionTestHelper;
import com.zergatul.scripting.tests.completion.helpers.Lists;
import com.zergatul.scripting.tests.completion.helpers.TestCompletionContext;
import com.zergatul.scripting.tests.completion.suggestions.*;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Function;

import static com.zergatul.scripting.tests.completion.helpers.CommonSuggestions.*;

public class VariableDeclarationTests {

    @Test
    public void localTypeTest() {
        assertSuggestions("let x: <cursor>;", context -> types);
    }

    @Test
    public void classNameInInitializerTest() {
        assertSuggestions("""
                class Foo {}
                let x = Foo<cursor>
                """,
                context -> Lists.of(
                        expressions,
                        new ClassSuggestion(context, "Foo"),
                        new StaticConstantSuggestion(context, "intStorage")));
    }

    @Test
    public void unfinishedInitExpressionTest1() {
        assertSuggestions("""
                let x: int = a<cursor>
                """,
                context -> Lists.of(
                        expressions,
                        new StaticConstantSuggestion(context, "intStorage")));
    }

    @Test
    public void unfinishedInitExpressionTest2() {
        assertSuggestions("""
                let a: int = 0;
                let b: int = a<cursor>
                """,
                context -> Lists.of(
                        expressions,
                        new StaticConstantSuggestion(context, "intStorage"),
                        new LocalVariableSuggestion(context, "a")));
    }

    @Test
    public void missingSemicolonAfterInitializerTest() {
        for (String code : List.of("let x = 1\n<cursor>", "{ let x = 1\n<cursor> }")) {
            assertSuggestions(code, context -> Lists.of(
                    statements,
                    new StaticConstantSuggestion(context, "intStorage"),
                    new LocalVariableSuggestion(context, "x")));
        }
    }

    @Test
    public void variablesTest() {
        assertSuggestions("""
                let a: int = 0;
                let b: int = 1;
                a<cursor>
                """,
                context -> Lists.of(
                        statements,
                        new StaticConstantSuggestion(context, "intStorage"),
                        new LocalVariableSuggestion(context, "a"),
                        new LocalVariableSuggestion(context, "b")));
    }

    @Test
    public void singleWordStatementStartInvalidTypeTest() {
        assertSuggestions("""
                let x: int = 1;
                f<cursor>
                x = 2;
                """,
                context -> Lists.of(
                        statements,
                        new StaticConstantSuggestion(context, "intStorage"),
                        new LocalVariableSuggestion(context, "x")));
    }

    @Test
    public void nestedScopesTest() {
        assertSuggestions("""
                let a: int = 0;
                while (true) {
                    let b: int = 1;
                    while (true) {
                        let c: int = 1;
                        while (true) {
                            let d: int = 1;
                            <cursor>
                        }
                    }
                }
                """,
                context -> Lists.of(
                        loopStatements,
                        new StaticConstantSuggestion(context, "intStorage"),
                        new LocalVariableSuggestion(context, "a"),
                        new LocalVariableSuggestion(context, "b"),
                        new LocalVariableSuggestion(context, "c"),
                        new LocalVariableSuggestion(context, "d")));
    }

    @Test
    public void nestedLambdaTest() {
        assertSuggestions("""
                let a: int = 123;
                let b: int => int = c => <cursor>
                """,
                context -> Lists.of(
                        expressions,
                        new StaticConstantSuggestion(context, "intStorage"),
                        new LocalVariableSuggestion(context, "a"),
                        LocalVariableSuggestion.getParameter(context, "c")));
    }

    @Test
    public void catchVariableTest() {
        assertSuggestions("try {} catch (ex) { <cursor> }", context -> Lists.of(
                statements,
                new StaticConstantSuggestion(context, "intStorage"),
                new LocalVariableSuggestion(context, "ex")));
        for (String code : List.of(
                "try {} catch (ex) { let y = <cursor>; }",
                "try {} catch (ex) { if (true) { let y = <cursor>; } }",
                "try {} catch (ex) { let y = <cursor>; let f: () => string = () => ex.toString(); }")) {
            assertSuggestions(code, context -> Lists.of(
                    expressions,
                    new StaticConstantSuggestion(context, "intStorage"),
                    new LocalVariableSuggestion(context, "ex")));
        }
    }

    @Test
    public void catchVariableOutsideScopeTest() {
        for (String code : List.of(
                "try { <cursor> } catch (ex) {}",
                "try {} catch (ex) {} finally { <cursor> }",
                "try {} catch (ex) {}<cursor>",
                "try {} catch (ex) {} <cursor>")) {
            assertSuggestions(code, context -> Lists.of(statements, new StaticConstantSuggestion(context, "intStorage")));
        }
    }

    @Test
    public void variableNameTest1() {
        assertSuggestions("""
                let <cursor>
                """,
                context -> List.of());
    }

    @Test
    public void variableNameTest2() {
        assertSuggestions("""
                while (true) {
                    let <cursor>
                }
                """,
                context -> List.of());
    }

    @Test
    public void variableNameTest3() {
        assertSuggestions("""
                while (true) {
                    let i<cursor>
                }
                """,
                context -> List.of());
    }

    @Test
    public void variableNameTest4() {
        assertSuggestions("""
                while (true) {
                    let a = 123;
                    let x = a<cursor>
                }
                """,
                context -> Lists.of(
                        expressions,
                        new LocalVariableSuggestion(context, "a"),
                        new StaticConstantSuggestion(context, "intStorage")));
    }

    private void assertSuggestions(String code, Function<TestCompletionContext, List<Suggestion>> expectedFactory) {
        CompletionTestHelper.assertSuggestions(ApiRoot.class, code, expectedFactory);
    }

    public static class ApiRoot {
        public static IntStorage intStorage;
    }
}
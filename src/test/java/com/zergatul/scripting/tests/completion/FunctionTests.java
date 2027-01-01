package com.zergatul.scripting.tests.completion;

import com.zergatul.scripting.lexer.TokenType;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import com.zergatul.scripting.tests.completion.helpers.CompletionTestHelper;
import com.zergatul.scripting.tests.completion.helpers.Lists;
import com.zergatul.scripting.tests.completion.helpers.TestCompletionContext;
import com.zergatul.scripting.tests.completion.suggestions.*;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Function;

import static com.zergatul.scripting.tests.completion.helpers.CommonSuggestions.*;

public class FunctionTests {

    @Test
    public void parameterTest1() {
        assertSuggestions("""
                function f(x: <cursor>): void {}
                """,
                context -> types);
    }

    @Test
    public void parameterTest2() {
        assertSuggestions("""
                function f(x: i<cursor>): void {}
                """,
                context -> types);
    }

    @Test
    public void parameterTest3() {
        assertSuggestions("""
                function f(x: int<cursor> ): void {}
                """,
                context -> types);
    }

    @Test
    public void parameterTest4() {
        assertSuggestions("""
                function f(<cursor>): void {}
                """,
                context -> List.of());
    }

    @Test
    public void parameterTest5() {
        assertSuggestions("""
                function f(x<cursor>): void {}
                """,
                context -> List.of());
    }

    @Test
    public void parameterTest6() {
        assertSuggestions("""
                function f(x: int, y: <cursor>): void {}
                """,
                context -> types);
    }

    @Test
    public void nextParameterNameTest() {
        assertSuggestions("function f(x: int, <cursor>): void {}", context -> List.of());
    }

    @Test
    public void returnTypeTest() {
        assertSuggestions("function f(): <cursor> {}",
                context -> Lists.of(types, new KeywordSuggestion(TokenType.VOID)));
    }

    @Test
    public void unfinishedReturnTypeTest() {
        assertSuggestions("function f(): <cursor>",
                context -> Lists.of(types, new KeywordSuggestion(TokenType.VOID)));
    }

    @Test
    public void implicitVoidBodyTest() {
        assertSuggestions("function f() {<cursor>}",
                context -> Lists.of(statements, new StaticConstantSuggestion(context, "intStorage"),
                        new FunctionSuggestion(context, "f")));
        assertSuggestions("function f() = <cursor>",
                context -> Lists.of(expressions, new StaticConstantSuggestion(context, "intStorage"),
                        new FunctionSuggestion(context, "f")));
    }

    @Test
    public void afterImplicitVoidFunctionTest() {
        assertSuggestions("function f(x: int) { let y = x; }<cursor>",
                context -> Lists.of(unitMembers, statements, new KeywordSuggestion(TokenType.ASYNC),
                        new StaticConstantSuggestion(context, "intStorage"), new FunctionSuggestion(context, "f")));
        assertSuggestions("function f() {}\n<cursor>",
                context -> Lists.of(unitMembers, statements, new KeywordSuggestion(TokenType.ASYNC),
                        new StaticConstantSuggestion(context, "intStorage"), new FunctionSuggestion(context, "f")));
    }

    @Test
    public void simpleTest() {
        assertSuggestions("""
                function func(): void {}
                let x: int = 3;
                <cursor>
                """,
                context -> Lists.of(
                        statements,
                        new StaticConstantSuggestion(context, "intStorage"),
                        new FunctionSuggestion(context, "func"),
                        new LocalVariableSuggestion(context, "x")));
    }

    @Test
    public void asyncFunctionTest1() {
        assertSuggestions("""
                async <cursor>
                """,
                context -> List.of(new KeywordSuggestion(TokenType.FUNCTION)));
    }

    @Test
    public void asyncFunctionTest2() {
        assertSuggestions("""
                async function <cursor>
                """,
                context -> List.of());
    }

    @Test
    public void functionOverloadTest() {
        assertSuggestions("""
                function max(i1: int): int = 0;
                function max(i1: int, i2: int): int = 0;
                function max(i1: int, i2: int, i3: int): int = 0;
                function max(i1: int, i2: int, i3: int, i4: int): int = 0;
                
                intStorage.add(1);
                <cursor>
                """,
                context -> Lists.of(
                        statements,
                        new StaticConstantSuggestion(context, "intStorage"),
                        new FunctionSuggestion(context, "max", 1),
                        new FunctionSuggestion(context, "max", 2),
                        new FunctionSuggestion(context, "max", 3),
                        new FunctionSuggestion(context, "max", 4)));
    }

    private void assertSuggestions(String code, Function<TestCompletionContext, List<Suggestion>> expectedFactory) {
        CompletionTestHelper.assertSuggestions(ApiRoot.class, code, expectedFactory);
    }

    public static class ApiRoot {
        public static IntStorage intStorage;
    }
}
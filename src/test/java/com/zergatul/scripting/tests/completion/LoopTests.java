package com.zergatul.scripting.tests.completion;

import com.zergatul.scripting.lexer.TokenType;
import com.zergatul.scripting.tests.completion.helpers.CompletionTestHelper;
import com.zergatul.scripting.tests.completion.helpers.Lists;
import com.zergatul.scripting.tests.completion.helpers.TestCompletionContext;
import com.zergatul.scripting.tests.completion.suggestions.*;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Function;

import static com.zergatul.scripting.tests.completion.helpers.CommonSuggestions.*;

public class LoopTests {

    @Test
    public void forLoopTest1() {
        assertSuggestions("""
                for (let i = 0; i < 3; i++) {
                    <cursor>
                }
                """,
                context -> Lists.of(
                        loopStatements,
                        new LocalVariableSuggestion(context, "i")));
    }

    @Test
    public void forLoopTest2() {
        assertSuggestions("""
                for (let i = 0; i < 3; i++) <cursor>
                (12).toString();
                """,
                context -> Lists.of(
                        loopStatements,
                        new LocalVariableSuggestion(context, "i")));
    }

    @Test
    public void forLoopTest3() {
        assertSuggestions("""
                for (let i = 0; i < 3; i++)<cursor> (12).toString();
                """,
                context -> Lists.of(
                        loopStatements,
                        new LocalVariableSuggestion(context, "i")));
    }

    @Test
    public void forLoopTest4() {
        assertSuggestions("""
                for (let i = 0; i < 3; i++) <cursor>(12).toString();
                """,
                context -> Lists.of(
                        loopStatements,
                        new LocalVariableSuggestion(context, "i")));
    }

    @Test
    public void forEachLoopTest1() {
        assertSuggestions("""
                foreach (let i in [1, 2, 3]) {
                    <cursor>
                }
                """,
                context -> Lists.of(
                        loopStatements,
                        new LocalVariableSuggestion(context, "i")));
    }

    @Test
    public void forEachLoopTest2() {
        assertSuggestions("""
                foreach (let i in [1, 2, 3])<cursor>
                (12).toString();
                """,
                context -> Lists.of(
                        loopStatements,
                        new LocalVariableSuggestion(context, "i")));
    }

    @Test
    public void forEachLoopTest3() {
        assertSuggestions("""
                foreach (let i in [1, 2, 3]) <cursor>
                (12).toString();
                """,
                context -> Lists.of(
                        loopStatements,
                        new LocalVariableSuggestion(context, "i")));
    }

    @Test
    public void forEachLoopTest4() {
        assertSuggestions("""
                foreach (let i in [1, 2, 3]) <cursor>(12).toString();
                """,
                context -> Lists.of(
                        loopStatements,
                        new LocalVariableSuggestion(context, "i")));
    }

    @Test
    public void forEachLoopTest5() {
        assertSuggestions("""
                foreach (let i in [1, 2, 3]) (12).toString();
                <cursor>
                (34).toString();
                """,
                context -> statements);
    }

    @Test
    public void headerStartTest() {
        var let = new KeywordSuggestion(TokenType.LET);
        for (String code : List.of("for (<cursor>", "for ( <cursor>) {}", "for (<cursor>;;) {}")) {
            assertSuggestions(code, context -> Lists.of(expressions, let));
        }
        for (String code : List.of("foreach (<cursor>", "foreach ( <cursor>) {}")) {
            assertSuggestions(code, context -> List.of(let));
        }
        assertSuggestions("foreach (let n <cursor>", context -> List.of());
        assertSuggestions("foreach (let n: <cursor>", context -> types);
    }

    @Test
    public void headerScopeTest() {
        for (String code : List.of(
                "for (let i = 0; <cursor>",
                "for (let i = 0; i < 2; <cursor>) {}")) {
            assertSuggestions(code, context -> Lists.of(expressions, new LocalVariableSuggestion(context, "i")));
        }
        for (String code : List.of(
                "for (let i = <cursor>; i < 2; i++) {}",
                "foreach (let i in <cursor>",
                "foreach (let i in <cursor>) {}",
                "foreach (let i in xs<cursor>) {}")) {
            assertSuggestions("let xs = [1]; " + code,
                    context -> Lists.of(expressions, new LocalVariableSuggestion(context, "xs")));
        }
    }

    @Test
    public void closedLoopScopeTest() {
        assertSuggestions("foreach (let i in [1]) { let x = i; }<cursor>", context -> statements);
        assertSuggestions("for (let i = 0; i < 2; i++) {}<cursor>", context -> statements);
    }

    @Test
    public void whileLoopTest() {
        assertSuggestions("""
                while (true) {
                    <cursor>
                }
                """,
                context -> loopStatements);
    }

    private void assertSuggestions(String code, Function<TestCompletionContext, List<Suggestion>> expectedFactory) {
        CompletionTestHelper.assertSuggestions(ApiRoot.class, code, expectedFactory);
    }

    public static class ApiRoot {}
}
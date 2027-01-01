package com.zergatul.scripting.tests.completion;

import com.zergatul.scripting.tests.completion.helpers.CompletionTestHelper;
import com.zergatul.scripting.tests.completion.helpers.Lists;
import com.zergatul.scripting.tests.completion.suggestions.FunctionSuggestion;
import com.zergatul.scripting.tests.completion.suggestions.LocalVariableSuggestion;
import com.zergatul.scripting.tests.completion.suggestions.StaticFieldSuggestion;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.zergatul.scripting.tests.completion.helpers.CommonSuggestions.expressions;
import static com.zergatul.scripting.tests.completion.helpers.CommonSuggestions.statements;
import static com.zergatul.scripting.tests.completion.helpers.CommonSuggestions.types;

public class ExpressionPositionTests {

    @Test
    public void initializerAndAssignmentTest() {
        for (String code : List.of(
                "let y = <cursor>",
                "let y: int = <cursor>",
                "x += <cursor>;",
                "x += <cursor>",
                "x ??= <cursor>;",
                "let y = (<cursor>);",
                "let y = !<cursor>;",
                "let y = - <cursor>;",
                "let y = true ? <cursor> : x;",
                "let y = true ? x : <cursor>;")) {
            assertExpression(code);
        }
    }

    @Test
    public void keywordOperandTest() {
        for (String keyword : List.of("return", "throw", "await")) {
            assertExpression(keyword + " <cursor>;");
            assertExpression(keyword + " <cursor>");
            assertExpression("{ " + keyword + " <cursor> }");
            assertExpression(keyword + " <cursor> x;");
            CompletionTestHelper.assertSuggestions(Object.class, keyword + "; <cursor>", context -> statements);
            CompletionTestHelper.assertSuggestions(Object.class, keyword + " new <cursor>;", context -> types);
            CompletionTestHelper.assertSuggestions(Object.class, "let x = 1; " + keyword + " x <cursor>;",
                    context -> List.of());
        }
        assertExpression("let y = await <cursor>;");
        assertExpression("let y = x ?? throw <cursor>;");
        assertExpression("{ return await <cursor> }");
        assertExpression("throw await <cursor>");
    }

    @Test
    public void keywordStatementStartTest() {
        for (String code : List.of("<cursor>await x;", "<cursor>return;", "ret<cursor>urn;")) {
            CompletionTestHelper.assertSuggestions(Object.class, "let x = 1; " + code,
                    context -> Lists.of(statements, new LocalVariableSuggestion(context, "x")));
        }
    }

    @Test
    public void unfinishedUnbracedBodyTest() {
        assertExpression("if (true) return <cursor>");
        assertExpression("{ if (true) throw <cursor> }");
        assertExpression("if (true) {} else await <cursor>");
        assertExpression("while (true) x = <cursor>");
        for (String code : List.of(
                "foreach (let i in [1]) throw <cursor>",
                "for (let i = 0; i < 2; i++) if (true) return <cursor>")) {
            CompletionTestHelper.assertSuggestions(Object.class, code,
                    context -> Lists.of(expressions, new LocalVariableSuggestion(context, "i")));
        }
    }

    @Test
    public void nonVoidReturnTest() {
        for (String code : List.of("return <cursor>;", "return <cursor>", "return <cursor> x;")) {
            CompletionTestHelper.assertSuggestions(Object.class, "function f(): int { let x = 1; " + code + " }",
                    context -> Lists.of(
                            expressions,
                            new FunctionSuggestion(context, "f"),
                            new LocalVariableSuggestion(context, "x")));
        }
    }

    @Test
    public void arrayTest() {
        for (String code : List.of(
                "let y = [<cursor>];",
                "let y = [x, <cursor>];",
                "let y = [x, <cursor>",
                "let y = [1, 2][<cursor>];",
                "let y = new int[<cursor>",
                "let y = new int[<cursor>];",
                "let y = new int[] { <cursor> };")) {
            assertExpression(code);
        }
    }

    @Test
    public void staticInitializerTest() {
        CompletionTestHelper.assertSuggestions(Object.class, "static s: int = <cursor>;",
                context -> Lists.of(expressions, new StaticFieldSuggestion(context, "s")));
    }

    @Test
    public void afterCompleteOperandTest() {
        for (String code : List.of(
                "let y = (x <cursor>);",
                "let y = [x <cursor>];",
                "let y = [x, x <cursor>];",
                "let y = [1][x <cursor>];",
                "let y = new int[x <cursor>];",
                "for (; x <cursor>; ) {}",
                "for (;; x++ <cursor>) {}",
                "foreach (let i in x <cursor>) {}",
                "while (x <cursor>) {}")) {
            CompletionTestHelper.assertSuggestions(Object.class, "let x = 1; " + code, context -> List.of());
        }
    }

    @Test
    public void conditionTest() {
        assertExpression("while (<cursor>) {}");
        CompletionTestHelper.assertSuggestions(Object.class, "for (let i = 0; <cursor>; i++) {}",
                context -> Lists.of(expressions, new LocalVariableSuggestion(context, "i")));
    }

    @Test
    public void castsAndPatternsTest() {
        for (String code : List.of(
                "let y = 1 as <cursor>;",
                "if (1 is <cursor>) {}",
                "if (1 is not <cursor>) {}")) {
            CompletionTestHelper.assertSuggestions(Object.class, code, context -> types);
        }
    }

    @Test
    public void incompleteStatementTest() {
        assertExpression("let y = <cursor>;");
        assertExpression("let y = x + <cursor>;");
        assertExpression("let y = <cursor>; let z = 2;");
        assertExpression("{ x += <cursor> }");
        assertExpression("{ x = <cursor> }");
        assertExpression("x = <cursor>\nlet z = 2;");
        assertExpression("{ x = x + <cursor> }");
        assertExpression("{ x += x + <cursor> }");
        assertExpression("{ let y = true ? <cursor> }");
        assertExpression("{ let y = <cursor>\n}");
        assertExpression("while (<cursor>");
        for (String code : List.of(
                "{ let y: <cursor> }",
                "{ let y = 1 as <cursor> }",
                "{ let y = 1 is <cursor> }",
                "{ let y = new <cursor> }",
                "if (1 is <cursor>",
                "if (1 is not <cursor>",
                "{ if (1 is <cursor> }")) {
            CompletionTestHelper.assertSuggestions(Object.class, code, context -> types);
        }
    }

    private void assertExpression(String code) {
        CompletionTestHelper.assertSuggestions(Object.class, "let x = 1; " + code,
                context -> Lists.of(expressions, new LocalVariableSuggestion(context, "x")));
    }
}
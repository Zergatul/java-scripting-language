package com.zergatul.scripting.tests.completion;

import com.zergatul.scripting.tests.completion.helpers.CompletionTestHelper;
import com.zergatul.scripting.tests.completion.helpers.Lists;
import com.zergatul.scripting.tests.completion.suggestions.LocalVariableSuggestion;
import com.zergatul.scripting.tests.completion.suggestions.StaticFieldSuggestion;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.zergatul.scripting.tests.completion.helpers.CommonSuggestions.expressions;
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
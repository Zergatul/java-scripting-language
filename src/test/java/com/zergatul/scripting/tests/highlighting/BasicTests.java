package com.zergatul.scripting.tests.highlighting;

import com.zergatul.scripting.SingleLineTextRange;
import com.zergatul.scripting.highlighting.SemanticToken;
import com.zergatul.scripting.highlighting.SemanticTokenModifier;
import com.zergatul.scripting.highlighting.SemanticTokenType;
import com.zergatul.scripting.tests.framework.ComparatorTest;
import com.zergatul.scripting.tests.highlighting.helpers.HighlightingHelper;
import org.junit.jupiter.api.Test;

import java.util.List;

public class BasicTests extends ComparatorTest {

    @Test
    public void multilineCommentTest1() {
        String code = """
                /* line1
                line2
                line3 */
                """;
        comparator.assertSemanticEquals(
                List.of(
                        new SemanticToken(SemanticTokenType.COMMENT, new SingleLineTextRange(1, 1, 0, 8)),
                        new SemanticToken(SemanticTokenType.COMMENT, new SingleLineTextRange(2, 1, 9, 5)),
                        new SemanticToken(SemanticTokenType.COMMENT, new SingleLineTextRange(3, 1, 15, 8))),
                highlight(code));
    }

    @Test
    public void multilineCommentTest2() {
        String code = """
                let a: int; /*
                line1
                line2
                line3
                */ let b: int;
                """;
        comparator.assertSemanticEquals(
                List.of(
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(1, 1, 0, 3)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, new SingleLineTextRange(1, 5, 4, 1)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(1, 6, 5, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.PREDEFINED_TYPE), new SingleLineTextRange(1, 8, 7, 3)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(1, 11, 10, 1)),
                        new SemanticToken(SemanticTokenType.COMMENT, new SingleLineTextRange(1, 13, 12, 2)),
                        new SemanticToken(SemanticTokenType.COMMENT, new SingleLineTextRange(2, 1, 15, 5)),
                        new SemanticToken(SemanticTokenType.COMMENT, new SingleLineTextRange(3, 1, 21, 5)),
                        new SemanticToken(SemanticTokenType.COMMENT, new SingleLineTextRange(4, 1, 27, 5)),
                        new SemanticToken(SemanticTokenType.COMMENT, new SingleLineTextRange(5, 1, 33, 2)),
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(5, 4, 36, 3)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, new SingleLineTextRange(5, 8, 40, 1)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(5, 9, 41, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.PREDEFINED_TYPE), new SingleLineTextRange(5, 11, 43, 3)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(5, 14, 46, 1))),
                highlight(code));
    }

    @Test
    public void unknownTypeTest() {
        String code = """
                let x: MyType;
                """;
        comparator.assertSemanticEquals(
                List.of(
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(1, 1, 0, 3)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, new SingleLineTextRange(1, 5, 4, 1)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(1, 6, 5, 1)),
                        new SemanticToken(SemanticTokenType.TYPE, new SingleLineTextRange(1, 8, 7, 6)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(1, 14, 13, 1))),
                highlight(code));
    }

    @Test
    public void genericFunctionTest1() {
        String code = """
                let func: int => int = (x) =>
                """;
        comparator.assertSemanticEquals(
                List.of(
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(1, 1, 0, 3)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, new SingleLineTextRange(1, 5, 4, 4)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(1, 9, 8, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.PREDEFINED_TYPE), new SingleLineTextRange(1, 11, 10, 3)),
                        new SemanticToken(SemanticTokenType.OPERATOR, new SingleLineTextRange(1, 15, 14, 2)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.PREDEFINED_TYPE), new SingleLineTextRange(1, 18, 17, 3)),
                        new SemanticToken(SemanticTokenType.OPERATOR, new SingleLineTextRange(1, 22, 21, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(1, 24, 23, 1)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, new SingleLineTextRange(1, 25, 24, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(1, 26, 25, 1)),
                        new SemanticToken(SemanticTokenType.OPERATOR, new SingleLineTextRange(1, 28, 27, 2))),
                highlight(code));
    }

    @Test
    public void genericFunctionTest2() {
        String code = """
                let func: int => int = (x) => x
                """;
        comparator.assertSemanticEquals(
                List.of(
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(1, 1, 0, 3)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, new SingleLineTextRange(1, 5, 4, 4)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(1, 9, 8, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.PREDEFINED_TYPE), new SingleLineTextRange(1, 11, 10, 3)),
                        new SemanticToken(SemanticTokenType.OPERATOR, new SingleLineTextRange(1, 15, 14, 2)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.PREDEFINED_TYPE), new SingleLineTextRange(1, 18, 17, 3)),
                        new SemanticToken(SemanticTokenType.OPERATOR, new SingleLineTextRange(1, 22, 21, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(1, 24, 23, 1)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, new SingleLineTextRange(1, 25, 24, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(1, 26, 25, 1)),
                        new SemanticToken(SemanticTokenType.OPERATOR, new SingleLineTextRange(1, 28, 27, 2)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, new SingleLineTextRange(1, 31, 30, 1))),
                highlight(code));
    }

    @Test
    public void classTest1() {
        String code = """
                class Region {
                    constructor() {
                        set
                    }
                    set(): void {}
                }
                """;
        comparator.assertSemanticEquals(
                List.of(
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(1, 1, 0, 5)),
                        new SemanticToken(SemanticTokenType.TYPE, new SingleLineTextRange(1, 7, 6, 6)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(1, 14, 13, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(2, 5, 19, 11)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(2, 16, 30, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(2, 17, 31, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(2, 19, 33, 1)),
                        new SemanticToken(SemanticTokenType.METHOD, new SingleLineTextRange(3, 9, 43, 3)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(4, 5, 51, 1)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, new SingleLineTextRange(5, 5, 57, 3)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(5, 8, 60, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(5, 9, 61, 1)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(5, 10, 62, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.PREDEFINED_TYPE), new SingleLineTextRange(5, 12, 64, 4)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(5, 17, 69, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(5, 18, 70, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(6, 1, 72, 1))),
                highlight(code));
    }

    @Test
    public void classTest2() {
        String code = """
                class Region {
                    x: int;
                    method(): void {
                        (x).toString();
                    }
                }
                """;
        comparator.assertSemanticEquals(
                List.of(
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(1, 1, 0, 5)),
                        new SemanticToken(SemanticTokenType.TYPE, new SingleLineTextRange(1, 7, 6, 6)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(1, 14, 13, 1)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, new SingleLineTextRange(2, 5, 19, 1)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(2, 6, 20, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.PREDEFINED_TYPE), new SingleLineTextRange(2, 8, 22, 3)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(2, 11, 25, 1)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, new SingleLineTextRange(3, 5, 31, 6)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(3, 11, 37, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(3, 12, 38, 1)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(3, 13, 39, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.PREDEFINED_TYPE), new SingleLineTextRange(3, 15, 41, 4)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(3, 20, 46, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(4, 9, 56, 1)),
                        new SemanticToken(SemanticTokenType.PROPERTY, new SingleLineTextRange(4, 10, 57, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(4, 11, 58, 1)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(4, 12, 59, 1)),
                        new SemanticToken(SemanticTokenType.METHOD, new SingleLineTextRange(4, 13, 60, 8)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(4, 21, 68, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(4, 22, 69, 1)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(4, 23, 70, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(5, 5, 76, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(6, 1, 78, 1))),
                highlight(code));
    }

    @Test
    public void newExpressionTest1() {
        String code = """
                let x = new
                """;
        comparator.assertSemanticEquals(
                List.of(
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(1, 1, 0, 3)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, new SingleLineTextRange(1, 5, 4, 1)),
                        new SemanticToken(SemanticTokenType.OPERATOR, new SingleLineTextRange(1, 7, 6, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.OPERATOR_LIKE), new SingleLineTextRange(1, 9, 8, 3))),
                highlight(code));
    }

    @Test
    public void newExpressionTest2() {
        String code = """
                let x = new X
                """;
        comparator.assertSemanticEquals(
                List.of(
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(1, 1, 0, 3)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, new SingleLineTextRange(1, 5, 4, 1)),
                        new SemanticToken(SemanticTokenType.OPERATOR, new SingleLineTextRange(1, 7, 6, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.OPERATOR_LIKE), new SingleLineTextRange(1, 9, 8, 3)),
                        new SemanticToken(SemanticTokenType.TYPE, new SingleLineTextRange(1, 13, 12, 1))),
                highlight(code));
    }

    @Test
    public void whileLoopTest() {
        String code = """
                while (true) ;
                """;
        comparator.assertSemanticEquals(
                List.of(
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(1, 1, 0, 5)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(1, 7, 6, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.VALUE), new SingleLineTextRange(1, 8, 7, 4)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(1, 12, 11, 1)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(1, 14, 13, 1))),
                highlight(code));
    }

    @Test
    public void externalTest() {
        String code = """
                api.test();
                """;
        comparator.assertSemanticEquals(
                List.of(
                        new SemanticToken(SemanticTokenType.IDENTIFIER, List.of(SemanticTokenModifier.EXTERNAL, SemanticTokenModifier.STATIC), new SingleLineTextRange(1, 1, 0, 3)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(1, 4, 3, 1)),
                        new SemanticToken(SemanticTokenType.METHOD, new SingleLineTextRange(1, 5, 4, 4)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(1, 9, 8, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(1, 10, 9, 1)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(1, 11, 10, 1))),
                highlight(code));
    }

    @Test
    public void staticVariableTest() {
        String code = """
                static x: int;
                x = 0;
                """;
        comparator.assertSemanticEquals(
                List.of(
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(1, 1, 0, 6)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, List.of(SemanticTokenModifier.STATIC), new SingleLineTextRange(1, 8, 7, 1)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(1, 9, 8, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.PREDEFINED_TYPE), new SingleLineTextRange(1, 11, 10, 3)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(1, 14, 13, 1)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, List.of(SemanticTokenModifier.STATIC), new SingleLineTextRange(2, 1, 15, 1)),
                        new SemanticToken(SemanticTokenType.OPERATOR, new SingleLineTextRange(2, 3, 17, 1)),
                        new SemanticToken(SemanticTokenType.NUMBER, new SingleLineTextRange(2, 5, 19, 1)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(2, 6, 20, 1))),
                highlight(code));
    }

    @Test
    public void implicitVoidFunctionTest() {
        comparator.assertSemanticEquals(
                List.of(
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(1, 1, 0, 8)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, List.of(SemanticTokenModifier.FUNCTION), new SingleLineTextRange(1, 10, 9, 4)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(1, 14, 13, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(1, 15, 14, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(1, 17, 16, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(1, 18, 17, 1))),
                highlight("function func() {}"));
    }

    @Test
    public void functionTest() {
        String code = """
                function func(): void{}
                func();
                """;
        comparator.assertSemanticEquals(
                List.of(
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(1, 1, 0, 8)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, List.of(SemanticTokenModifier.FUNCTION), new SingleLineTextRange(1, 10, 9, 4)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(1, 14, 13, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(1, 15, 14, 1)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(1, 16, 15, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.PREDEFINED_TYPE), new SingleLineTextRange(1, 18, 17, 4)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(1, 22, 21, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(1, 23, 22, 1)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, List.of(SemanticTokenModifier.FUNCTION), new SingleLineTextRange(2, 1, 24, 4)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(2, 5, 28, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(2, 6, 29, 1)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(2, 7, 30, 1))),
                highlight(code));
    }

    @Test
    public void unfinishedStaticVariableTest1() {
        String code = """
                static x: in
                api.test();
                """;
        comparator.assertSemanticEquals(
                List.of(
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(1, 1, 0, 6)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, List.of(SemanticTokenModifier.STATIC), new SingleLineTextRange(1, 8, 7, 1)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(1, 9, 8, 1)),
                        new SemanticToken(SemanticTokenType.TYPE, new SingleLineTextRange(1, 11, 10, 0)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, List.of(SemanticTokenModifier.EXTERNAL, SemanticTokenModifier.STATIC), new SingleLineTextRange(2, 1, 13, 3)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(2, 4, 16, 1)),
                        new SemanticToken(SemanticTokenType.METHOD, new SingleLineTextRange(2, 5, 17, 4)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(2, 9, 21, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(2, 10, 22, 1)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(2, 11, 23, 1))),
                highlight(code));
    }

    @Test
    public void unfinishedStaticVariableTest2() {
        String code = """
                static x: int =
                let show: boolean = true;
                """;
        comparator.assertSemanticEquals(
                List.of(
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(1, 1, 0, 6)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, List.of(SemanticTokenModifier.STATIC), new SingleLineTextRange(1, 8, 7, 1)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(1, 9, 8, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.PREDEFINED_TYPE), new SingleLineTextRange(1, 11, 10, 3)),
                        new SemanticToken(SemanticTokenType.OPERATOR, new SingleLineTextRange(1, 15, 14, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(2, 1, 16, 3)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, new SingleLineTextRange(2, 5, 20, 4)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(2, 9, 24, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.PREDEFINED_TYPE), new SingleLineTextRange(2, 11, 26, 7)),
                        new SemanticToken(SemanticTokenType.OPERATOR, new SingleLineTextRange(2, 19, 34, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.VALUE), new SingleLineTextRange(2, 21, 36, 4)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(2, 25, 40, 1))),
                highlight(code));
    }

    @Test
    public void unfinishedFunctionTest() {
        String code = """
                function f
                api.test();
                """;
        comparator.assertSemanticEquals(
                List.of(
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(1, 1, 0, 8)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, List.of(SemanticTokenModifier.FUNCTION), new SingleLineTextRange(1, 10, 9, 1)),
                        new SemanticToken(SemanticTokenType.TYPE, new SingleLineTextRange(1, 11, 10, 0)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, List.of(SemanticTokenModifier.EXTERNAL, SemanticTokenModifier.STATIC), new SingleLineTextRange(2, 1, 11, 3)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(2, 4, 14, 1)),
                        new SemanticToken(SemanticTokenType.METHOD, new SingleLineTextRange(2, 5, 15, 4)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(2, 9, 19, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(2, 10, 20, 1)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(2, 11, 21, 1))),
                highlight(code));
    }

    @Test
    public void classInheritanceTest() {
        String code = """
                class ClassA {}
                class ClassB : ClassA {
                    constructor() : base() {}
                }
                """;
        comparator.assertSemanticEquals(
                List.of(
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(1, 1, 0, 5)),
                        new SemanticToken(SemanticTokenType.TYPE, new SingleLineTextRange(1, 7, 6, 6)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(1, 14, 13, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(1, 15, 14, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(2, 1, 16, 5)),
                        new SemanticToken(SemanticTokenType.TYPE, new SingleLineTextRange(2, 7, 22, 6)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(2, 14, 29, 1)),
                        new SemanticToken(SemanticTokenType.TYPE, new SingleLineTextRange(2, 16, 31, 6)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(2, 23, 38, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(3, 5, 44, 11)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(3, 16, 55, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(3, 17, 56, 1)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(3, 19, 58, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(3, 21, 60, 4)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(3, 25, 64, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(3, 26, 65, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(3, 28, 67, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(3, 29, 68, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(4, 1, 70, 1))),
                highlight(code));
    }

    @Test
    public void baseMethodClassTest() {
        String code = """
                class ClassA {
                    method(): void {
                        base.toString();
                    }
                }
                """;
        comparator.assertSemanticEquals(
                List.of(
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(1, 1, 0, 5)),
                        new SemanticToken(SemanticTokenType.TYPE, new SingleLineTextRange(1, 7, 6, 6)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(1, 14, 13, 1)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, new SingleLineTextRange(2, 5, 19, 6)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(2, 11, 25, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(2, 12, 26, 1)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(2, 13, 27, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.PREDEFINED_TYPE), new SingleLineTextRange(2, 15, 29, 4)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(2, 20, 34, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(3, 9, 44, 4)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(3, 13, 48, 1)),
                        new SemanticToken(SemanticTokenType.METHOD, new SingleLineTextRange(3, 14, 49, 8)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(3, 22, 57, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(3, 23, 58, 1)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(3, 24, 59, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(4, 5, 65, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(5, 1, 67, 1))),
                highlight(code));
    }

    @Test
    public void extensionBlockTest() {
        String code = """
                extension(int) {
                    aaa(): int = this + 10;
                }
                """;
        comparator.assertSemanticEquals(
                List.of(
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(1, 1, 0, 9)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(1, 10, 9, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.PREDEFINED_TYPE), new SingleLineTextRange(1, 11, 10, 3)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(1, 14, 13, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(1, 16, 15, 1)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, new SingleLineTextRange(2, 5, 21, 3)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(2, 8, 24, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(2, 9, 25, 1)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(2, 10, 26, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.PREDEFINED_TYPE), new SingleLineTextRange(2, 12, 28, 3)),
                        new SemanticToken(SemanticTokenType.OPERATOR, new SingleLineTextRange(2, 16, 32, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(2, 18, 34, 4)),
                        new SemanticToken(SemanticTokenType.OPERATOR, new SingleLineTextRange(2, 23, 39, 1)),
                        new SemanticToken(SemanticTokenType.NUMBER, new SingleLineTextRange(2, 25, 41, 2)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(2, 27, 43, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(3, 1, 45, 1))),
                highlight(code));
    }

    @Test
    public void wildcardImportTest() {
        comparator.assertSemanticEquals(
                List.of(
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(1, 1, 0, 6)),
                        new SemanticToken(SemanticTokenType.TYPE, new SingleLineTextRange(1, 8, 7, 4)),
                        new SemanticToken(SemanticTokenType.TYPE, new SingleLineTextRange(1, 12, 11, 1)),
                        new SemanticToken(SemanticTokenType.TYPE, new SingleLineTextRange(1, 13, 12, 4)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(1, 17, 16, 1)),
                        new SemanticToken(SemanticTokenType.OPERATOR, new SingleLineTextRange(1, 18, 17, 1)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(1, 19, 18, 1))),
                highlight("import java.util.*;"));
    }

    @Test
    public void genericArgumentsTest() {
        comparator.assertSemanticEquals(
                List.of(
                        new SemanticToken(SemanticTokenType.TYPE, new SingleLineTextRange(1, 10, 9, 3)),
                        new SemanticToken(SemanticTokenType.OPERATOR, new SingleLineTextRange(1, 13, 12, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.PREDEFINED_TYPE), new SingleLineTextRange(1, 14, 13, 3)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(1, 17, 16, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.PREDEFINED_TYPE), new SingleLineTextRange(1, 19, 18, 6)),
                        new SemanticToken(SemanticTokenType.OPERATOR, new SingleLineTextRange(1, 25, 24, 1))),
                highlight("type M = Map<int, string>;").subList(3, 9));
    }

    @Test
    public void methodTypeArgumentsTest() {
        comparator.assertSemanticEquals(
                List.of(
                        new SemanticToken(SemanticTokenType.OPERATOR, new SingleLineTextRange(2, 8, 27, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.PREDEFINED_TYPE), new SingleLineTextRange(2, 9, 28, 6)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(2, 15, 34, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.PREDEFINED_TYPE), new SingleLineTextRange(2, 17, 36, 3)),
                        new SemanticToken(SemanticTokenType.OPERATOR, new SingleLineTextRange(2, 20, 39, 1))),
                highlight("import java.util.*;\nMap::of<string, int>();").subList(10, 15));
    }

    @Test
    public void typeAliasTest() {
        String code = """
                type Int = int;
                let x: Int;
                """;
        comparator.assertSemanticEquals(
                List.of(
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(1, 1, 0, 4)),
                        new SemanticToken(SemanticTokenType.TYPE, new SingleLineTextRange(1, 6, 5, 3)),
                        new SemanticToken(SemanticTokenType.OPERATOR, new SingleLineTextRange(1, 10, 9, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.PREDEFINED_TYPE), new SingleLineTextRange(1, 12, 11, 3)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(1, 15, 14, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(2, 1, 16, 3)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, new SingleLineTextRange(2, 5, 20, 1)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(2, 6, 21, 1)),
                        new SemanticToken(SemanticTokenType.TYPE, new SingleLineTextRange(2, 8, 23, 3)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(2, 11, 26, 1))),
                highlight(code));
    }

    @Test
    public void tryStatementTest() {
        String code = """
                try {} catch (e) {} finally {}
                """;
        comparator.assertSemanticEquals(
                List.of(
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(1, 1, 0, 3)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(1, 5, 4, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(1, 6, 5, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(1, 8, 7, 5)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(1, 14, 13, 1)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, new SingleLineTextRange(1, 15, 14, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(1, 16, 15, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(1, 18, 17, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(1, 19, 18, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(1, 21, 20, 7)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(1, 29, 28, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(1, 30, 29, 1))),
                highlight(code));
    }

    private List<SemanticToken> highlight(String code) {
        return HighlightingHelper.highlight(ApiRoot.class, code);
    }

    public static class ApiRoot {
        public static Api api = new Api();
    }

    public static class Api {
        public void test() {}
    }
}
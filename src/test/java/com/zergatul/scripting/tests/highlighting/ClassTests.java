package com.zergatul.scripting.tests.highlighting;

import com.zergatul.scripting.SingleLineTextRange;
import com.zergatul.scripting.highlighting.SemanticToken;
import com.zergatul.scripting.highlighting.SemanticTokenModifier;
import com.zergatul.scripting.highlighting.SemanticTokenType;
import com.zergatul.scripting.tests.framework.ComparatorTest;
import com.zergatul.scripting.tests.highlighting.helpers.HighlightingHelper;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

public class ClassTests extends ComparatorTest {

    @Test
    public void visibilityModifiersTest() {
        String code = """
                class Class {
                    public field: int;
                    protected constructor() {}
                    private method(): void {}
                }
                """;
        comparator.assertSemanticEquals(
                List.of(
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(1, 1, 0, 5)),
                        new SemanticToken(SemanticTokenType.TYPE, new SingleLineTextRange(1, 7, 6, 5)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(1, 13, 12, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(2, 5, 18, 6)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, new SingleLineTextRange(2, 12, 25, 5)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(2, 17, 30, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.PREDEFINED_TYPE), new SingleLineTextRange(2, 19, 32, 3)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(2, 22, 35, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(3, 5, 41, 9)),
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(3, 15, 51, 11)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(3, 26, 62, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(3, 27, 63, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(3, 29, 65, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(3, 30, 66, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(4, 5, 72, 7)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, new SingleLineTextRange(4, 13, 80, 6)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(4, 19, 86, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(4, 20, 87, 1)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(4, 21, 88, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.PREDEFINED_TYPE), new SingleLineTextRange(4, 23, 90, 4)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(4, 28, 95, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(4, 29, 96, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(5, 1, 98, 1))),
                highlight(code));
    }

    @Test
    public void binaryOperatorTest() {
        String code = """
                class MyClass {
                    operator [+] (left: MyClass, right: MyClass): MyClass {
                        return new MyClass();
                    }
                }
                """;
        comparator.assertSemanticEquals(
                List.of(
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(1, 1, 0, 5)),
                        new SemanticToken(SemanticTokenType.TYPE, new SingleLineTextRange(1, 7, 6, 7)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(1, 15, 14, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(2, 5, 20, 8)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(2, 14, 29, 1)),
                        new SemanticToken(SemanticTokenType.OPERATOR, new SingleLineTextRange(2, 15, 30, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(2, 16, 31, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(2, 18, 33, 1)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, new SingleLineTextRange(2, 19, 34, 4)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(2, 23, 38, 1)),
                        new SemanticToken(SemanticTokenType.TYPE, new SingleLineTextRange(2, 25, 40, 7)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(2, 32, 47, 1)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, new SingleLineTextRange(2, 34, 49, 5)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(2, 39, 54, 1)),
                        new SemanticToken(SemanticTokenType.TYPE, new SingleLineTextRange(2, 41, 56, 7)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(2, 48, 63, 1)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(2, 49, 64, 1)),
                        new SemanticToken(SemanticTokenType.TYPE, new SingleLineTextRange(2, 51, 66, 7)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(2, 59, 74, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(3, 9, 84, 6)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.OPERATOR_LIKE), new SingleLineTextRange(3, 16, 91, 3)),
                        new SemanticToken(SemanticTokenType.TYPE, new SingleLineTextRange(3, 20, 95, 7)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(3, 27, 102, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(3, 28, 103, 1)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(3, 29, 104, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(4, 5, 110, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(5, 1, 112, 1))),
                highlight(code));
    }

    private List<SemanticToken> highlight(String code) {
        return HighlightingHelper.highlight(ApiRoot.class, code);
    }

    public static class ApiRoot {}
}
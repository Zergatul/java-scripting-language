package com.zergatul.scripting.tests.highlighting;

import com.zergatul.scripting.SingleLineTextRange;
import com.zergatul.scripting.highlighting.SemanticToken;
import com.zergatul.scripting.highlighting.SemanticTokenModifier;
import com.zergatul.scripting.highlighting.SemanticTokenType;
import com.zergatul.scripting.tests.framework.ComparatorTest;
import com.zergatul.scripting.tests.highlighting.helpers.HighlightingHelper;
import org.junit.jupiter.api.Test;

import java.util.List;

public class IsExpressionTests extends ComparatorTest {

    @Test
    public void constantPatternTest() {
        String code = """
                let x: int;
                if (x is "100") {}
                """;
        comparator.assertSemanticEquals(
                List.of(
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(1, 1, 0, 3)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, new SingleLineTextRange(1, 5, 4, 1)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(1, 6, 5, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.PREDEFINED_TYPE), new SingleLineTextRange(1, 8, 7, 3)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(1, 11, 10, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(2, 1, 12, 2)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(2, 4, 15, 1)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, new SingleLineTextRange(2, 5, 16, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.OPERATOR_LIKE), new SingleLineTextRange(2, 7, 18, 2)),
                        new SemanticToken(SemanticTokenType.STRING, new SingleLineTextRange(2, 10, 21, 5)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(2, 15, 26, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(2, 17, 28, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(2, 18, 29, 1))),
                highlight(code));
    }

    @Test
    public void notPatternTest() {
        String code = """
                let str: string;
                if (str is not null) {}
                """;
        comparator.assertSemanticEquals(
                List.of(
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(1, 1, 0, 3)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, new SingleLineTextRange(1, 5, 4, 3)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(1, 8, 7, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.PREDEFINED_TYPE), new SingleLineTextRange(1, 10, 9, 6)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(1, 16, 15, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(2, 1, 17, 2)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(2, 4, 20, 1)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, new SingleLineTextRange(2, 5, 21, 3)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.OPERATOR_LIKE), new SingleLineTextRange(2, 9, 25, 2)),
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(2, 12, 28, 3)),
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(2, 16, 32, 4)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(2, 20, 36, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(2, 22, 38, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(2, 23, 39, 1))),
                highlight(code));
    }

    @Test
    public void declarationPatternTest() {
        String code = """
                let o: string;
                if (o is not string str) {}
                """;
        comparator.assertSemanticEquals(
                List.of(
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(1, 1, 0, 3)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, new SingleLineTextRange(1, 5, 4, 1)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(1, 6, 5, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.PREDEFINED_TYPE), new SingleLineTextRange(1, 8, 7, 6)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(1, 14, 13, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(2, 1, 15, 2)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(2, 4, 18, 1)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, new SingleLineTextRange(2, 5, 19, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.OPERATOR_LIKE), new SingleLineTextRange(2, 7, 21, 2)),
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(2, 10, 24, 3)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.PREDEFINED_TYPE), new SingleLineTextRange(2, 14, 28, 6)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, new SingleLineTextRange(2, 21, 35, 3)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(2, 24, 38, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(2, 26, 40, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(2, 27, 41, 1))),
                highlight(code));
    }

    private List<SemanticToken> highlight(String code) {
        return HighlightingHelper.highlight(ApiRoot.class, code);
    }

    public static class ApiRoot {}
}
package com.zergatul.scripting.tests.highlighting;

import com.zergatul.scripting.SingleLineTextRange;
import com.zergatul.scripting.highlighting.SemanticToken;
import com.zergatul.scripting.highlighting.SemanticTokenModifier;
import com.zergatul.scripting.highlighting.SemanticTokenType;
import com.zergatul.scripting.tests.framework.ComparatorTest;
import com.zergatul.scripting.tests.highlighting.helpers.HighlightingHelper;
import org.junit.jupiter.api.Test;

import java.util.List;

public class ExtensionTests extends ComparatorTest {

    @Test
    public void basicTest() {
        String code = """
                extension(string) {
                    operator [+] (str: string): int = 0;
                    operator [/] (str: string, ch: char): string[] = str.split(ch);
                    len(): int = this.length;
                }
                """;
        comparator.assertSemanticEquals(
                List.of(
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(1, 1, 0, 9)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(1, 10, 9, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.PREDEFINED_TYPE), new SingleLineTextRange(1, 11, 10, 6)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(1, 17, 16, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(1, 19, 18, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(2, 5, 24, 8)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(2, 14, 33, 1)),
                        new SemanticToken(SemanticTokenType.OPERATOR, new SingleLineTextRange(2, 15, 34, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(2, 16, 35, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(2, 18, 37, 1)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, new SingleLineTextRange(2, 19, 38, 3)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(2, 22, 41, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.PREDEFINED_TYPE), new SingleLineTextRange(2, 24, 43, 6)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(2, 30, 49, 1)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(2, 31, 50, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.PREDEFINED_TYPE), new SingleLineTextRange(2, 33, 52, 3)),
                        new SemanticToken(SemanticTokenType.OPERATOR, new SingleLineTextRange(2, 37, 56, 1)),
                        new SemanticToken(SemanticTokenType.NUMBER, new SingleLineTextRange(2, 39, 58, 1)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(2, 40, 59, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(3, 5, 65, 8)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(3, 14, 74, 1)),
                        new SemanticToken(SemanticTokenType.OPERATOR, new SingleLineTextRange(3, 15, 75, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(3, 16, 76, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(3, 18, 78, 1)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, new SingleLineTextRange(3, 19, 79, 3)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(3, 22, 82, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.PREDEFINED_TYPE), new SingleLineTextRange(3, 24, 84, 6)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(3, 30, 90, 1)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, new SingleLineTextRange(3, 32, 92, 2)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(3, 34, 94, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.PREDEFINED_TYPE), new SingleLineTextRange(3, 36, 96, 4)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(3, 40, 100, 1)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(3, 41, 101, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.PREDEFINED_TYPE), new SingleLineTextRange(3, 43, 103, 6)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(3, 49, 109, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(3, 50, 110, 1)),
                        new SemanticToken(SemanticTokenType.OPERATOR, new SingleLineTextRange(3, 52, 112, 1)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, new SingleLineTextRange(3, 54, 114, 3)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(3, 57, 117, 1)),
                        new SemanticToken(SemanticTokenType.METHOD, new SingleLineTextRange(3, 58, 118, 5)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(3, 63, 123, 1)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, new SingleLineTextRange(3, 64, 124, 2)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(3, 66, 126, 1)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(3, 67, 127, 1)),
                        new SemanticToken(SemanticTokenType.IDENTIFIER, new SingleLineTextRange(4, 5, 133, 3)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(4, 8, 136, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(4, 9, 137, 1)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(4, 10, 138, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, List.of(SemanticTokenModifier.PREDEFINED_TYPE), new SingleLineTextRange(4, 12, 140, 3)),
                        new SemanticToken(SemanticTokenType.OPERATOR, new SingleLineTextRange(4, 16, 144, 1)),
                        new SemanticToken(SemanticTokenType.KEYWORD, new SingleLineTextRange(4, 18, 146, 4)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(4, 22, 150, 1)),
                        new SemanticToken(SemanticTokenType.PROPERTY, new SingleLineTextRange(4, 23, 151, 6)),
                        new SemanticToken(SemanticTokenType.SEPARATOR, new SingleLineTextRange(4, 29, 157, 1)),
                        new SemanticToken(SemanticTokenType.BRACKET, new SingleLineTextRange(5, 1, 159, 1))),
                highlight(code));
    }

    private List<SemanticToken> highlight(String code) {
        return HighlightingHelper.highlight(ApiRoot.class, code);
    }

    public static class ApiRoot {}
}
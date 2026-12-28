package com.zergatul.scripting.tests.parser;

import com.zergatul.scripting.DiagnosticMessage;
import com.zergatul.scripting.SingleLineTextRange;
import com.zergatul.scripting.lexer.*;
import com.zergatul.scripting.parser.ParserErrors;
import com.zergatul.scripting.parser.ParserOutput;
import com.zergatul.scripting.parser.PredefinedType;
import com.zergatul.scripting.parser.nodes.*;
import org.junit.jupiter.api.Test;

import java.util.List;

public class FunctionTests extends ParserTestBase {

    @Test
    public void functionTest1() {
        ParserOutput result = parse("function a(): void{}");
        comparator.assertEquals(List.of(), result.diagnostics());
        comparator.assertEquals(
                new CompilationUnitNode(
                        new CompilationUnitMembersListNode(List.of(
                                new FunctionNode(
                                        new ModifiersNode(List.of(), new SingleLineTextRange(1, 1, 0, 0)),
                                        new Token(TokenType.FUNCTION, new SingleLineTextRange(1, 1, 0, 8))
                                                .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 9, 8, 1))),
                                        new NameExpressionNode(
                                                new ValueToken(TokenType.IDENTIFIER, "a", new SingleLineTextRange(1, 10, 9, 1))),
                                        new ParameterListNode(
                                                new Token(TokenType.LEFT_PARENTHESES, new SingleLineTextRange(1, 11, 10, 1)),
                                                SeparatedList.of(),
                                                new Token(TokenType.RIGHT_PARENTHESES, new SingleLineTextRange(1, 12, 11, 1))),
                                        new Token(TokenType.COLON, new SingleLineTextRange(1, 13, 12, 1))
                                                .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 14, 13, 1))),
                                        new VoidTypeNode(
                                                new Token(TokenType.VOID, new SingleLineTextRange(1, 15, 14, 4))),
                                        null,
                                        new BlockStatementNode(
                                                new Token(TokenType.LEFT_CURLY_BRACKET, new SingleLineTextRange(1, 19, 18, 1)),
                                                List.of(),
                                                new Token(TokenType.RIGHT_CURLY_BRACKET, new SingleLineTextRange(1, 20, 19, 1))))),
                                new SingleLineTextRange(1, 1, 0, 20)),
                        new StatementsListNode(List.of(), new SingleLineTextRange(1, 21, 20, 0)),
                        new EndOfFileToken(new SingleLineTextRange(1, 21, 20, 0))),
                result.unit());
    }

    @Test
    public void functionTest2() {
        ParserOutput result = parse("function a(b: int[][][], s: string): int[][][] {}");
        comparator.assertEquals(List.of(), result.diagnostics());
        comparator.assertEquals(
                new CompilationUnitNode(
                        new CompilationUnitMembersListNode(List.of(
                                new FunctionNode(
                                        new ModifiersNode(List.of(), new SingleLineTextRange(1, 1, 0, 0)),
                                        new Token(TokenType.FUNCTION, new SingleLineTextRange(1, 1, 0, 8))
                                                .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 9, 8, 1))),
                                        new NameExpressionNode(
                                                new ValueToken(TokenType.IDENTIFIER, "a", new SingleLineTextRange(1, 10, 9, 1))),
                                        new ParameterListNode(
                                                new Token(TokenType.LEFT_PARENTHESES, new SingleLineTextRange(1, 11, 10, 1)),
                                                SeparatedList.of(
                                                        ParameterNode.class,
                                                        new ParameterNode(
                                                                new NameExpressionNode(
                                                                        new ValueToken(TokenType.IDENTIFIER, "b", new SingleLineTextRange(1, 12, 11, 1))),
                                                                new Token(TokenType.COLON, new SingleLineTextRange(1, 13, 12, 1))
                                                                        .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 14, 13, 1))),
                                                                new ArrayTypeNode(
                                                                        new ArrayTypeNode(
                                                                                new ArrayTypeNode(
                                                                                        new PredefinedTypeNode(
                                                                                                new Token(TokenType.INT, new SingleLineTextRange(1, 15, 14, 3)),
                                                                                                PredefinedType.INT),
                                                                                        new Token(TokenType.LEFT_SQUARE_BRACKET, new SingleLineTextRange(1, 18, 17, 1)),
                                                                                        new Token(TokenType.RIGHT_SQUARE_BRACKET, new SingleLineTextRange(1, 19, 18, 1)),
                                                                                        new SingleLineTextRange(1, 15, 14, 5)),
                                                                                new Token(TokenType.LEFT_SQUARE_BRACKET, new SingleLineTextRange(1, 20, 19, 1)),
                                                                                new Token(TokenType.RIGHT_SQUARE_BRACKET, new SingleLineTextRange(1, 21, 20, 1)),
                                                                                new SingleLineTextRange(1, 15, 14, 7)),
                                                                        new Token(TokenType.LEFT_SQUARE_BRACKET, new SingleLineTextRange(1, 22, 21, 1)),
                                                                        new Token(TokenType.RIGHT_SQUARE_BRACKET, new SingleLineTextRange(1, 23, 22, 1)),
                                                                        new SingleLineTextRange(1, 15, 14, 9))),
                                                        new Token(TokenType.COMMA, new SingleLineTextRange(1, 24, 23, 1))
                                                                .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 25, 24, 1))),
                                                        new ParameterNode(
                                                                new NameExpressionNode(
                                                                        new ValueToken(TokenType.IDENTIFIER, "s", new SingleLineTextRange(1, 26, 25, 1))),
                                                                new Token(TokenType.COLON, new SingleLineTextRange(1, 27, 26, 1))
                                                                        .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 28, 27, 1))),
                                                                new PredefinedTypeNode(
                                                                        new Token(TokenType.STRING, new SingleLineTextRange(1, 29, 28, 6)),
                                                                        PredefinedType.STRING))),
                                                new Token(TokenType.RIGHT_PARENTHESES, new SingleLineTextRange(1, 35, 34, 1))),
                                        new Token(TokenType.COLON, new SingleLineTextRange(1, 36, 35, 1))
                                                .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 37, 36, 1))),
                                        new ArrayTypeNode(
                                                new ArrayTypeNode(
                                                        new ArrayTypeNode(
                                                                new PredefinedTypeNode(
                                                                        new Token(TokenType.INT, new SingleLineTextRange(1, 38, 37, 3)),
                                                                        PredefinedType.INT),
                                                                new Token(TokenType.LEFT_SQUARE_BRACKET, new SingleLineTextRange(1, 41, 40, 1)),
                                                                new Token(TokenType.RIGHT_SQUARE_BRACKET, new SingleLineTextRange(1, 42, 41, 1)),
                                                                new SingleLineTextRange(1, 38, 37, 5)),
                                                        new Token(TokenType.LEFT_SQUARE_BRACKET, new SingleLineTextRange(1, 43, 42, 1)),
                                                        new Token(TokenType.RIGHT_SQUARE_BRACKET, new SingleLineTextRange(1, 44, 43, 1)),
                                                        new SingleLineTextRange(1, 38, 37, 7)),
                                                new Token(TokenType.LEFT_SQUARE_BRACKET, new SingleLineTextRange(1, 45, 44, 1)),
                                                new Token(TokenType.RIGHT_SQUARE_BRACKET, new SingleLineTextRange(1, 46, 45, 1))
                                                        .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 47, 46, 1))),
                                                new SingleLineTextRange(1, 38, 37, 9)),
                                        null,
                                        new BlockStatementNode(
                                                new Token(TokenType.LEFT_CURLY_BRACKET, new SingleLineTextRange(1, 48, 47, 1)),
                                                List.of(),
                                                new Token(TokenType.RIGHT_CURLY_BRACKET, new SingleLineTextRange(1, 49, 48, 1))))),
                                new SingleLineTextRange(1, 1, 0, 49)),
                        new StatementsListNode(List.of(), new SingleLineTextRange(1, 50, 49, 0)),
                        new EndOfFileToken(new SingleLineTextRange(1, 50, 49, 0))),
                result.unit());
    }

    @Test
    public void functionAfterVariableTest() {
        ParserOutput result = parse("""
                let x: int = 0;
                function func(): int {}
                """);
        comparator.assertEquals(List.of(
                new DiagnosticMessage(
                        ParserErrors.StatementExpected,
                        new SingleLineTextRange(2, 1, 16, 8),
                        "function")),
                result.diagnostics().stream().limit(1).toList());
    }
}
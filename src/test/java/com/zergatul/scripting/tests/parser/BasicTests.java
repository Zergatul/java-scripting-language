package com.zergatul.scripting.tests.parser;

import com.zergatul.scripting.DiagnosticMessage;
import com.zergatul.scripting.MultiLineTextRange;
import com.zergatul.scripting.SingleLineTextRange;
import com.zergatul.scripting.lexer.*;
import com.zergatul.scripting.parser.*;
import com.zergatul.scripting.parser.nodes.*;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

public class BasicTests extends ParserTestBase {

    @Test
    public void emptyCodeTest() {
        ParserOutput result = parse("");
        comparator.assertEquals(List.of(), result.diagnostics());
        comparator.assertEquals(
                new CompilationUnitNode(
                        new CompilationUnitMembersListNode(List.of(), new SingleLineTextRange(1, 1, 0, 0)),
                        new StatementsListNode(List.of(), new SingleLineTextRange(1, 1, 0, 0)),
                        new EndOfFileToken(new SingleLineTextRange(1, 1, 0, 0))),
                result.unit());
    }

    @Test
    public void emptyBlockStatementTest() {
        ParserOutput result = parse("{}");
        comparator.assertEquals(List.of(), result.diagnostics());
        comparator.assertEquals(
                new CompilationUnitNode(
                        new CompilationUnitMembersListNode(List.of(), new SingleLineTextRange(1, 1, 0, 0)),
                        new StatementsListNode(List.of(
                                new BlockStatementNode(
                                        new Token(TokenType.LEFT_CURLY_BRACKET, new SingleLineTextRange(1, 1, 0, 1)),
                                        List.of(),
                                        new Token(TokenType.RIGHT_CURLY_BRACKET, new SingleLineTextRange(1, 2, 1, 1)))),
                                new SingleLineTextRange(1, 1, 0, 2)),
                        new EndOfFileToken(new SingleLineTextRange(1, 3, 2, 0))),
                result.unit());
    }

    @Test
    public void simpleVariableDeclarationTest() {
        ParserOutput result = parse("let x: int;");
        comparator.assertEquals(List.of(), result.diagnostics());
        comparator.assertEquals(
                new CompilationUnitNode(
                        new CompilationUnitMembersListNode(List.of(), new SingleLineTextRange(1, 1, 0, 0)),
                        new StatementsListNode(List.of(
                                new VariableDeclarationNode(
                                        new Token(TokenType.LET, new SingleLineTextRange(1, 1, 0, 3))
                                                .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 4, 3, 1))),
                                        new NameExpressionNode(
                                                new ValueToken(TokenType.IDENTIFIER, "x", new SingleLineTextRange(1, 5, 4, 1))),
                                        new Token(TokenType.COLON, new SingleLineTextRange(1, 6, 5, 1))
                                                .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 7, 6, 1))),
                                        new PredefinedTypeNode(
                                                new Token(TokenType.INT, new SingleLineTextRange(1, 8, 7, 3)),
                                                PredefinedType.INT),
                                        null,
                                        null,
                                        new Token(TokenType.SEMICOLON, new SingleLineTextRange(1, 11, 10, 1)))),
                                new SingleLineTextRange(1, 1, 0, 11)),
                        new EndOfFileToken(new SingleLineTextRange(1, 12, 11, 0))),
                result.unit());
    }

    @Test
    public void simpleVariableDeclarationWithInitializerTest() {
        ParserOutput result = parse("let x: int = 10;");
        comparator.assertEquals(List.of(), result.diagnostics());
        comparator.assertEquals(
                new CompilationUnitNode(
                        new CompilationUnitMembersListNode(List.of(), new SingleLineTextRange(1, 1, 0, 0)),
                        new StatementsListNode(List.of(
                                new VariableDeclarationNode(
                                        new Token(TokenType.LET, new SingleLineTextRange(1, 1, 0, 3))
                                                .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 4, 3, 1))),
                                        new NameExpressionNode(
                                                new ValueToken(TokenType.IDENTIFIER, "x", new SingleLineTextRange(1, 5, 4, 1))),
                                        new Token(TokenType.COLON, new SingleLineTextRange(1, 6, 5, 1))
                                                .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 7, 6, 1))),
                                        new PredefinedTypeNode(
                                                new Token(TokenType.INT, new SingleLineTextRange(1, 8, 7, 3))
                                                        .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 11, 10, 1))),
                                                PredefinedType.INT),
                                        new Token(TokenType.EQUAL, new SingleLineTextRange(1, 12, 11, 1))
                                                .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 13, 12, 1))),
                                        new IntegerLiteralExpressionNode(
                                                null,
                                                new ValueToken(TokenType.INTEGER_LITERAL, "10", new SingleLineTextRange(1, 14, 13, 2))),
                                        new Token(TokenType.SEMICOLON, new SingleLineTextRange(1, 16, 15, 1)))),
                                new SingleLineTextRange(1, 1, 0, 16)),
                        new EndOfFileToken(new SingleLineTextRange(1, 17, 16, 0))),
                result.unit());
    }

    @Test
    public void arrayVariableDeclarationTest() {
        ParserOutput result = parse("let x: int[][];");
        comparator.assertEquals(List.of(), result.diagnostics());
        comparator.assertEquals(
                new CompilationUnitNode(
                        new CompilationUnitMembersListNode(List.of(), new SingleLineTextRange(1, 1, 0, 0)),
                        new StatementsListNode(List.of(
                                new VariableDeclarationNode(
                                        new Token(TokenType.LET, new SingleLineTextRange(1, 1, 0, 3))
                                                .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 4, 3, 1))),
                                        new NameExpressionNode(
                                                new ValueToken(TokenType.IDENTIFIER, "x", new SingleLineTextRange(1, 5, 4, 1))),
                                        new Token(TokenType.COLON, new SingleLineTextRange(1, 6, 5, 1))
                                                .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 7, 6, 1))),
                                        new ArrayTypeNode(
                                                new ArrayTypeNode(
                                                        new PredefinedTypeNode(
                                                                new Token(TokenType.INT, new SingleLineTextRange(1, 8, 7, 3)),
                                                                PredefinedType.INT),
                                                        new Token(TokenType.LEFT_SQUARE_BRACKET, new SingleLineTextRange(1, 11, 10, 1)),
                                                        new Token(TokenType.RIGHT_SQUARE_BRACKET, new SingleLineTextRange(1, 12, 11, 1)),
                                                        new SingleLineTextRange(1, 8, 7, 5)),
                                                new Token(TokenType.LEFT_SQUARE_BRACKET, new SingleLineTextRange(1, 13, 12, 1)),
                                                new Token(TokenType.RIGHT_SQUARE_BRACKET, new SingleLineTextRange(1, 14, 13, 1)),
                                                new SingleLineTextRange(1, 8, 7, 7)),
                                        null,
                                        null,
                                        new Token(TokenType.SEMICOLON, new SingleLineTextRange(1, 15, 14, 1)))),
                                new SingleLineTextRange(1, 1, 0, 15)),
                        new EndOfFileToken(new SingleLineTextRange(1, 16, 15, 0))),
                result.unit());
    }

    @Test
    public void simpleAssignmentTest() {
        ParserOutput result = parse("a = b + c;");
        comparator.assertEquals(List.of(), result.diagnostics());
        comparator.assertEquals(
                new CompilationUnitNode(
                        new CompilationUnitMembersListNode(List.of(), new SingleLineTextRange(1, 1, 0, 0)),
                        new StatementsListNode(List.of(
                                new AssignmentStatementNode(
                                        new NameExpressionNode(
                                                new ValueToken(TokenType.IDENTIFIER, "a", new SingleLineTextRange(1, 1, 0, 1))
                                                        .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 2, 1, 1)))),
                                        new AssignmentOperatorNode(
                                                new Token(TokenType.EQUAL, new SingleLineTextRange(1, 3, 2, 1))
                                                        .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 4, 3, 1))),
                                                AssignmentOperator.ASSIGNMENT,
                                                new SingleLineTextRange(1, 3, 2, 1)),
                                        new BinaryExpressionNode(
                                                new NameExpressionNode(
                                                        new ValueToken(TokenType.IDENTIFIER, "b", new SingleLineTextRange(1, 5, 4, 1))
                                                                .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 6, 5, 1)))),
                                                new BinaryOperatorNode(
                                                        new Token(TokenType.PLUS, new SingleLineTextRange(1, 7, 6, 1))
                                                                .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 8, 7, 1))),
                                                        BinaryOperator.PLUS),
                                                new NameExpressionNode(
                                                        new ValueToken(TokenType.IDENTIFIER, "c", new SingleLineTextRange(1, 9, 8, 1))),
                                                new SingleLineTextRange(1, 5, 4, 5)),
                                        new Token(TokenType.SEMICOLON, new SingleLineTextRange(1, 10, 9, 1)),
                                        new SingleLineTextRange(1, 1, 0, 10))),
                                new SingleLineTextRange(1, 1, 0, 10)),
                        new EndOfFileToken(new SingleLineTextRange(1, 11, 10, 0))),
                result.unit());
    }

    @Test
    public void assignmentOperatorsTest() {
        ParserOutput result = parse("a += 10; b -= 15; c *= 2; d /= 2;");
        comparator.assertEquals(List.of(), result.diagnostics());
        comparator.assertEquals(
                new CompilationUnitNode(
                        new CompilationUnitMembersListNode(List.of(), new SingleLineTextRange(1, 1, 0, 0)),
                        new StatementsListNode(List.of(
                                new AssignmentStatementNode(
                                        new NameExpressionNode(
                                                new ValueToken(TokenType.IDENTIFIER, "a", new SingleLineTextRange(1, 1, 0, 1))
                                                        .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 2, 1, 1)))),
                                        new AssignmentOperatorNode(
                                                new Token(TokenType.PLUS_EQUAL, new SingleLineTextRange(1, 3, 2, 2))
                                                        .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 5, 4, 1))),
                                                AssignmentOperator.PLUS_ASSIGNMENT,
                                                new SingleLineTextRange(1, 3, 2, 2)),
                                        new IntegerLiteralExpressionNode(
                                                null,
                                                new ValueToken(TokenType.INTEGER_LITERAL, "10", new SingleLineTextRange(1, 6, 5, 2))),
                                        new Token(TokenType.SEMICOLON, new SingleLineTextRange(1, 8, 7, 1))
                                                .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 9, 8, 1))),
                                        new SingleLineTextRange(1, 1, 0, 8)),
                                new AssignmentStatementNode(
                                        new NameExpressionNode(
                                                new ValueToken(TokenType.IDENTIFIER, "b", new SingleLineTextRange(1, 10, 9, 1))
                                                        .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 11, 10, 1)))),
                                        new AssignmentOperatorNode(
                                                new Token(TokenType.MINUS_EQUAL, new SingleLineTextRange(1, 12, 11, 2))
                                                        .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 14, 13, 1))),
                                                AssignmentOperator.MINUS_ASSIGNMENT,
                                                new SingleLineTextRange(1, 12, 11, 2)),
                                        new IntegerLiteralExpressionNode(
                                                null,
                                                new ValueToken(TokenType.INTEGER_LITERAL, "15", new SingleLineTextRange(1, 15, 14, 2))),
                                        new Token(TokenType.SEMICOLON, new SingleLineTextRange(1, 17, 16, 1))
                                                .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 18, 17, 1))),
                                        new SingleLineTextRange(1, 10, 9, 8)),
                                new AssignmentStatementNode(
                                        new NameExpressionNode(
                                                new ValueToken(TokenType.IDENTIFIER, "c", new SingleLineTextRange(1, 19, 18, 1))
                                                        .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 20, 19, 1)))),
                                        new AssignmentOperatorNode(
                                                new Token(TokenType.ASTERISK_EQUAL, new SingleLineTextRange(1, 21, 20, 2))
                                                        .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 23, 22, 1))),
                                                AssignmentOperator.MULTIPLY_ASSIGNMENT,
                                                new SingleLineTextRange(1, 21, 20, 2)),
                                        new IntegerLiteralExpressionNode(
                                                null,
                                                new ValueToken(TokenType.INTEGER_LITERAL, "2", new SingleLineTextRange(1, 24, 23, 1))),
                                        new Token(TokenType.SEMICOLON, new SingleLineTextRange(1, 25, 24, 1))
                                                .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 26, 25, 1))),
                                        new SingleLineTextRange(1, 19, 18, 7)),
                                new AssignmentStatementNode(
                                        new NameExpressionNode(
                                                new ValueToken(TokenType.IDENTIFIER, "d", new SingleLineTextRange(1, 27, 26, 1))
                                                        .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 28, 27, 1)))),
                                        new AssignmentOperatorNode(
                                                new Token(TokenType.SLASH_EQUAL, new SingleLineTextRange(1, 29, 28, 2))
                                                        .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 31, 30, 1))),
                                                AssignmentOperator.DIVIDE_ASSIGNMENT,
                                                new SingleLineTextRange(1, 29, 28, 2)),
                                        new IntegerLiteralExpressionNode(
                                                null,
                                                new ValueToken(TokenType.INTEGER_LITERAL, "2", new SingleLineTextRange(1, 32, 31, 1))),
                                        new Token(TokenType.SEMICOLON, new SingleLineTextRange(1, 33, 32, 1)),
                                        new SingleLineTextRange(1, 27, 26, 7))),
                                new SingleLineTextRange(1, 1, 0, 33)),
                        new EndOfFileToken(new SingleLineTextRange(1, 34, 33, 0))),
                result.unit());
    }

    @Test
    public void invokeExpressionTest() {
        ParserOutput result = parse("abc.qwe.x();");
        comparator.assertEquals(List.of(), result.diagnostics());
        comparator.assertEquals(
                new CompilationUnitNode(
                        new CompilationUnitMembersListNode(List.of(), new SingleLineTextRange(1, 1, 0, 0)),
                        new StatementsListNode(List.of(
                                new ExpressionStatementNode(
                                        new InvocationExpressionNode(
                                                new MemberAccessExpressionNode(
                                                        new MemberAccessExpressionNode(
                                                                new NameExpressionNode(
                                                                        new ValueToken(TokenType.IDENTIFIER, "abc", new SingleLineTextRange(1, 1, 0, 3))),
                                                                new Token(TokenType.DOT, new SingleLineTextRange(1, 4, 3, 1)),
                                                                new NameExpressionNode(
                                                                        new ValueToken(TokenType.IDENTIFIER, "qwe", new SingleLineTextRange(1, 5, 4, 3)))),
                                                        new Token(TokenType.DOT, new SingleLineTextRange(1, 8, 7, 1)),
                                                        new NameExpressionNode(
                                                                new ValueToken(TokenType.IDENTIFIER, "x", new SingleLineTextRange(1, 9, 8, 1)))),
                                                new ArgumentsListNode(
                                                        new Token(TokenType.LEFT_PARENTHESES, new SingleLineTextRange(1, 10, 9, 1)),
                                                        SeparatedList.of(),
                                                        new Token(TokenType.RIGHT_PARENTHESES, new SingleLineTextRange(1, 11, 10, 1))),
                                                new SingleLineTextRange(1, 1, 0, 11)),
                                        new Token(TokenType.SEMICOLON, new SingleLineTextRange(1, 12, 11, 1)))),
                                new SingleLineTextRange(1, 1, 0, 12)),
                        new EndOfFileToken(new SingleLineTextRange(1, 13, 12, 0))),
                result.unit());
    }

    @Test
    public void unaryOperatorTest() {
        ParserOutput result = parse("a = -b;");
        comparator.assertEquals(List.of(), result.diagnostics());
        comparator.assertEquals(
                new CompilationUnitNode(
                        new CompilationUnitMembersListNode(List.of(), new SingleLineTextRange(1, 1, 0, 0)),
                        new StatementsListNode(List.of(
                                new AssignmentStatementNode(
                                        new NameExpressionNode(
                                                new ValueToken(TokenType.IDENTIFIER, "a", new SingleLineTextRange(1, 1, 0, 1))
                                                        .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 2, 1, 1)))),
                                        new AssignmentOperatorNode(
                                                new Token(TokenType.EQUAL, new SingleLineTextRange(1, 3, 2, 1))
                                                        .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 4, 3, 1))),
                                                AssignmentOperator.ASSIGNMENT,
                                                new SingleLineTextRange(1, 3, 2, 1)),
                                        new UnaryExpressionNode(
                                                new UnaryOperatorNode(
                                                        new Token(TokenType.MINUS, new SingleLineTextRange(1, 5, 4, 1)),
                                                        UnaryOperator.MINUS),
                                                new NameExpressionNode(
                                                        new ValueToken(TokenType.IDENTIFIER, "b", new SingleLineTextRange(1, 6, 5, 1)))),
                                        new Token(TokenType.SEMICOLON, new SingleLineTextRange(1, 7, 6, 1)),
                                        new SingleLineTextRange(1, 1, 0, 7))),
                                new SingleLineTextRange(1, 1, 0, 7)),
                        new EndOfFileToken(new SingleLineTextRange(1, 8, 7, 0))),
                result.unit());
    }

    @Test
    public void negativeIntegerTest() {
        ParserOutput result = parse("x = -100;");
        comparator.assertEquals(List.of(), result.diagnostics());
        comparator.assertEquals(
                new CompilationUnitNode(
                        new CompilationUnitMembersListNode(List.of(), new SingleLineTextRange(1, 1, 0, 0)),
                        new StatementsListNode(List.of(
                                new AssignmentStatementNode(
                                        new NameExpressionNode(
                                                new ValueToken(TokenType.IDENTIFIER, "x", new SingleLineTextRange(1, 1, 0, 1))
                                                        .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 2, 1, 1)))),
                                        new AssignmentOperatorNode(
                                                new Token(TokenType.EQUAL, new SingleLineTextRange(1, 3, 2, 1))
                                                        .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 4, 3, 1))),
                                                AssignmentOperator.ASSIGNMENT,
                                                new SingleLineTextRange(1, 3, 2, 1)),
                                        new UnaryExpressionNode(
                                                new UnaryOperatorNode(
                                                        new Token(TokenType.MINUS, new SingleLineTextRange(1, 5, 4, 1)),
                                                        UnaryOperator.MINUS),
                                                new IntegerLiteralExpressionNode(
                                                        null,
                                                        new ValueToken(TokenType.INTEGER_LITERAL, "100", new SingleLineTextRange(1, 6, 5, 3)))),
                                        new Token(TokenType.SEMICOLON, new SingleLineTextRange(1, 9, 8, 1)),
                                        new SingleLineTextRange(1, 1, 0, 9))),
                                new SingleLineTextRange(1, 1, 0, 9)),
                        new EndOfFileToken(new SingleLineTextRange(1, 10, 9, 0))),
                result.unit());
    }

    @Test
    public void unaryMinusTest() {
        ParserOutput result = parse("x = -1 + 1;");
        comparator.assertEquals(List.of(), result.diagnostics());
        comparator.assertEquals(
                new CompilationUnitNode(
                        new CompilationUnitMembersListNode(List.of(), new SingleLineTextRange(1, 1, 0, 0)),
                        new StatementsListNode(List.of(
                                new AssignmentStatementNode(
                                        new NameExpressionNode(
                                                new ValueToken(TokenType.IDENTIFIER, "x", new SingleLineTextRange(1, 1, 0, 1))
                                                        .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 2, 1, 1)))),
                                        new AssignmentOperatorNode(
                                                new Token(TokenType.EQUAL, new SingleLineTextRange(1, 3, 2, 1))
                                                        .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 4, 3, 1))),
                                                AssignmentOperator.ASSIGNMENT,
                                                new SingleLineTextRange(1, 3, 2, 1)),
                                        new BinaryExpressionNode(
                                                new UnaryExpressionNode(
                                                        new UnaryOperatorNode(
                                                                new Token(TokenType.MINUS, new SingleLineTextRange(1, 5, 4, 1)),
                                                                UnaryOperator.MINUS),
                                                        new IntegerLiteralExpressionNode(
                                                                null,
                                                                new ValueToken(TokenType.INTEGER_LITERAL, "1", new SingleLineTextRange(1, 6, 5, 1))
                                                                        .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 7, 6, 1))))),
                                                new BinaryOperatorNode(
                                                        new Token(TokenType.PLUS, new SingleLineTextRange(1, 8, 7, 1))
                                                                .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 9, 8, 1))),
                                                        BinaryOperator.PLUS),
                                                new IntegerLiteralExpressionNode(
                                                        null,
                                                        new ValueToken(TokenType.INTEGER_LITERAL, "1", new SingleLineTextRange(1, 10, 9, 1))),
                                                new SingleLineTextRange(1, 5, 4, 6)),
                                        new Token(TokenType.SEMICOLON, new SingleLineTextRange(1, 11, 10, 1)),
                                        new SingleLineTextRange(1, 1, 0, 11))),
                                new SingleLineTextRange(1, 1, 0, 11)),
                        new EndOfFileToken(new SingleLineTextRange(1, 12, 11, 0))),
                result.unit());
    }

    @Test
    public void endOfFileDiagnosticsTest() {
        ParserOutput result = parse("a()");
        comparator.assertEquals(List.of(
                new DiagnosticMessage(ParserErrors.SemicolonExpected, new SingleLineTextRange(1, 3, 2, 1))),
                result.diagnostics());
        comparator.assertEquals(
                new CompilationUnitNode(
                        new CompilationUnitMembersListNode(List.of(), new SingleLineTextRange(1, 1, 0, 0)),
                        new StatementsListNode(List.of(
                                new ExpressionStatementNode(
                                        new InvocationExpressionNode(
                                                new NameExpressionNode(
                                                        new ValueToken(TokenType.IDENTIFIER, "a", new SingleLineTextRange(1, 1, 0, 1))),
                                                new ArgumentsListNode(
                                                        new Token(TokenType.LEFT_PARENTHESES, new SingleLineTextRange(1, 2, 1, 1)),
                                                        SeparatedList.of(),
                                                        new Token(TokenType.RIGHT_PARENTHESES, new SingleLineTextRange(1, 3, 2, 1))),
                                                new SingleLineTextRange(1, 1, 0, 3)),
                                        new Token(TokenType.SEMICOLON, new SingleLineTextRange(1, 4, 3, 0)))),
                                new SingleLineTextRange(1, 1, 0, 3)),
                        new EndOfFileToken(new SingleLineTextRange(1, 4, 3, 0))),
                result.unit());
    }

    @Test
    public void leftAssociativityTest() {
        ParserOutput result = parse("""
                let x: int = 1 + 2 + 3;
                """);
        comparator.assertEquals(List.of(), result.diagnostics());
        comparator.assertEquals(
                new CompilationUnitNode(
                        new CompilationUnitMembersListNode(List.of(), new SingleLineTextRange(1, 1, 0, 0)),
                        new StatementsListNode(List.of(
                                new VariableDeclarationNode(
                                        new Token(TokenType.LET, new SingleLineTextRange(1, 1, 0, 3))
                                                .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 4, 3, 1))),
                                        new NameExpressionNode(
                                                new ValueToken(TokenType.IDENTIFIER, "x", new SingleLineTextRange(1, 5, 4, 1))),
                                        new Token(TokenType.COLON, new SingleLineTextRange(1, 6, 5, 1))
                                                .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 7, 6, 1))),
                                        new PredefinedTypeNode(
                                                new Token(TokenType.INT, new SingleLineTextRange(1, 8, 7, 3))
                                                        .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 11, 10, 1))),
                                                PredefinedType.INT),
                                        new Token(TokenType.EQUAL, new SingleLineTextRange(1, 12, 11, 1))
                                                .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 13, 12, 1))),
                                        new BinaryExpressionNode(
                                                new BinaryExpressionNode(
                                                        new IntegerLiteralExpressionNode(
                                                                null,
                                                                new ValueToken(TokenType.INTEGER_LITERAL, "1", new SingleLineTextRange(1, 14, 13, 1))
                                                                        .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 15, 14, 1)))),
                                                        new BinaryOperatorNode(
                                                                new Token(TokenType.PLUS, new SingleLineTextRange(1, 16, 15, 1))
                                                                        .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 17, 16, 1))),
                                                                BinaryOperator.PLUS),
                                                        new IntegerLiteralExpressionNode(
                                                                null,
                                                                new ValueToken(TokenType.INTEGER_LITERAL, "2", new SingleLineTextRange(1, 18, 17, 1))
                                                                        .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 19, 18, 1)))),
                                                        new SingleLineTextRange(1, 14, 13, 5)),
                                                new BinaryOperatorNode(
                                                        new Token(TokenType.PLUS, new SingleLineTextRange(1, 20, 19, 1))
                                                                .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 21, 20, 1))),
                                                        BinaryOperator.PLUS),
                                                new IntegerLiteralExpressionNode(
                                                        null,
                                                        new ValueToken(TokenType.INTEGER_LITERAL, "3", new SingleLineTextRange(1, 22, 21, 1))),
                                                new SingleLineTextRange(1, 14, 13, 9)),
                                        new Token(TokenType.SEMICOLON, new SingleLineTextRange(1, 23, 22, 1))
                                                .withTrailingTrivia(new Trivia(TokenType.LINE_BREAK, new MultiLineTextRange(1, 24, 2, 1, 23, 1))))),
                                new SingleLineTextRange(1, 1, 0, 23)),
                        new EndOfFileToken(new SingleLineTextRange(2, 1, 24, 0))),
                result.unit());
    }

    @Test
    public void letTest() {
        ParserOutput result = parse("""
                let x = 123;
                """);
        comparator.assertEquals(List.of(), result.diagnostics());
        comparator.assertEquals(
                new CompilationUnitNode(
                        new CompilationUnitMembersListNode(List.of(), new SingleLineTextRange(1, 1, 0, 0)),
                        new StatementsListNode(List.of(
                                new VariableDeclarationNode(
                                        new Token(TokenType.LET, new SingleLineTextRange(1, 1, 0, 3))
                                                .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 4, 3, 1))),
                                        new NameExpressionNode(
                                                new ValueToken(TokenType.IDENTIFIER, "x", new SingleLineTextRange(1, 5, 4, 1))
                                                        .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 6, 5, 1)))),
                                        null,
                                        new LetTypeNode(
                                        new Token(TokenType.LET, new SingleLineTextRange(1, 1, 0, 3))
                                                .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 4, 3, 1)))),
                                        new Token(TokenType.EQUAL, new SingleLineTextRange(1, 7, 6, 1))
                                                .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 8, 7, 1))),
                                        new IntegerLiteralExpressionNode(
                                                null,
                                                new ValueToken(TokenType.INTEGER_LITERAL, "123", new SingleLineTextRange(1, 9, 8, 3))),
                                        new Token(TokenType.SEMICOLON, new SingleLineTextRange(1, 12, 11, 1))
                                                .withTrailingTrivia(new Trivia(TokenType.LINE_BREAK, new MultiLineTextRange(1, 13, 2, 1, 12, 1))))),
                                new SingleLineTextRange(1, 1, 0, 12)),
                        new EndOfFileToken(new SingleLineTextRange(2, 1, 13, 0))),
                result.unit());
    }

    @Test
    public void metaTest() {
        ParserOutput result = parse("""
                let x = #typeof(1) == #type(int);
                """);
        comparator.assertEquals(List.of(), result.diagnostics());
        comparator.assertEquals(
                new CompilationUnitNode(
                        new CompilationUnitMembersListNode(List.of(), new SingleLineTextRange(1, 1, 0, 0)),
                        new StatementsListNode(List.of(
                                new VariableDeclarationNode(
                                        new Token(TokenType.LET, new SingleLineTextRange(1, 1, 0, 3))
                                                .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 4, 3, 1))),
                                        new NameExpressionNode(
                                                new ValueToken(TokenType.IDENTIFIER, "x", new SingleLineTextRange(1, 5, 4, 1))
                                                        .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 6, 5, 1)))),
                                        null,
                                        new LetTypeNode(
                                        new Token(TokenType.LET, new SingleLineTextRange(1, 1, 0, 3))
                                                .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 4, 3, 1)))),
                                        new Token(TokenType.EQUAL, new SingleLineTextRange(1, 7, 6, 1))
                                                .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 8, 7, 1))),
                                        new BinaryExpressionNode(
                                                new MetaTypeOfExpressionNode(
                                                        new Token(TokenType.META_TYPE_OF, new SingleLineTextRange(1, 9, 8, 7)),
                                                        new Token(TokenType.LEFT_PARENTHESES, new SingleLineTextRange(1, 16, 15, 1)),
                                                        new IntegerLiteralExpressionNode(
                                                                null,
                                                                new ValueToken(TokenType.INTEGER_LITERAL, "1", new SingleLineTextRange(1, 17, 16, 1))),
                                                        new Token(TokenType.RIGHT_PARENTHESES, new SingleLineTextRange(1, 18, 17, 1))
                                                                .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 19, 18, 1)))),
                                                new BinaryOperatorNode(
                                                        new Token(TokenType.EQUAL_EQUAL, new SingleLineTextRange(1, 20, 19, 2))
                                                                .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 22, 21, 1))),
                                                        BinaryOperator.EQUALS),
                                                new MetaTypeExpressionNode(
                                                        new Token(TokenType.META_TYPE, new SingleLineTextRange(1, 23, 22, 5)),
                                                        new Token(TokenType.LEFT_PARENTHESES, new SingleLineTextRange(1, 28, 27, 1)),
                                                        new PredefinedTypeNode(
                                                                new Token(TokenType.INT, new SingleLineTextRange(1, 29, 28, 3)),
                                                                PredefinedType.INT),
                                                        new Token(TokenType.RIGHT_PARENTHESES, new SingleLineTextRange(1, 32, 31, 1))),
                                                new SingleLineTextRange(1, 9, 8, 24)),
                                        new Token(TokenType.SEMICOLON, new SingleLineTextRange(1, 33, 32, 1))
                                                .withTrailingTrivia(new Trivia(TokenType.LINE_BREAK, new MultiLineTextRange(1, 34, 2, 1, 33, 1))))),
                                new SingleLineTextRange(1, 1, 0, 33)),
                        new EndOfFileToken(new SingleLineTextRange(2, 1, 34, 0))),
                result.unit());
    }

    @Test
    public void importSourceTest() {
        String code = """
                import java.util.function.Supplier;
                import java.util.Map$Entry;
                import java.time.*; // Dates
                type Today = LocalDate;
                """;
        ParserOutput result = parse(code);
        comparator.assertEquals(List.of(), result.diagnostics());
        Assertions.assertEquals(code, result.unit().asFullSource(code));
        ImportNode single = (ImportNode) result.unit().members.members.get(0);
        Assertions.assertEquals("java.util.function.Supplier", single.name.value);
        Assertions.assertNull(single.wildcard);
        ImportNode nested = (ImportNode) result.unit().members.members.get(1);
        Assertions.assertEquals("Entry", nested.simpleName());
        ImportNode wildcard = (ImportNode) result.unit().members.members.get(2);
        Assertions.assertEquals("java.time", wildcard.name.value);
        Assertions.assertNotNull(wildcard.wildcard);
    }

    @Test
    public void nameFirstDeclarationSourceTest() {
        String code = """
                static total: int = 0;
                function add(value: ref int, amount: int): void = value += amount;
                class Counter {
                    private value: int;
                    constructor(initial: int) = this.value = initial;
                    get(): int = this.value;
                    operator [+](a: Counter, b: Counter): int = a.value + b.value;
                }
                let numbers: int[] = [1, 2];
                foreach (let n: int in numbers) {
                    let item = new Counter(n);
                    add(ref total, item.get());
                }
                """;
        ParserOutput result = parse(code);
        comparator.assertEquals(List.of(), result.diagnostics());
        Assertions.assertEquals(code, result.unit().asFullSource(code));
    }

    @Test
    public void optionalVoidSourceTest() {
        String code = """
                function first() /* before block */ {}
                function second() = first();
                function explicit(): void {}
                class C {
                    run() { first(); }
                    stop() /* before equals */ = second();
                }
                extension(int) {
                    log() = first();
                }
                """;
        ParserOutput result = parse(code);
        comparator.assertEquals(List.of(), result.diagnostics());
        Assertions.assertEquals(code, result.unit().asFullSource(code));
    }

    @Test
    public void expressionAndPatternSourceTest() {
        for (String code : List.of(
                "let value = /* before */ null /* after */;",
                "let n = - /* sign */ (+value); let flag = !!ready;",
                "if (value is /* type */ string /* name */ text) { log(text); }",
                "if (value is not null) { log(value); }")) {
            comparator.assertEquals(List.of(), parse(code).diagnostics());
        }
    }

    @Test
    public void tryStatementSourceTest() {
        String code = """
                function run() {
                    /* before */ try /* after */ {
                        start();
                    } catch (error) {
                        log(error);
                    } finally {
                        stop();
                    }
                }
                """;
        comparator.assertEquals(List.of(), parse(code).diagnostics());
    }

    @Test
    public void blockFunctionSourceTest() {
        String code = "function f(): int { return 42; }";
        Assertions.assertEquals(code, parse(code).unit().asFullSource(code));
    }

    @Test
    public void oldDeclarationSyntaxTest() {
        for (String code : List.of(
                "typealias Old = int;",
                "int x = 1;",
                "static int x;",
                "void f() {}",
                "function f(int x): void {}",
                "function f(): {}",
                "function f() int = 42;",
                "function f() => 42;",
                "function f(): int => 42;",
                "class C { int x; }",
                "foreach (int x in values) {}")) {
            Assertions.assertFalse(parse(code).diagnostics().isEmpty(), code);
        }
    }

    @Test
    public void missingVariableTypeTest() {
        ParserOutput result = parse("let x: = 1; let y: int = 2;");
        comparator.assertEquals(List.of(
                new DiagnosticMessage(ParserErrors.TypeExpected, new SingleLineTextRange(1, 8, 7, 1), "=")),
                result.diagnostics());
        Assertions.assertEquals(2, result.unit().statements.statements.size());
    }

    @Test
    public void groupedTypeSourceTest() {
        String code = """
                type Handler = ((key: Java::com.example.in.Key, value: int[]) => (int => string))[];
                """;
        ParserOutput result = parse(code);
        comparator.assertEquals(List.of(), result.diagnostics());
        Assertions.assertEquals(code, result.unit().asFullSource(code));
    }

    @Test
    public void missingFunctionResultTest() {
        ParserOutput result = parse("type F = int => ; let x: int = 1;");
        comparator.assertEquals(List.of(
                new DiagnosticMessage(ParserErrors.TypeExpected, new SingleLineTextRange(1, 17, 16, 1), ";")),
                result.diagnostics());
        Assertions.assertEquals(1, result.unit().statements.statements.size());
    }

    @Test
    public void voidResultArrayTest() {
        Assertions.assertFalse(parse("type F = () => void[];").diagnostics().isEmpty());
        comparator.assertEquals(List.of(), parse("type F = (() => void)[];").diagnostics());
    }

    @Test
    public void parenthesizedConstantPatternTest() {
        comparator.assertEquals(List.of(), parse("let x = 1 is (1);").diagnostics());
    }

    @Test
    public void javaRawTypeTest() {
        ParserOutput result = parse("""
                let a: Java::com.example.ClassA;
                """);
        comparator.assertEquals(List.of(), result.diagnostics());
        comparator.assertEquals(
                new CompilationUnitNode(
                        new CompilationUnitMembersListNode(List.of(), new SingleLineTextRange(1, 1, 0, 0)),
                        new StatementsListNode(List.of(
                                new VariableDeclarationNode(
                                        new Token(TokenType.LET, new SingleLineTextRange(1, 1, 0, 3))
                                                .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 4, 3, 1))),
                                        new NameExpressionNode(
                                                new ValueToken(TokenType.IDENTIFIER, "a", new SingleLineTextRange(1, 5, 4, 1))),
                                        new Token(TokenType.COLON, new SingleLineTextRange(1, 6, 5, 1))
                                                .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 7, 6, 1))),
                                        new JavaTypeNode(
                                                new ValueToken(TokenType.IDENTIFIER, "Java", new SingleLineTextRange(1, 8, 7, 4)),
                                                new Token(TokenType.COLON_COLON, new SingleLineTextRange(1, 12, 11, 2)),
                                                new JavaQualifiedTypeNameNode(List.of(
                                                        new ValueToken(TokenType.IDENTIFIER, "com", new SingleLineTextRange(1, 14, 13, 3)),
                                                        new Token(TokenType.DOT, new SingleLineTextRange(1, 17, 16, 1)),
                                                        new ValueToken(TokenType.IDENTIFIER, "example", new SingleLineTextRange(1, 18, 17, 7)),
                                                        new Token(TokenType.DOT, new SingleLineTextRange(1, 25, 24, 1)),
                                                        new ValueToken(TokenType.IDENTIFIER, "ClassA", new SingleLineTextRange(1, 26, 25, 6))),
                                                        "com.example.ClassA")),
                                        null,
                                        null,
                                        new Token(TokenType.SEMICOLON, new SingleLineTextRange(1, 32, 31, 1))
                                                .withTrailingTrivia(new Trivia(TokenType.LINE_BREAK, new MultiLineTextRange(1, 33, 2, 1, 32, 1))))),
                                new SingleLineTextRange(1, 1, 0, 32)),
                        new EndOfFileToken(new SingleLineTextRange(2, 1, 33, 0))),
                result.unit());
    }

    @Test
    public void customTypeTest() {
        ParserOutput result = parse("""
                let a: CustomType;
                """);
        comparator.assertEquals(List.of(), result.diagnostics());
        comparator.assertEquals(
                new CompilationUnitNode(
                        new CompilationUnitMembersListNode(List.of(), new SingleLineTextRange(1, 1, 0, 0)),
                        new StatementsListNode(List.of(
                                new VariableDeclarationNode(
                                        new Token(TokenType.LET, new SingleLineTextRange(1, 1, 0, 3))
                                                .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 4, 3, 1))),
                                        new NameExpressionNode(
                                                new ValueToken(TokenType.IDENTIFIER, "a", new SingleLineTextRange(1, 5, 4, 1))),
                                        new Token(TokenType.COLON, new SingleLineTextRange(1, 6, 5, 1))
                                                .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 7, 6, 1))),
                                        new CustomTypeNode(
                                                new ValueToken(TokenType.IDENTIFIER, "CustomType", new SingleLineTextRange(1, 8, 7, 10))),
                                        null,
                                        null,
                                        new Token(TokenType.SEMICOLON, new SingleLineTextRange(1, 18, 17, 1))
                                                .withTrailingTrivia(new Trivia(TokenType.LINE_BREAK, new MultiLineTextRange(1, 19, 2, 1, 18, 1))))),
                                new SingleLineTextRange(1, 1, 0, 18)),
                        new EndOfFileToken(new SingleLineTextRange(2, 1, 19, 0))),
                result.unit());
    }

    @Test
    public void notAStatementTest1() {
        ParserOutput result = parse("""
                a.b;
                """);
        comparator.assertEquals(List.of(
                new DiagnosticMessage(ParserErrors.NotAStatement, new SingleLineTextRange(1, 1, 0, 3))),
                result.diagnostics());
    }

    @Test
    public void notAStatementTest2() {
        ParserOutput result = parse("""
                a + b;
                """);
        comparator.assertEquals(List.of(
                new DiagnosticMessage(ParserErrors.NotAStatement, new SingleLineTextRange(1, 1, 0, 5))),
                result.diagnostics());
    }

    @Test
    public void notAStatementTest3() {
        ParserOutput result = parse("""
                "ab";
                """);
        comparator.assertEquals(List.of(
                new DiagnosticMessage(ParserErrors.NotAStatement, new SingleLineTextRange(1, 1, 0, 4))),
                result.diagnostics());
    }

    @Test
    public void notAStatementTest4() {
        ParserOutput result = parse("""
                (a == b);
                """);
        comparator.assertEquals(List.of(
                new DiagnosticMessage(ParserErrors.NotAStatement, new SingleLineTextRange(1, 1, 0, 8))),
                result.diagnostics());
    }
}
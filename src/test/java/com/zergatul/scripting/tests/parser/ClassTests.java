package com.zergatul.scripting.tests.parser;

import com.zergatul.scripting.DiagnosticMessage;
import com.zergatul.scripting.MultiLineTextRange;
import com.zergatul.scripting.SingleLineTextRange;
import com.zergatul.scripting.lexer.*;
import com.zergatul.scripting.parser.ParserErrors;
import com.zergatul.scripting.parser.ParserOutput;
import com.zergatul.scripting.parser.nodes.*;
import com.zergatul.scripting.type.Visibility;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

public class ClassTests extends ParserTestBase {

    @Test
    public void visibilityModifiersTest() {
        ParserOutput result = parse("""
                class Class {
                    defaultField: int;
                    public publicField: int;
                    protected protectedMethod(): void {}
                    private constructor() {}
                }
                """);

        comparator.assertEquals(List.of(), result.diagnostics());
        ClassNode classNode = (ClassNode) result.unit().members.members.getFirst();
        Assertions.assertEquals(Visibility.PUBLIC, ((ClassFieldNode) classNode.members.get(0)).modifiers.getVisibility());
        Assertions.assertEquals(Visibility.PUBLIC, ((ClassFieldNode) classNode.members.get(1)).modifiers.getVisibility());
        Assertions.assertEquals(Visibility.PROTECTED, ((ClassMethodNode) classNode.members.get(2)).modifiers.getVisibility());
        Assertions.assertEquals(Visibility.PRIVATE, ((ClassConstructorNode) classNode.members.get(3)).modifiers.getVisibility());
    }

    @Test
    public void contextualOperatorNameTest() {
        ParserOutput result = parse("""
                class Field { operator: int; }
                class Method { operator(): int = 42; }
                """);

        comparator.assertEquals(List.of(), result.diagnostics());
        ClassNode field = (ClassNode) result.unit().members.members.getFirst();
        ClassNode method = (ClassNode) result.unit().members.members.getLast();
        Assertions.assertTrue(field.members.getFirst() instanceof ClassFieldNode);
        Assertions.assertTrue(method.members.getFirst() instanceof ClassMethodNode);
    }

    @Test
    public void multipleBaseTypesTest() {
        ParserOutput result = parse("""
                class Region : Base, Java::java.lang.Runnable, Java::java.io.Closeable {}
                """);

        comparator.assertEquals(List.of(), result.diagnostics());
        ClassNode node = (ClassNode) result.unit().members.members.getFirst();
        Assertions.assertEquals(3, node.baseTypeNodes.size());
        Assertions.assertEquals(2, node.baseTypeNodes.getCommas().size());
    }

    @Test
    public void emptyBaseTypesAfterColonTest() {
        ParserOutput result = parse("""
                class Region : {}
                """);

        comparator.assertEquals(
                List.of(
                        new DiagnosticMessage(ParserErrors.TypeExpected, new SingleLineTextRange(1, 16, 15, 1), "{")),
                result.diagnostics());
        ClassNode node = (ClassNode) result.unit().members.members.getFirst();
        Assertions.assertEquals(0, node.baseTypeNodes.size());
    }

    @Test
    public void unfinishedMemberTest() {
        ParserOutput result = parse("""
                class Region {
                    Check():
                }
                """);

        comparator.assertEquals(
                List.of(
                        new DiagnosticMessage(ParserErrors.TypeExpected, new SingleLineTextRange(3, 1, 28, 1), "}"),
                        new DiagnosticMessage(ParserErrors.CurlyBracketOrEqualExpected, new SingleLineTextRange(3, 1, 28, 1), "}")),
                result.diagnostics());

        comparator.assertEquals(
                new CompilationUnitNode(
                        new CompilationUnitMembersListNode(List.of(
                                new ClassNode(
                                        new Token(TokenType.CLASS, new SingleLineTextRange(1, 1, 0, 5))
                                                .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 6, 5, 1))),
                                        new ValueToken(TokenType.IDENTIFIER, "Region", new SingleLineTextRange(1, 7, 6, 6))
                                                .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 13, 12, 1))),
                                        null,
                                        SeparatedList.of(),
                                        new Token(TokenType.LEFT_CURLY_BRACKET, new SingleLineTextRange(1, 14, 13, 1))
                                                .withTrailingTrivia(new Trivia(TokenType.LINE_BREAK, new MultiLineTextRange(1, 15, 2, 1, 14, 1))),
                                        List.of(
                                                new ClassMethodNode(
                                                        new ModifiersNode(List.of(), new SingleLineTextRange(2, 5, 19, 0)),
                                                        new NameExpressionNode(
                                                                new ValueToken(TokenType.IDENTIFIER, "Check", new SingleLineTextRange(2, 5, 19, 5))
                                                                        .withLeadingTrivia(List.of(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(2, 1, 15, 4))))),
                                                        new ParameterListNode(
                                                                new Token(TokenType.LEFT_PARENTHESES, new SingleLineTextRange(2, 10, 24, 1)),
                                                                SeparatedList.of(),
                                                                new Token(TokenType.RIGHT_PARENTHESES, new SingleLineTextRange(2, 11, 25, 1))),
                                                        new Token(TokenType.COLON, new SingleLineTextRange(2, 12, 26, 1))
                                                                .withTrailingTrivia(new Trivia(TokenType.LINE_BREAK, new MultiLineTextRange(2, 13, 3, 1, 27, 1))),
                                                        new InvalidTypeNode(
                                                                new ValueToken(TokenType.IDENTIFIER, "", new SingleLineTextRange(3, 1, 28, 0))),
                                                        null,
                                                        new BlockStatementNode(
                                                                new Token(TokenType.LEFT_CURLY_BRACKET, new SingleLineTextRange(2, 13, 27, 0)),
                                                                List.of(),
                                                                new Token(TokenType.RIGHT_CURLY_BRACKET, new SingleLineTextRange(2, 13, 27, 0))))),
                                        new Token(TokenType.RIGHT_CURLY_BRACKET, new SingleLineTextRange(3, 1, 28, 1))
                                                .withTrailingTrivia(new Trivia(TokenType.LINE_BREAK, new MultiLineTextRange(3, 2, 4, 1, 29, 1))))),
                                new MultiLineTextRange(1, 1, 3, 2, 0, 29)),
                        new StatementsListNode(List.of(), new SingleLineTextRange(3, 2, 29, 0)),
                        new EndOfFileToken(new SingleLineTextRange(4, 1, 30, 0))),
                result.unit());
    }

    @Test
    public void wrongTokenTest() {
        ParserOutput result = parse("""
                class Region {
                    Check(): void)
                }
                """);

        comparator.assertEquals(
                List.of(
                        new DiagnosticMessage(ParserErrors.CurlyBracketOrEqualExpected, new SingleLineTextRange(2, 18, 32, 1), ")"),
                        new DiagnosticMessage(ParserErrors.ClassMemberExpected, new SingleLineTextRange(2, 18, 32, 1), ")")),
                result.diagnostics());

        comparator.assertEquals(
                new CompilationUnitNode(
                        new CompilationUnitMembersListNode(List.of(
                                new ClassNode(
                                        new Token(TokenType.CLASS, new SingleLineTextRange(1, 1, 0, 5))
                                                .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 6, 5, 1))),
                                        new ValueToken(TokenType.IDENTIFIER, "Region", new SingleLineTextRange(1, 7, 6, 6))
                                                .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(1, 13, 12, 1))),
                                        null,
                                        SeparatedList.of(),
                                        new Token(TokenType.LEFT_CURLY_BRACKET, new SingleLineTextRange(1, 14, 13, 1))
                                                .withTrailingTrivia(new Trivia(TokenType.LINE_BREAK, new MultiLineTextRange(1, 15, 2, 1, 14, 1))),
                                        List.of(
                                                new ClassMethodNode(
                                                        new ModifiersNode(List.of(), new SingleLineTextRange(2, 5, 19, 0)),
                                                        new NameExpressionNode(
                                                                new ValueToken(TokenType.IDENTIFIER, "Check", new SingleLineTextRange(2, 5, 19, 5))
                                                                        .withLeadingTrivia(List.of(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(2, 1, 15, 4))))),
                                                        new ParameterListNode(
                                                                new Token(TokenType.LEFT_PARENTHESES, new SingleLineTextRange(2, 10, 24, 1)),
                                                                SeparatedList.of(),
                                                                new Token(TokenType.RIGHT_PARENTHESES, new SingleLineTextRange(2, 11, 25, 1))),
                                                        new Token(TokenType.COLON, new SingleLineTextRange(2, 12, 26, 1))
                                                                .withTrailingTrivia(new Trivia(TokenType.WHITESPACE, new SingleLineTextRange(2, 13, 27, 1))),
                                                        new VoidTypeNode(
                                                                new Token(TokenType.VOID, new SingleLineTextRange(2, 14, 28, 4))),
                                                        null,
                                                        new BlockStatementNode(
                                                                new Token(TokenType.LEFT_CURLY_BRACKET, new SingleLineTextRange(2, 18, 32, 0)),
                                                                List.of(),
                                                                new Token(TokenType.RIGHT_CURLY_BRACKET, new SingleLineTextRange(2, 18, 32, 0))))),
                                        new Token(TokenType.RIGHT_CURLY_BRACKET, new SingleLineTextRange(3, 1, 34, 1))
                                                .withTrailingTrivia(new Trivia(TokenType.LINE_BREAK, new MultiLineTextRange(3, 2, 4, 1, 35, 1))))),
                                new MultiLineTextRange(1, 1, 3, 2, 0, 35)),
                        new StatementsListNode(List.of(), new SingleLineTextRange(3, 2, 35, 0)),
                        new EndOfFileToken(new SingleLineTextRange(4, 1, 36, 0))),
                result.unit());
    }

    @Test
    public void duplicateModifierTest() {
        ParserOutput result = parse("""
                class Class {
                    async async method(): void {}
                }
                """);

        comparator.assertEquals(
                List.of(
                        new DiagnosticMessage(ParserErrors.DuplicateModifier, new SingleLineTextRange(2, 11, 24, 5), "async")),
                result.diagnostics());
    }
}
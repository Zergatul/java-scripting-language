package com.zergatul.scripting.completion;

import com.zergatul.scripting.InternalException;
import com.zergatul.scripting.Lazy;
import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.binding.BinderOutput;
import com.zergatul.scripting.binding.nodes.*;
import com.zergatul.scripting.binding.nodes.BoundNodeType;
import com.zergatul.scripting.lexer.Token;
import com.zergatul.scripting.lexer.TokenType;
import com.zergatul.scripting.parser.nodes.*;
import org.jspecify.annotations.Nullable;

import java.util.List;

public class CompletionContext {

    public final ContextType type;
    public final SearchEntry entry;
    public final BoundNode prev;
    public final BoundNode next;
    public final int line;
    public final int column;

    private final Lazy<Boolean> canUnitMemberLazy = new Lazy<>(this::canUnitMemberInternal);
    private final Lazy<Boolean> canClassMemberLazy = new Lazy<>(this::canClassMemberInternal);
    private final Lazy<Boolean> canStatementLazy = new Lazy<>(this::canStatementInternal);
    private final Lazy<Boolean> canExpressionLazy = new Lazy<>(this::canExpressionInternal);
    private final Lazy<Boolean> canTypeLazy = new Lazy<>(this::canTypeInternal);
    private final Lazy<Boolean> canVoidLazy = new Lazy<>(this::canVoidInternal);

    public CompletionContext(ContextType type, int line, int column) {
        this.type = type;
        this.entry = null;
        this.prev = null;
        this.next = null;
        this.line = line;
        this.column = column;
    }

    public CompletionContext(SearchEntry entry, int line, int column) {
        this.type = ContextType.WITHIN;
        this.entry = entry;

        BoundNode prev = null;
        BoundNode next = null;
        List<BoundNode> children = entry.node.getChildren();
        for (int i = -1; i < children.size(); i++) {
            if (i < 0 || children.get(i).getRange().isBefore(line, column)) {
                if (i + 1 >= children.size() || children.get(i + 1).getRange().isAfter(line, column)) {
                    prev = i >= 0 ? children.get(i) : null;
                    next = i < children.size() - 1 ? children.get(i + 1) : null;
                    break;
                }
                if (i + 1 >= children.size() || children.get(i + 1).getRange().contains(line, column)) {
                    prev = i >= 0 ? children.get(i) : null;
                    next = i < children.size() - 2 ? children.get(i + 2) : null;
                    break;
                }
            }
        }

        this.prev = prev;
        this.next = next;
        this.line = line;
        this.column = column;
    }

    public static CompletionContext create(BoundCompilationUnitNode unit, int line, int column) {
        CompletionContext context = locate(unit, line, column);
        // During recovery an unfinished statement may end at the last real token,
        // while its missing operand extends through whitespace to the next token.
        CompletionContext scope = context.type == ContextType.AFTER_LAST_WITH_STATEMENTS ?
                getAtLastContext(unit, line, column) : context;
        // An unbraced body can end at the same token as its enclosing if or loop.
        while ((scope.prev instanceof BoundIfStatementNode branch && !branch.syntaxNode.closeParen.isMissing()) ||
                scope.prev instanceof BoundWhileLoopStatementNode ||
                scope.prev instanceof BoundForLoopStatementNode ||
                scope.prev instanceof BoundForEachLoopStatementNode) {
            scope = new CompletionContext(new SearchEntry(scope.entry, scope.prev), line, column);
        }
        if (scope.atStatementOperand(scope.prev)) {
            return new CompletionContext(new SearchEntry(scope.entry, scope.prev), line, column);
        }
        BoundNode operand = switch (scope.prev) {
            case BoundReturnStatementNode statement -> statement.expression;
            case BoundThrowStatementNode statement -> statement.expression;
            case BoundExpressionStatementNode statement when statement.expression instanceof BoundAwaitExpressionNode ->
                    statement.expression;
            case BoundIfStatementNode branch when branch.syntaxNode.closeParen.isMissing() -> branch.condition;
            case BoundVariableDeclarationNode variable when variable.isOpen() ->
                    variable.expression != null ? variable.expression : variable.type;
            case BoundAssignmentStatementNode assignment when assignment.isOpen() -> assignment.right;
            case BoundAugmentedAssignmentStatementNode assignment when assignment.isOpen() -> assignment.right;
            case null, default -> null;
        };
        if (operand != null && !operand.getRange().getEnd().isBefore(line, column)) {
            SearchEntry parent = new SearchEntry(scope.entry, scope.prev);
            SearchEntry nested = find(parent, operand, line, column);
            return new CompletionContext(nested == null ? parent : nested, line, column);
        }
        return context;
    }

    private static CompletionContext locate(BoundCompilationUnitNode unit, int line, int column) {
        SearchEntry entry = find(null, unit, line, column);
        // A missing static initializer leaves the semicolon as a separate empty statement.
        if (!unit.members.members.isEmpty() && unit.members.members.getLast() instanceof BoundStaticVariableNode field &&
                field.syntaxNode.equal != null && field.expression != null && field.expression.isMissing() &&
                TextRange.isBetween2(line, column, field.syntaxNode.equal, field.expression)) {
            SearchEntry root = new SearchEntry(null, unit);
            return new CompletionContext(new SearchEntry(new SearchEntry(root, unit.members), field), line, column);
        }
        // Immediately after a real closing brace the cursor is outside that block.
        if (entry != null && entry.node instanceof BoundBlockStatementNode block &&
                !block.syntaxNode.closeBrace.isMissing() && block.getRange().endsWith(line, column)) {
            do {
                entry = entry.parent;
            } while (entry.parent != null &&
                    !(entry.node instanceof BoundBlockStatementNode || entry.node instanceof BoundStatementsListNode) &&
                    entry.node.getRange().endsWith(line, column));
        }
        if (entry == null) {
            if (unit.getRange().isAfter(line, column)) {
                return new CompletionContext(
                        unit.members.members.isEmpty() ? ContextType.BEFORE_FIRST_NO_MEMBERS : ContextType.BEFORE_FIRST_WITH_MEMBERS,
                        line, column);
            }
            if (unit.getRange().isBefore(line, column)) {
                if (unit.getRange().endsWith(line, column)) {
                    return getAtLastContext(unit, line, column);
                } else {
                    if (unit.members.isOpen() && unit.statements.statements.isEmpty()) {
                        TextRange last = unit.members.members.getLast().getRange();
                        line = last.getLine2();
                        column = last.getColumn2();
                        entry = find(null, unit, line, column);
                        if (entry == null) {
                            throw new InternalException();
                        }
                        return new CompletionContext(entry, line, column);
                    } else if (unit.statements.isOpen()) {
                        BoundStatementNode statement = unit.statements.statements.getLast();
                        if (statement instanceof BoundVariableDeclarationNode variable && variable.expression != null &&
                                !variable.expression.isOpen() && variable.expression.getRange().getLine2() < line) {
                            return getAtLastContext(unit, line, column);
                        }
                        TextRange last = statement.getRange();
                        line = last.getLine2();
                        column = last.getColumn2();
                        entry = find(null, unit, line, column);
                        if (entry == null) {
                            throw new InternalException();
                        }
                        return new CompletionContext(entry, line, column);
                    } else {
                        return new CompletionContext(
                                unit.statements.statements.isEmpty() ? ContextType.AFTER_LAST_NO_STATEMENTS : ContextType.AFTER_LAST_WITH_STATEMENTS,
                                line, column);
                    }
                }
            }
            return new CompletionContext(ContextType.NO_CODE, line, column);
        } else {
            return new CompletionContext(entry, line, column).recoverNewExpression();
        }
    }

    // Whitespace after new can put the cursor on an enclosing assignment, call,
    // or block. Look through conversions and other wrappers at the preceding token.
    private CompletionContext recoverNewExpression() {
        if (prev == null || prev.isMissing()) {
            return this;
        }
        TextRange range = prev.getRange();
        SearchEntry last = find(entry, prev, range.getLine2(), range.getColumn2());
        if (last == null || !(last.node instanceof BoundInvalidExpressionNode invalid) ||
                invalid.syntaxNode == null || invalid.syntaxNode.nodes.isEmpty() ||
                !(invalid.syntaxNode.nodes.getFirst() instanceof Token keyword) || !keyword.is(TokenType.NEW)) {
            return this;
        }

        Token token = switch (invalid.syntaxNode.nodes.getLast()) {
            case Token t -> t;
            case CustomTypeNode type -> type.token;
            case PredefinedTypeNode type -> type.token;
            default -> null;
        };
        if (token != null && token.getTrailingTrivia().stream().anyMatch(t -> t.getRange().containsOrEnds(line, column))) {
            return new CompletionContext(last, range.getLine2(), range.getColumn2());
        }
        return this;
    }

    public CompletionContext up() {
        if (this.type != ContextType.WITHIN) {
            return null;
        }
        if (this.entry == null || this.entry.parent == null) {
            return null;
        }
        return new CompletionContext(this.entry.parent, line, column);
    }

    public boolean canType() {
        return canTypeLazy.value();
    }

    public boolean canVoid() {
        return canVoidLazy.value();
    }

    public boolean canUnitMember() {
        return canUnitMemberLazy.value();
    }

    public boolean isBaseType() {
        if (entry == null) {
            return false;
        }
        SearchEntry owner = entry.node instanceof BoundTypeNode ? entry.parent : entry;
        return !(entry.node instanceof BoundJavaTypeNode) && owner.node instanceof BoundClassNode clazz && clazz.syntaxNode.colon != null &&
                TextRange.isBetween(line, column, clazz.syntaxNode.colon, clazz.syntaxNode.openBrace);
    }

    public boolean canClassMember() {
        return canClassMemberLazy.value();
    }

    public boolean canStatement() {
        return canStatementLazy.value();
    }

    public boolean canExpression() {
        return canExpressionLazy.value();
    }

    public boolean isFunctionBoundary() {
        if (entry == null) {
            return true;
        }
        if (entry.node.is(BoundNodeType.FUNCTION_DECLARATION)) {
            return true;
        }
        if (entry.node.is(BoundNodeType.CLASS_METHOD)) {
            return true;
        }
        if (entry.node.is(BoundNodeType.CLASS_CONSTRUCTOR)) {
            return true;
        }
        return false;
    }

    public CompletionContext closestStatement(BinderOutput output) {
        if (entry == null) {
            if (type == ContextType.AFTER_LAST_NO_STATEMENTS) {
                return null;
            }
            if (type == ContextType.AFTER_LAST_WITH_STATEMENTS) {
                return new CompletionContext(
                        new SearchEntry(
                                new SearchEntry(null, output.unit()),
                                output.unit().statements),
                        line, column);
            }
            return null;
        }

        CompletionContext current = this;
        while (true) {
            if (current.entry.node instanceof BoundStatementNode) {
                return current;
            }
            if (current.entry.node.getNodeType() == BoundNodeType.FUNCTION_DECLARATION) {
                return null;
            }
            if (current.entry.node.getNodeType() == BoundNodeType.CLASS_METHOD) {
                return null;
            }
            if (current.entry.node.getNodeType() == BoundNodeType.CLASS_CONSTRUCTOR) {
                return null;
            }
            current = current.up();
            if (current == null) {
                return null;
            }
        }
    }

    public BoundStatementNode getPreviousStatement(BinderOutput output) {
        CompletionContext context = closestStatement(output);
        if (context == null) {
            return null;
        }

        CompletionContext parent = context.up();
        if (parent.entry == null) {
            return null;
        }

        if (parent.entry.node.is(BoundNodeType.STATEMENTS_LIST)) {
            BoundStatementsListNode list = (BoundStatementsListNode) parent.entry.node;
            for (int i = 1; i < list.statements.size(); i++) {
                if (list.statements.get(i) == context.entry.node) {
                    return list.statements.get(i - 1);
                }
            }
        }

        if (parent.entry.node.is(BoundNodeType.BLOCK_STATEMENT)) {
            BoundBlockStatementNode block = (BoundBlockStatementNode) parent.entry.node;
            for (int i = 1; i < block.statements.size(); i++) {
                if (block.statements.get(i) == context.entry.node) {
                    return block.statements.get(i - 1);
                }
            }
        }

        return null;
    }

    private boolean canUnitMemberInternal() {
        if (type == ContextType.NO_CODE) {
            return true;
        }
        if (type == ContextType.BEFORE_FIRST_NO_MEMBERS || type == ContextType.BEFORE_FIRST_WITH_MEMBERS) {
            return true;
        }
        if (type == ContextType.AFTER_LAST_NO_STATEMENTS) {
            return true;
        }

        if (type == ContextType.WITHIN) {
            if (entry.node.getNodeType() == BoundNodeType.COMPILATION_UNIT) {
                return true;
            }

            // below we check if unfinished first characters, for example "ty<cursor>"
            // on the boundary between unit members and statements
            // may become unit members

            SearchEntry current = entry;
            switch (current.node.getNodeType()) {
                case NAME_EXPRESSION -> {
                    SearchEntry parent = current.parent;
                    if (parent.node.getNodeType() != BoundNodeType.EXPRESSION_STATEMENT) {
                        return false;
                    }

                    SearchEntry grandParent = parent.parent;
                    if (grandParent.node.getNodeType() != BoundNodeType.STATEMENTS_LIST) {
                        return false;
                    }

                    BoundStatementsListNode statements = (BoundStatementsListNode) grandParent.node;
                    BoundExpressionStatementNode statement = (BoundExpressionStatementNode) parent.node;
                    if (statements.statements.getFirst() != statement) {
                        return false;
                    }

                    // this is first statement, and it is open
                    // meaning it can also be unit node
                    return statement.isOpen();
                }
                default -> {
                    return false;
                }
            }
        }

        return false;
    }

    private boolean canClassMemberInternal() {
        if (entry == null) {
            return false;
        }

        if (entry.node.getNodeType() == BoundNodeType.CLASS_DECLARATION) {
            BoundClassNode classNode = (BoundClassNode) entry.node;
            return TextRange.isBetween(line, column, classNode.syntaxNode.openBrace, classNode.syntaxNode.closeBrace);
        }

        return false;
    }

    private boolean canStatementInternal() {
        if (entry == null) {
            if (type == ContextType.NO_CODE) {
                return true;
            }
            if (type == ContextType.BEFORE_FIRST_NO_MEMBERS) {
                return true;
            }
            if (type == ContextType.AFTER_LAST_NO_STATEMENTS || type == ContextType.AFTER_LAST_WITH_STATEMENTS) {
                return true;
            }
            return false;
        }

        if (type == ContextType.WITHIN && entry.node.getNodeType() == BoundNodeType.COMPILATION_UNIT) {
            return true;
        }

        // handle cases like this:
        // i<cursor>
        if (entry.isSingleWordStatementStart(line, column)) {
            return true;
        }

        return switch (entry.node.getNodeType()) {

            case STATEMENTS_LIST, BLOCK_STATEMENT -> true;

            case FOR_LOOP_STATEMENT -> {
                BoundForLoopStatementNode loop = (BoundForLoopStatementNode) entry.node;
                yield !loop.syntaxNode.closeParen.isMissing() && between(loop.syntaxNode.closeParen, loop.body);
            }

            case FOREACH_LOOP_STATEMENT -> {
                BoundForEachLoopStatementNode loop = (BoundForEachLoopStatementNode) entry.node;
                yield !loop.syntaxNode.closeParen.isMissing() && between(loop.syntaxNode.closeParen, loop.body);
            }

            case WHILE_LOOP_STATEMENT -> {
                var loop = (BoundWhileLoopStatementNode) entry.node;
                yield !loop.syntaxNode.closeParen.isMissing() && between(loop.syntaxNode.closeParen, loop.body);
            }

            case IF_STATEMENT -> {
                BoundIfStatementNode ifStatementNode = (BoundIfStatementNode) entry.node;
                if (ifStatementNode.syntaxNode.closeParen.isMissing()) {
                    yield false;
                }
                if (ifStatementNode.syntaxNode.elseToken != null) {
                    if (ifStatementNode.syntaxNode.elseToken.getRange().isBefore(line, column)) {
                        if (ifStatementNode.elseStatement.getNodeType() == BoundNodeType.INVALID_STATEMENT) {
                            yield true;
                        }
                        if (ifStatementNode.elseStatement.getRange().isAfter(line, column)) {
                            yield true;
                        }
                    }
                    if (ifStatementNode.syntaxNode.closeParen.getRange().isBefore(line, column) && ifStatementNode.syntaxNode.elseToken.getRange().isAfter(line, column)) {
                        if (ifStatementNode.thenStatement.getNodeType() == BoundNodeType.INVALID_STATEMENT) {
                            yield true;
                        }
                        if (ifStatementNode.thenStatement.getRange().isAfter(line, column)) {
                            yield true;
                        }
                    }
                } else {
                    if (ifStatementNode.syntaxNode.closeParen.getRange().isBefore(line, column)) {
                        if (ifStatementNode.thenStatement.getNodeType() == BoundNodeType.INVALID_STATEMENT) {
                            yield true;
                        }
                        if (ifStatementNode.thenStatement.getRange().isAfter(line, column)) {
                            yield true;
                        }
                    }
                }
                yield false;
            }

            default -> {
                // handle: <cursor>(expr).method();
                if (entry.node instanceof BoundExpressionNode) {
                    SearchEntry current = entry;
                    while (current.parent != null) {
                        current = current.parent;
                        if (current.node instanceof BoundExpressionStatementNode) {
                            if (current.node.getRange().getLine1() == line && current.node.getRange().getColumn1() == column) {
                                yield true;
                            }
                            break;
                        }
                        if (!(current.node instanceof BoundExpressionNode)) {
                            break;
                        }
                    }
                }
                yield false;
            }
        };
    }

    boolean atLoopInitializer() {
        if (entry == null) {
            return false;
        }
        return switch (entry.node) {
            case BoundForLoopStatementNode statement -> {
                var loop = statement.syntaxNode;
                yield !loop.openParen.isMissing() && between(loop.openParen, loop.init != null ? loop.init : loop.semicolon1);
            }
            case BoundForEachLoopStatementNode statement -> {
                var loop = statement.syntaxNode;
                yield !loop.openParen.isMissing() && between(loop.openParen, loop.let.isMissing() ? loop.name : loop.let);
            }
            default -> false;
        };
    }

    private boolean between(Locatable left, Locatable right) {
        return TextRange.isBetween2(line, column, left, right);
    }

    private boolean atStatementOperand(@Nullable BoundNode node) {
        return switch (node) {
            case BoundReturnStatementNode statement -> {
                var syntax = statement.syntaxNode;
                yield atKeywordOperand(syntax.keyword, syntax.expression, syntax.semicolon);
            }
            case BoundThrowStatementNode statement -> {
                var syntax = statement.syntaxNode;
                yield atKeywordOperand(syntax.keyword, syntax.expression, syntax.semicolon);
            }
            case null, default -> false;
        };
    }

    private boolean atKeywordOperand(Token keyword, @Nullable ExpressionNode expression, @Nullable Token semicolon) {
        if (expression != null) {
            return between(keyword, expression);
        }
        if (semicolon != null && !semicolon.isMissing()) {
            return between(keyword, semicolon);
        }
        return keyword.getRange().endsWith(line, column) ||
                keyword.getTrailingTrivia().stream().anyMatch(t -> t.getRange().containsOrEnds(line, column));
    }

    private boolean atElementStart(Token open, SeparatedList<ExpressionNode> items, Token close) {
        Token separator = open;
        for (int i = 0; i < items.size(); i++) {
            if (between(separator, items.getNodeAt(i))) {
                return true;
            }
            if (i >= items.getCommas().size()) {
                return false;
            }
            separator = items.getCommaAfter(i);
        }
        return between(separator, close);
    }

    private boolean canExpressionInternal() {
        if (entry == null) {
            if (type == ContextType.NO_CODE) {
                return true;
            }
            if (type == ContextType.AFTER_LAST_NO_STATEMENTS || type == ContextType.AFTER_LAST_WITH_STATEMENTS) {
                return true;
            }
            return false;
        }

        return switch (entry.node.getNodeType()) {

            case FUNCTION_DECLARATION -> {
                BoundFunctionDeclarationNode function = (BoundFunctionDeclarationNode) entry.node;
                yield function.syntaxNode.equal != null && function.syntaxNode.equal.getRange().isBefore(line, column);
            }

            case CLASS_METHOD -> {
                BoundClassMethodNode methodNode = (BoundClassMethodNode) entry.node;
                if (methodNode.syntaxNode.equal != null) {
                    yield methodNode.syntaxNode.equal.getRange().isBefore(line, column);
                } else {
                    yield false;
                }
            }

            case CLASS_UNARY_OPERATION -> {
                BoundClassUnaryOperationNode operationNode = (BoundClassUnaryOperationNode) entry.node;
                if (operationNode.syntaxNode.equal != null) {
                    yield operationNode.syntaxNode.equal.getRange().isBefore(line, column);
                } else {
                    yield false;
                }
            }

            case CLASS_BINARY_OPERATION -> {
                BoundClassBinaryOperationNode operationNode = (BoundClassBinaryOperationNode) entry.node;
                if (operationNode.syntaxNode.equal != null) {
                    yield operationNode.syntaxNode.equal.getRange().isBefore(line, column);
                } else {
                    yield false;
                }
            }

            case EXTENSION_METHOD -> {
                BoundExtensionMethodNode methodNode = (BoundExtensionMethodNode) entry.node;
                if (methodNode.syntaxNode.equal != null) {
                    yield methodNode.syntaxNode.equal.getRange().isBefore(line, column);
                } else {
                    yield false;
                }
            }

            case EXTENSION_UNARY_OPERATION -> {
                BoundExtensionUnaryOperationNode operationNode = (BoundExtensionUnaryOperationNode) entry.node;
                if (operationNode.syntaxNode.equal != null) {
                    yield operationNode.syntaxNode.equal.getRange().isBefore(line, column);
                } else {
                    yield false;
                }
            }

            case EXTENSION_BINARY_OPERATION -> {
                BoundExtensionBinaryOperationNode operationNode = (BoundExtensionBinaryOperationNode) entry.node;
                if (operationNode.syntaxNode.equal != null) {
                    yield operationNode.syntaxNode.equal.getRange().isBefore(line, column);
                } else {
                    yield false;
                }
            }

            case STATIC_VARIABLE -> {
                BoundStaticVariableNode variableNode = (BoundStaticVariableNode) entry.node;
                if (variableNode.syntaxNode.equal == null) {
                    yield false;
                } else {
                    yield variableNode.syntaxNode.equal.getRange().isBefore(line, column);
                }
            }

            case IF_STATEMENT -> {
                BoundIfStatementNode statement = (BoundIfStatementNode) entry.node;
                // if (<cursor> <condition>
                if (TextRange.isBetween2(line, column, statement.syntaxNode.openParen, statement.condition)) {
                    yield true;
                } else {
                    yield canStatement();
                }
            }
            case VARIABLE_DECLARATION -> {
                var declaration = ((BoundVariableDeclarationNode) entry.node).syntaxNode;
                yield declaration.equal != null && declaration.expression != null &&
                        between(declaration.equal, declaration.expression);
            }
            case ASSIGNMENT_STATEMENT -> {
                var statement = ((BoundAssignmentStatementNode) entry.node).syntaxNode;
                yield between(statement.operator, statement.right);
            }
            case AUGMENTED_ASSIGNMENT_STATEMENT -> {
                var statement = ((BoundAugmentedAssignmentStatementNode) entry.node).syntaxNode;
                yield between(statement.operator, statement.right);
            }
            case PARENTHESIZED_EXPRESSION -> {
                var group = ((BoundParenthesizedExpressionNode) entry.node).syntaxNode;
                yield between(group.openParen, group.inner) || canStatement();
            }
            case RETURN_STATEMENT, THROW_STATEMENT -> atStatementOperand(entry.node) || canStatement();
            case AWAIT_EXPRESSION -> {
                var await = ((BoundAwaitExpressionNode) entry.node).syntaxNode;
                yield between(await.keyword, await.expression) || canStatement();
            }
            case THROW_EXPRESSION -> {
                var statement = ((BoundThrowExpressionNode) entry.node).syntaxNode;
                yield between(statement.keyword, statement.expression);
            }
            case UNARY_OPERATOR -> entry.node.getRange().endsWith(line, column);
            case UNARY_EXPRESSION -> {
                var unary = ((BoundUnaryExpressionNode) entry.node).syntaxNode;
                yield between(unary.operator, unary.operand);
            }
            case CONDITIONAL_EXPRESSION -> {
                var conditional = ((BoundConditionalExpressionNode) entry.node).syntaxNode;
                yield between(conditional.questionMark, conditional.whenTrue) ||
                        between(conditional.colon, conditional.whenFalse);
            }
            case COLLECTION_EXPRESSION, EMPTY_COLLECTION_EXPRESSION -> {
                var collection = entry.node instanceof BoundCollectionExpressionNode items ?
                        items.syntaxNode : ((BoundEmptyCollectionExpressionNode) entry.node).syntaxNode;
                yield atElementStart(collection.openBracket, collection.list, collection.closeBracket);
            }
            case INDEX_EXPRESSION -> {
                var index = ((BoundIndexExpressionNode) entry.node).syntaxNode;
                yield between(index.openBracket, index.index);
            }
            case ARRAY_CREATION_EXPRESSION -> {
                var array = ((BoundArrayCreationExpressionNode) entry.node).syntaxNode;
                yield between(array.openBracket, array.lengthExpression);
            }
            case INVALID_EXPRESSION -> {
                // A non-void return without a value has a synthetic invalid expression.
                if (entry.parent.node instanceof BoundReturnStatementNode statement && statement.syntaxNode.expression == null) {
                    yield atStatementOperand(statement);
                }
                // An empty pair of brackets after new is parsed as an array type.
                yield incompleteNewType() instanceof ArrayTypeNode array && between(array.openBracket, array.closeBracket);
            }
            case ARRAY_INITIALIZER_EXPRESSION -> {
                var array = ((BoundArrayInitializerExpressionNode) entry.node).syntaxNode;
                yield atElementStart(array.openBrace, array.list, array.closeBrace);
            }
            case WHILE_LOOP_STATEMENT -> {
                var loop = ((BoundWhileLoopStatementNode) entry.node).syntaxNode;
                yield between(loop.openParen, loop.condition) || canStatement();
            }
            case FOR_LOOP_STATEMENT -> {
                var loop = ((BoundForLoopStatementNode) entry.node).syntaxNode;
                Locatable conditionEnd = loop.semicolon2.isMissing() ? loop.closeParen : loop.semicolon2;
                yield atLoopInitializer() || canStatement() ||
                        (!loop.semicolon1.isMissing() && between(loop.semicolon1, loop.condition != null ? loop.condition : conditionEnd)) ||
                        (!loop.semicolon2.isMissing() && between(loop.semicolon2, loop.update != null ? loop.update : loop.closeParen));
            }
            case FOREACH_LOOP_STATEMENT -> {
                var loop = ((BoundForEachLoopStatementNode) entry.node).syntaxNode;
                yield (!loop.in.isMissing() && between(loop.in, loop.iterable)) || canStatement();
            }

            case ARGUMENTS_LIST, BINARY_EXPRESSION, IN_EXPRESSION -> true;

            case BINARY_OPERATOR -> entry.node.getRange().isBefore(line, column);

            case UNCONVERTED_LAMBDA -> {
                BoundUnconvertedLambdaExpressionNode lambda = (BoundUnconvertedLambdaExpressionNode) entry.node;
                if (lambda.syntaxNode.arrow.getRange().isBefore(line, column)) {
                    yield lambda.isOpen() || lambda.syntaxNode.body.getRange().isAfter(line, column);
                } else {
                    yield false;
                }
            }

            case LAMBDA_EXPRESSION -> {
                BoundLambdaExpressionNode lambda = (BoundLambdaExpressionNode) entry.node;
                yield lambda.isOpen() && lambda.syntaxNode.arrow.getRange().isBefore(line, column);
            }

            case META_CAST_EXPRESSION -> {
                BoundMetaCastExpressionNode meta = (BoundMetaCastExpressionNode) entry.node;
                yield TextRange.isBetween2(line, column, meta.syntaxNode.openParen, meta.syntaxNode.comma);
            }

            case META_TYPE_OF_EXPRESSION -> {
                BoundMetaTypeOfExpressionNode meta = (BoundMetaTypeOfExpressionNode) entry.node;
                yield TextRange.isBetween(line, column, meta.syntaxNode.openParen, meta.syntaxNode.closeParen);
            }

            case STATIC_REFERENCE -> {
                BoundTypeNode type = ((BoundStaticReferenceExpression) entry.node).typeNode;
                yield type instanceof BoundDeclaredClassTypeNode || type instanceof BoundAliasedTypeNode || canStatement();
            }

            case NAME_EXPRESSION -> {
                yield switch (entry.parent.node.getNodeType()) {
                    case VARIABLE_DECLARATION -> {
                        BoundVariableDeclarationNode declarationNode = (BoundVariableDeclarationNode) entry.parent.node;
                        yield declarationNode.name != entry.node;
                    }
                    case FOREACH_LOOP_STATEMENT -> ((BoundForEachLoopStatementNode) entry.parent.node).name != entry.node;
                    case PARAMETER, CLASS_FIELD, FUNCTION_DECLARATION, CLASS_METHOD, EXTENSION_METHOD -> false;
                    case STATIC_VARIABLE -> ((BoundStaticVariableNode) entry.parent.node).name != entry.node;
                    default -> true;
                };
            }

            case ASSIGNMENT_OPERATOR -> {
                yield up().canExpression();
            }

            default -> canStatement();
        };
    }

    // Until '(' or '[' is typed, the parser keeps the type on an invalid new expression.
    @Nullable TypeNode incompleteNewType() {
        if (entry == null || !(entry.node instanceof BoundInvalidExpressionNode invalid) ||
                invalid.syntaxNode == null || invalid.syntaxNode.nodes.size() != 2 ||
                !(invalid.syntaxNode.nodes.getFirst() instanceof Token keyword) || !keyword.is(TokenType.NEW) ||
                !(invalid.syntaxNode.nodes.getLast() instanceof TypeNode typeNode)) {
            return null;
        }
        return typeAtCursor(typeNode);
    }

    private @Nullable TypeNode typeAtCursor(ParserNode node) {
        for (var child : node.getChildNodes()) {
            if (child instanceof ParserNode nested && child.getRange().containsOrEnds(line, column)) {
                TypeNode found = typeAtCursor(nested);
                if (found != null) {
                    return found;
                }
            }
        }
        return node instanceof TypeNode type && node.getRange().containsOrEnds(line, column) ? type : null;
    }

    private boolean afterNewKeyword() {
        return entry.node instanceof BoundInvalidExpressionNode invalid &&
                invalid.syntaxNode != null && invalid.syntaxNode.nodes.size() == 1 &&
                invalid.syntaxNode.nodes.getFirst() instanceof Token token && token.is(TokenType.NEW) &&
                token.getRange().isBefore(line, column);
    }

    private boolean canTypeInternal() {
        if (canUnitMember()) {
            return true;
        }

        if (entry == null) {
            return false;
        }

        if (afterNewKeyword()) {
            return true;
        }

        return switch (entry.node.getNodeType()) {
            case EXTENSION_DECLARATION -> {
                BoundExtensionNode extension = (BoundExtensionNode) entry.node;
                yield TextRange.isBetween2(line, column, extension.syntaxNode.openParen, extension.syntaxNode.closeParen);
            }

            case STATIC_VARIABLE -> {
                BoundStaticVariableNode variable = (BoundStaticVariableNode) entry.node;
                yield atAnnotation(variable.syntaxNode.colon, variable.type);
            }

            case VARIABLE_DECLARATION -> {
                BoundVariableDeclarationNode variable = (BoundVariableDeclarationNode) entry.node;
                yield atAnnotation(variable.syntaxNode.colon, variable.type);
            }

            case FOREACH_LOOP_STATEMENT -> {
                BoundForEachLoopStatementNode loop = (BoundForEachLoopStatementNode) entry.node;
                yield atAnnotation(loop.syntaxNode.colon, loop.typeNode) || canStatement();
            }

            case PARAMETER -> {
                BoundParameterNode parameter = (BoundParameterNode) entry.node;
                yield parameter.syntaxNode != null && atAnnotation(parameter.syntaxNode.colon, parameter.getTypeNode());
            }

            case CLASS_FIELD -> {
                BoundClassFieldNode field = (BoundClassFieldNode) entry.node;
                yield atAnnotation(field.syntaxNode.colon, field.typeNode);
            }

            case CLASS_BINARY_OPERATION, CLASS_UNARY_OPERATION -> {
                BoundClassOperatorOverloadNode operation = (BoundClassOperatorOverloadNode) entry.node;
                yield atAnnotation(operation.syntaxNode.colon, operation.returnTypeNode);
            }

            case EXTENSION_BINARY_OPERATION, EXTENSION_UNARY_OPERATION -> {
                BoundExtensionOperatorOverloadNode operation = (BoundExtensionOperatorOverloadNode) entry.node;
                yield atAnnotation(operation.syntaxNode.colon, operation.returnTypeNode);
            }

            case FUNCTION_DECLARATION, CLASS_METHOD, EXTENSION_METHOD -> canVoid();

            case META_CAST_EXPRESSION -> {
                BoundMetaCastExpressionNode meta = (BoundMetaCastExpressionNode) entry.node;
                yield TextRange.isBetween(line, column, meta.syntaxNode.comma, meta.syntaxNode.closeParen);
            }

            case META_TYPE_EXPRESSION -> {
                BoundMetaTypeExpressionNode meta = (BoundMetaTypeExpressionNode) entry.node;
                yield TextRange.isBetween(line, column, meta.syntaxNode.openParen, meta.syntaxNode.closeParen);
            }

            case TYPE_ALIAS -> {
                BoundTypeAliasNode alias = (BoundTypeAliasNode) entry.node;
                yield TextRange.isBetween2(line, column, alias.syntaxNode.equal, alias.syntaxNode.semicolon);
            }

            case TYPE_CAST_EXPRESSION -> {
                var cast = ((BoundTypeCastExpressionNode) entry.node).syntaxNode;
                yield between(cast.keyword, cast.type);
            }
            case IS_EXPRESSION -> {
                var test = ((BoundIsExpressionNode) entry.node).syntaxNode;
                yield between(test.keyword, test.pattern);
            }
            case NOT_PATTERN -> {
                var pattern = ((BoundNotPattern) entry.node).syntaxNode;
                yield between(pattern.keyword, pattern.inner);
            }
            case TYPE_ARGUMENT_LIST -> {
                BoundTypeArgumentListNode type = (BoundTypeArgumentListNode) entry.node;
                yield TextRange.isBetween2(line, column, type.syntaxNode.open, type.syntaxNode.close);
            }

            case PARAMETERIZED_TYPE -> {
                BoundParameterizedTypeNode type = (BoundParameterizedTypeNode) entry.node;
                yield TextRange.isBetween2(line, column, type.syntaxNode.open, type.syntaxNode.close);
            }

            case PARENTHESIZED_TYPE -> {
                BoundParenthesizedTypeNode group = (BoundParenthesizedTypeNode) entry.node;
                yield TextRange.isBetween2(line, column, group.syntaxNode.openParen, group.syntaxNode.closeParen);
            }

            case FUNCTION_TYPE -> {
                BoundFunctionTypeNode function = (BoundFunctionTypeNode) entry.node;
                yield TextRange.isBetween2(line, column, function.syntaxNode.arrow, function.returnTypeNode) ||
                        (function.syntaxNode.openParen != null && function.syntaxNode.closeParen != null &&
                                TextRange.isBetween2(line, column, function.syntaxNode.openParen, function.syntaxNode.closeParen));
            }

            case INVALID_TYPE, PREDEFINED_TYPE, CUSTOM_TYPE, DECLARED_CLASS_TYPE, ALIASED_TYPE, VOID_TYPE -> {
                yield entry.parent.node.isNot(BoundNodeType.CLASS_DECLARATION);
            }

            case INVALID_EXPRESSION -> {
                TypeNode type = incompleteNewType();
                if (type instanceof ParameterizedTypeNode generic) {
                    yield TextRange.isBetween2(line, column, generic.open, generic.close);
                }
                yield type instanceof CustomTypeNode || type instanceof InvalidTypeNode || type instanceof PredefinedTypeNode;
            }

            default -> canStatement();
        };
    }

    private boolean atAnnotation(Token colon, BoundTypeNode type) {
        return colon != null && !colon.isMissing() && TextRange.isBetween2(line, column, colon, type);
    }

    private boolean canVoidInternal() {
        if (entry == null || entry.node instanceof BoundJavaTypeNode) {
            return false;
        }

        SearchEntry context = entry.node instanceof BoundTypeNode && !(entry.node instanceof BoundFunctionTypeNode) ?
                entry.parent : entry;
        return switch (context.node) {
            case BoundFunctionDeclarationNode function -> atReturnType(function.syntaxNode.colon, function.returnType);
            case BoundClassMethodNode method -> atReturnType(method.syntaxNode.colon, method.typeNode);
            case BoundExtensionMethodNode method -> atReturnType(method.syntaxNode.colon, method.typeNode);
            case BoundFunctionTypeNode function -> atReturnType(function.syntaxNode.arrow, function.returnTypeNode);
            default -> false;
        };
    }

    private boolean atReturnType(Token separator, BoundTypeNode type) {
        return type == entry.node || atAnnotation(separator, type);
    }

    private static CompletionContext getAtLastContext(BoundCompilationUnitNode unit, int line, int column) {
        if (unit.statements.statements.isEmpty()) {
            return new CompletionContext(ContextType.AFTER_LAST_NO_STATEMENTS, line, column);
        }

        SearchEntry root = new SearchEntry(null, unit);
        SearchEntry child = new SearchEntry(root, unit.statements);

        return new CompletionContext(child, line, column);
    }

    private static SearchEntry find(SearchEntry parent, BoundNode node, int line, int column) {
        if (node.getRange().containsOrEnds(line, column) && node.getRange().getLength() > 0) {
            SearchEntry entry = new SearchEntry(parent, node);
            for (BoundNode child : node.getChildren()) {
                if (child.getRange().containsOrEnds(line, column) && child.getRange().getLength() > 0) {
                    return find(entry, child, line, column);
                }
            }
            return entry;
        } else {
            return null;
        }
    }
}
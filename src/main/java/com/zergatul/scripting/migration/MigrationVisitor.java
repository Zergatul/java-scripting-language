package com.zergatul.scripting.migration;

import com.zergatul.scripting.InternalException;
import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.migration.legacy.lexer.Token;
import com.zergatul.scripting.migration.legacy.parser.nodes.*;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class MigrationVisitor {

    private record Edit(int start, int end, String replacement) {}

    private final String code;
    private final int from;
    private final int to;
    private final List<Edit> edits = new ArrayList<>();

    MigrationVisitor(String code) {
        this(code, 0, code.length());
    }

    private MigrationVisitor(String code, int from, int to) {
        this.code = code;
        this.from = from;
        this.to = to;
    }

    String migrate(ParserNode root) {
        visit(root, null);
        if (edits.isEmpty()) {
            return code.substring(from, to);
        }

        // Every range refers to the original script, including nested types.
        edits.sort(Comparator.comparingInt(Edit::start).reversed());
        StringBuilder result = new StringBuilder(code.substring(from, to));
        int boundary = to;
        for (Edit edit : edits) {
            if (edit.start < from || edit.end > boundary) {
                throw new InternalException("Overlapping migration edits");
            }
            result.replace(edit.start - from, edit.end - from, edit.replacement);
            boundary = edit.start;
        }
        return result.toString();
    }

    private void visit(ParserNode node, @Nullable ParserNode parent) {
        if (node instanceof TypeNode type && parent != null && moveDeclarationType(type, parent)) {
            return;
        }
        switch (node) {
            case ClassConstructorNode constructor -> expressionBody(constructor.arrow);
            case TypeAliasNode alias -> replace(alias.keyword, "type");
            case JavaTypeNode java -> {
                replace(java.openBracket, "::");
                removeClosingBracket(java.closeBracket);
            }
            case MemberAccessExpressionNode access when access.callee instanceof StaticReferenceNode reference &&
                    reference.typeNode instanceof JavaTypeNode ->
                    replace(access.operator, access.isPrivate() ? "::#" : "::");
            case FunctionTypeNode function -> {
                // Arrows associate to the right and bind less tightly than arrays.
                // fn<fn<A => B> => C> needs (A => B) => C, unlike fn<A => fn<B => C>>.
                boolean group = parent instanceof ArrayTypeNode || parent instanceof ArrayCreationExpressionNode ||
                        parent instanceof FunctionTypeNode outer && outer.openParen == null && outer.returnTypeNode != function;
                replace(function.fn, "");
                replace(function.openBracket, group ? "(" : "");
                if (group) {
                    replace(function.closeBracket, ")");
                } else {
                    removeClosingBracket(function.closeBracket);
                }
            }
            default -> {}
        }

        for (var child : node.getChildNodes()) {
            if (child instanceof ParserNode nested) {
                visit(nested, node);
            }
        }
    }

    // Render a moved type separately so its nested edits travel with it.
    private String renderType(TypeNode type) {
        return new MigrationVisitor(code, start(type), end(type)).migrate(type);
    }

    private boolean moveDeclarationType(TypeNode type, ParserNode parent) {
        switch (parent) {
            case VariableDeclarationNode local -> variable(type, local.name, true);
            case ForEachLoopStatementNode loop -> variable(type, loop.name, true);
            case StaticVariableNode field -> variable(type, field.name, false);
            case ClassFieldNode field -> variable(type, field.name, false);
            case ParameterNode parameter -> variable(type, parameter.getName(), false);
            case FunctionNode function -> {
                replace(type, end(type) == start(function.name) ? "function " : "function");
                signature(type, function.parameters, function.arrow);
            }
            case ClassMethodNode method -> {
                removeType(type, method.name);
                signature(type, method.parameters, method.arrow);
            }
            case ClassOperatorOverloadNode operator -> {
                removeType(type, operator.parameters);
                signature(type, operator.parameters, operator.arrow);
            }
            default -> { return false; }
        }
        return true;
    }

    private void variable(TypeNode type, NameExpressionNode name, boolean local) {
        if (type instanceof LetTypeNode) {
            return;
        }
        String gap = code.substring(end(type), start(name));
        String prefix = local ? "let " : "";
        edits.add(new Edit(start(type), end(name),
                prefix + name.value + ":" + (gap.isEmpty() ? " " : gap) + renderType(type)));
    }

    private void removeType(TypeNode type, ParserNode next) {
        int end = end(type);
        while (end < start(next) && (code.charAt(end) == ' ' || code.charAt(end) == '\t')) {
            end++;
        }
        edits.add(new Edit(start(type), end, ""));
    }

    private void signature(TypeNode type, ParameterListNode parameters, @Nullable Token arrow) {
        replace(parameters.closeParen, "): " + renderType(type));
        expressionBody(arrow);
    }

    private void expressionBody(@Nullable Token arrow) {
        if (arrow != null) {
            replace(arrow, "=");
        }
    }

    private void removeClosingBracket(Token bracket) {
        // A closing '>' may be the only separator before a pattern variable.
        int next = end(bracket);
        replace(bracket, next < to && Character.isJavaIdentifierStart(code.charAt(next)) ? " " : "");
    }

    private void replace(Locatable node, String replacement) {
        edits.add(new Edit(start(node), end(node), replacement));
    }

    private static int start(Locatable node) {
        return node.getRange().getPosition();
    }

    private static int end(Locatable node) {
        return start(node) + node.getRange().getLength();
    }
}
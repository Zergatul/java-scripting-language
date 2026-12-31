package com.zergatul.scripting.migration;

import com.zergatul.scripting.InternalException;
import com.zergatul.scripting.migration.legacy.lexer.Token;
import com.zergatul.scripting.migration.legacy.parser.nodes.*;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class MigrationVisitor {

    private record Edit(int start, int end, String replacement) {}

    private final String code;
    private final List<Edit> edits = new ArrayList<>();

    MigrationVisitor(String code) {
        this.code = code;
    }

    String migrate(CompilationUnitNode unit) {
        visit(unit, null);
        if (edits.isEmpty()) {
            return code;
        }

        // Every range refers to the original script, including nested types.
        edits.sort(Comparator.comparingInt(Edit::start).reversed());
        StringBuilder result = new StringBuilder(code);
        int boundary = code.length();
        for (Edit edit : edits) {
            if (edit.end > boundary) {
                throw new InternalException("Overlapping migration edits");
            }
            result.replace(edit.start, edit.end, edit.replacement);
            boundary = edit.start;
        }
        return result.toString();
    }

    private void visit(ParserNode node, @Nullable ParserNode parent) {
        switch (node) {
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

    private void removeClosingBracket(Token bracket) {
        // A closing '>' may be the only separator before a pattern variable.
        int next = bracket.getRange().getEnd().getPosition();
        replace(bracket, next < code.length() && Character.isJavaIdentifierStart(code.charAt(next)) ? " " : "");
    }

    private void replace(Token token, String replacement) {
        var range = token.getRange();
        edits.add(new Edit(range.getPosition(), range.getEnd().getPosition(), replacement));
    }
}
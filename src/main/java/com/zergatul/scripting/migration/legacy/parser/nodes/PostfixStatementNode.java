package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.migration.legacy.lexer.Token;
import org.jspecify.annotations.Nullable;

import java.util.List;

public class PostfixStatementNode extends StatementNode {

    public final ExpressionNode expression;
    public final Token operation;
    public final @Nullable Token semicolon;

    public PostfixStatementNode(
            ParserNodeType nodeType,
            ExpressionNode expression,
            Token operation,
            @Nullable Token semicolon
    ) {
        super(nodeType, TextRange.combine(expression, semicolon != null ? semicolon : operation));
        this.expression = expression;
        this.operation = operation;
        this.semicolon = semicolon;
    }

    @Override
    public List<Locatable> getChildNodes() {
        if (semicolon != null) {
            return List.of(expression, operation, semicolon);
        } else {
            return List.of(expression, operation);
        }
    }

    @Override
    public StatementNode updateWithSemicolon(Token semicolon) {
        return new PostfixStatementNode(getNodeType(), expression, operation, semicolon);
    }
}
package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.migration.legacy.lexer.Token;
import org.jspecify.annotations.Nullable;

import java.util.List;

public class ExpressionStatementNode extends StatementNode {

    public final ExpressionNode expression;
    public final @Nullable Token semicolon;

    public ExpressionStatementNode(
            ExpressionNode expression,
            @Nullable Token semicolon
    ) {
        super(ParserNodeType.EXPRESSION_STATEMENT, semicolon == null ? expression.getRange() : TextRange.combine(expression, semicolon));
        this.expression = expression;
        this.semicolon = semicolon;
    }

    @Override
    public boolean isOpen() {
        return expression.isOpen();
    }

    @Override
    public List<Locatable> getChildNodes() {
        if (semicolon != null) {
            return List.of(expression, semicolon);
        } else {
            return List.of(expression);
        }
    }

    @Override
    public StatementNode updateWithSemicolon(Token semicolon) {
        return new ExpressionStatementNode(expression, semicolon);
    }
}
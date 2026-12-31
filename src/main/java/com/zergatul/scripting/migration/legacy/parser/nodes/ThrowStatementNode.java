package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.migration.legacy.lexer.Token;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public class ThrowStatementNode extends StatementNode {

    public final Token keyword;
    public final @Nullable ExpressionNode expression;
    public final @Nullable Token semicolon;

    public ThrowStatementNode(Token keyword, @Nullable ExpressionNode expression, @Nullable Token semicolon) {
        super(ParserNodeType.THROW_STATEMENT, TextRange.combineNullable(keyword, expression, semicolon));
        this.keyword = keyword;
        this.expression = expression;
        this.semicolon = semicolon;
    }

    @Override
    public List<Locatable> getChildNodes() {
        List<Locatable> children = new ArrayList<>();
        children.add(keyword);
        if (expression != null) {
            children.add(expression);
        }
        if (semicolon != null) {
            children.add(semicolon);
        }
        return children;
    }

    @Override
    public StatementNode updateWithSemicolon(Token semicolon) {
        return new ThrowStatementNode(keyword, expression, semicolon);
    }
}
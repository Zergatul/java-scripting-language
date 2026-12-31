package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.migration.legacy.lexer.Token;

import java.util.List;

public class AwaitExpressionNode extends ExpressionNode {

    public final Token keyword;
    public final ExpressionNode expression;

    public AwaitExpressionNode(Token keyword, ExpressionNode expression, TextRange range) {
        super(ParserNodeType.AWAIT_EXPRESSION, range);
        this.keyword = keyword;
        this.expression = expression;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(keyword, expression);
    }
}
package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.migration.legacy.lexer.Token;

import java.util.List;

public class BaseExpressionNode extends ExpressionNode {

    public final Token token;

    public BaseExpressionNode(Token token) {
        super(ParserNodeType.BASE_EXPRESSION, token.getRange());
        this.token = token;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(token);
    }
}
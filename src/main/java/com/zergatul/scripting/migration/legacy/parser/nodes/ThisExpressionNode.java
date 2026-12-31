package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.migration.legacy.lexer.Token;

import java.util.List;

public class ThisExpressionNode extends ExpressionNode {

    public final Token token;

    public ThisExpressionNode(Token token) {
        super(ParserNodeType.THIS_EXPRESSION, token.getRange());
        this.token = token;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(token);
    }
}
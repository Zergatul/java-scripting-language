package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.migration.legacy.lexer.Token;

import java.util.List;

public class NullExpressionNode extends ExpressionNode {

    public final Token token;

    public NullExpressionNode(Token token) {
        super(ParserNodeType.NULL_EXPRESSION, token.getRange());
        this.token = token;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(token);
    }
}
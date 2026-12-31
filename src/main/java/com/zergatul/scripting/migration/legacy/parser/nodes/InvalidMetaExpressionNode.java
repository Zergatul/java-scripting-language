package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.migration.legacy.lexer.Token;

import java.util.List;

public class InvalidMetaExpressionNode extends ExpressionNode {

    public final Token token;

    public InvalidMetaExpressionNode(Token token) {
        super(ParserNodeType.META_INVALID_EXPRESSION, token.getRange());
        this.token = token;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(token);
    }
}
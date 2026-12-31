package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.migration.legacy.lexer.Token;

import java.util.List;

public class BooleanLiteralExpressionNode extends ExpressionNode {

    public final Token token;
    public final boolean value;

    public BooleanLiteralExpressionNode(Token token, boolean value) {
        super(ParserNodeType.BOOLEAN_LITERAL, token.getRange());
        this.token = token;
        this.value = value;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(token);
    }
}
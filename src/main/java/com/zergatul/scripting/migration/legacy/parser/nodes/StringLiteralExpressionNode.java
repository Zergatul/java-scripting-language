package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.migration.legacy.lexer.ValueToken;

import java.util.List;

public class StringLiteralExpressionNode extends ExpressionNode {

    public final ValueToken token;
    public final String value;

    public StringLiteralExpressionNode(ValueToken token) {
        super(ParserNodeType.STRING_LITERAL, token.getRange());
        this.token = token;
        this.value = token.value;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(token);
    }
}
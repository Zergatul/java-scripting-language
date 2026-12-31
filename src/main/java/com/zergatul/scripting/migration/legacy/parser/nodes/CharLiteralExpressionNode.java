package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.migration.legacy.lexer.ValueToken;

import java.util.List;

public class CharLiteralExpressionNode extends ExpressionNode {

    public final ValueToken token;
    public final char value;

    public CharLiteralExpressionNode(ValueToken token) {
        super(ParserNodeType.CHAR_LITERAL, token.getRange());
        this.token = token;
        this.value = token.value.charAt(0);
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(token);
    }
}
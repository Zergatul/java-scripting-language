package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.migration.legacy.lexer.Token;
import com.zergatul.scripting.migration.legacy.parser.UnaryOperator;

import java.util.List;

public class UnaryOperatorNode extends ParserNode {

    public final Token token;
    public final UnaryOperator operator;

    public UnaryOperatorNode(Token token, UnaryOperator operator) {
        super(ParserNodeType.UNARY_OPERATOR, token.getRange());
        this.token = token;
        this.operator = operator;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(token);
    }
}
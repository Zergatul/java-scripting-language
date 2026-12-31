package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.migration.legacy.lexer.Token;
import com.zergatul.scripting.migration.legacy.parser.BinaryOperator;

import java.util.List;

public class BinaryOperatorNode extends ParserNode {

    public final Token token;
    public final BinaryOperator operator;

    public BinaryOperatorNode(Token token, BinaryOperator operator) {
        super(ParserNodeType.BINARY_OPERATOR, token.getRange());
        this.token = token;
        this.operator = operator;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(token);
    }
}
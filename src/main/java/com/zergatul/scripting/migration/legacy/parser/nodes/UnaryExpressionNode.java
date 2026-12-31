package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;

import java.util.List;

public class UnaryExpressionNode extends ExpressionNode {

    public final UnaryOperatorNode operator;
    public final ExpressionNode operand;

    public UnaryExpressionNode(UnaryOperatorNode operator, ExpressionNode operand) {
        super(ParserNodeType.UNARY_EXPRESSION, TextRange.combine(operator, operand));
        this.operator = operator;
        this.operand = operand;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(operator, operand);
    }
}
package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;

import java.util.List;

public class BinaryExpressionNode extends ExpressionNode {

    public final ExpressionNode left;
    public final BinaryOperatorNode operator;
    public final ExpressionNode right;

    public BinaryExpressionNode(ExpressionNode left, BinaryOperatorNode operator, ExpressionNode right) {
        this(left, operator, right, TextRange.combine(left, right));
    }

    public BinaryExpressionNode(ExpressionNode left, BinaryOperatorNode operator, ExpressionNode right, TextRange range) {
        super(ParserNodeType.BINARY_EXPRESSION, range);
        this.left = left;
        this.operator = operator;
        this.right = right;
    }

    @Override
    public boolean isOpen() {
        return right.isOpen();
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(left, operator, right);
    }
}
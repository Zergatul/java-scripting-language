package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;

import java.util.List;

public class ConstantPatternNode extends PatternNode {

    public final ExpressionNode expression;

    public ConstantPatternNode(ExpressionNode expression) {
        super(ParserNodeType.CONSTANT_PATTERN, expression.getRange());
        this.expression = expression;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(expression);
    }
}
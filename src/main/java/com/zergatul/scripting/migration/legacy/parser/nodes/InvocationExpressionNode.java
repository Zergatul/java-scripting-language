package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;

import java.util.List;

public class InvocationExpressionNode extends ExpressionNode {

    public final ExpressionNode callee;
    public final ArgumentsListNode arguments;

    public InvocationExpressionNode(ExpressionNode callee, ArgumentsListNode arguments) {
        this(callee, arguments, TextRange.combine(callee, arguments));
    }

    public InvocationExpressionNode(ExpressionNode callee, ArgumentsListNode arguments, TextRange range) {
        super(ParserNodeType.INVOCATION_EXPRESSION, range);
        this.callee = callee;
        this.arguments = arguments;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(callee, arguments);
    }
}
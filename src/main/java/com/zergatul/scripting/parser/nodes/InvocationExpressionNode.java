package com.zergatul.scripting.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.parser.ParserTreeVisitor;

import org.jspecify.annotations.Nullable;

import java.util.List;

public class InvocationExpressionNode extends ExpressionNode {

    public final ExpressionNode callee;
    public final @Nullable TypeArgumentListNode typeArguments;
    public final ArgumentsListNode arguments;

    public InvocationExpressionNode(ExpressionNode callee, ArgumentsListNode arguments) {
        this(callee, arguments, TextRange.combine(callee, arguments));
    }

    public InvocationExpressionNode(ExpressionNode callee, ArgumentsListNode arguments, TextRange range) {
        this(callee, null, arguments, range);
    }

    public InvocationExpressionNode(ExpressionNode callee, @Nullable TypeArgumentListNode typeArguments, ArgumentsListNode arguments, TextRange range) {
        super(ParserNodeType.INVOCATION_EXPRESSION, range);
        this.typeArguments = typeArguments;
        this.callee = callee;
        this.arguments = arguments;
    }

    @Override
    public void accept(ParserTreeVisitor visitor) {
        visitor.explicitVisit(this);
    }

    @Override
    public void acceptChildren(ParserTreeVisitor visitor) {
        callee.accept(visitor);
        if (typeArguments != null) {
            typeArguments.accept(visitor);
        }
        arguments.accept(visitor);
    }

    @Override
    public List<Locatable> getChildNodes() {
        return typeArguments == null ? List.of(callee, arguments) : List.of(callee, typeArguments, arguments);
    }
}
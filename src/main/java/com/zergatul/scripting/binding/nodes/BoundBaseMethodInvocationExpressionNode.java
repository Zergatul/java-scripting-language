package com.zergatul.scripting.binding.nodes;

import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.binding.BinderTreeVisitor;
import com.zergatul.scripting.compiler.RefHolder;
import com.zergatul.scripting.parser.nodes.BaseExpressionNode;
import com.zergatul.scripting.parser.nodes.InvocationExpressionNode;
import com.zergatul.scripting.parser.nodes.MemberAccessExpressionNode;

import org.jspecify.annotations.Nullable;

import java.util.List;

public class BoundBaseMethodInvocationExpressionNode extends BoundExpressionNode {

    public final InvocationExpressionNode syntaxNode;
    public final BoundMethodNode method;
    public final BoundCallTarget target;
    public final @Nullable BoundTypeArgumentListNode typeArguments;
    public final BoundArgumentsListNode arguments;
    public final List<RefHolder> refVariables;

    public BoundBaseMethodInvocationExpressionNode(
            InvocationExpressionNode node,
            BoundMethodNode method,
            BoundCallTarget target,
            BoundArgumentsListNode arguments,
            List<RefHolder> refVariables
    ) {
        this(node, method, target, arguments, refVariables, node.getRange());
    }

    public BoundBaseMethodInvocationExpressionNode(
            InvocationExpressionNode node,
            BoundMethodNode method,
            BoundCallTarget target,
            BoundArgumentsListNode arguments,
            List<RefHolder> refVariables,
            TextRange range
    ) {
        this(node, method, target, null, arguments, refVariables, range);
    }

    public BoundBaseMethodInvocationExpressionNode(
            InvocationExpressionNode node,
            BoundMethodNode method,
            BoundCallTarget target,
            @Nullable BoundTypeArgumentListNode typeArguments,
            BoundArgumentsListNode arguments,
            List<RefHolder> refVariables,
            TextRange range
    ) {
        super(BoundNodeType.BASE_METHOD_INVOCATION_EXPRESSION, method.method.getReturn(), range);
        this.syntaxNode = node;
        this.method = method;
        this.target = target;
        this.typeArguments = typeArguments;
        this.arguments = arguments;
        this.refVariables = refVariables;
    }

    @Override
    public void accept(BinderTreeVisitor visitor) {
        visitor.explicitVisit(this);
    }

    @Override
    public void acceptChildren(BinderTreeVisitor visitor) {
        method.accept(visitor);
        if (typeArguments != null) {
            typeArguments.accept(visitor);
        }
        arguments.accept(visitor);
    }

    @Override
    public List<BoundNode> getChildren() {
        return typeArguments == null ? List.of(method, arguments) : List.of(method, typeArguments, arguments);
    }

    public BaseExpressionNode getBaseExpressionSyntaxNode() {
        return (BaseExpressionNode) ((MemberAccessExpressionNode) syntaxNode.callee).callee;
    }
}
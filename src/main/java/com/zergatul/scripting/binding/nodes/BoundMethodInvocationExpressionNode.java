package com.zergatul.scripting.binding.nodes;

import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.binding.BinderTreeVisitor;
import com.zergatul.scripting.compiler.RefHolder;
import com.zergatul.scripting.lexer.Token;
import com.zergatul.scripting.parser.SyntaxFactory;
import com.zergatul.scripting.parser.nodes.InvocationExpressionNode;
import com.zergatul.scripting.parser.nodes.MemberAccessExpressionNode;

import org.jspecify.annotations.Nullable;

import java.util.List;

public class BoundMethodInvocationExpressionNode extends BoundExpressionNode {

    public final InvocationExpressionNode syntaxNode;
    public final BoundExpressionNode objectReference;
    public final BoundMethodNode method;
    public final @Nullable BoundTypeArgumentListNode typeArguments;
    public final BoundArgumentsListNode arguments;
    public final List<RefHolder> refVariables;
    public final BoundCallTarget target;

    public BoundMethodInvocationExpressionNode(
            BoundExpressionNode objectReference,
            BoundMethodNode method,
            BoundArgumentsListNode arguments,
            List<RefHolder> refVariables,
            BoundCallTarget target
    ) {
        this(SyntaxFactory.missingInvocationExpression(), objectReference, method, arguments, refVariables, target, TextRange.MISSING);
    }

    public BoundMethodInvocationExpressionNode(
            InvocationExpressionNode node,
            BoundExpressionNode objectReference,
            BoundMethodNode method,
            BoundArgumentsListNode arguments,
            List<RefHolder> refVariables,
            BoundCallTarget target
    ) {
        this(node, objectReference, method, arguments, refVariables, target, node.getRange());
    }

    public BoundMethodInvocationExpressionNode(
            InvocationExpressionNode node,
            BoundExpressionNode objectReference,
            BoundMethodNode method,
            BoundArgumentsListNode arguments,
            List<RefHolder> refVariables,
            BoundCallTarget target,
            TextRange range
    ) {
        this(node, objectReference, method, null, arguments, refVariables, target, range);
    }

    public BoundMethodInvocationExpressionNode(
            InvocationExpressionNode node,
            BoundExpressionNode objectReference,
            BoundMethodNode method,
            @Nullable BoundTypeArgumentListNode typeArguments,
            BoundArgumentsListNode arguments,
            List<RefHolder> refVariables,
            BoundCallTarget target,
            TextRange range
    ) {
        super(BoundNodeType.METHOD_INVOCATION_EXPRESSION, method.method.getReturn(), range);
        this.syntaxNode = node;
        this.objectReference = objectReference;
        this.method = method;
        this.typeArguments = typeArguments;
        this.arguments = arguments;
        this.refVariables = refVariables;
        this.target = target;
    }

    public Token getDotToken() {
        return ((MemberAccessExpressionNode) syntaxNode.callee).operator;
    }

    @Override
    public void accept(BinderTreeVisitor visitor) {
        visitor.explicitVisit(this);
    }

    @Override
    public void acceptChildren(BinderTreeVisitor visitor) {
        objectReference.accept(visitor);
        method.accept(visitor);
        if (typeArguments != null) {
            typeArguments.accept(visitor);
        }
        arguments.accept(visitor);
    }

    @Override
    public List<BoundNode> getChildren() {
        return typeArguments == null ? List.of(objectReference, method, arguments) : List.of(objectReference, method, typeArguments, arguments);
    }
}
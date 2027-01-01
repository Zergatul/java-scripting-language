package com.zergatul.scripting.binding.nodes;

import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.binding.BinderTreeVisitor;
import com.zergatul.scripting.parser.nodes.FunctionNode;
import com.zergatul.scripting.symbols.LiftedVariable;

import java.util.List;

public class BoundFunctionDeclarationNode extends BoundCompilationUnitMemberNode {

    public final FunctionNode syntaxNode;
    public final BoundTypeNode returnType;
    public final BoundNameExpressionNode name;
    public final BoundParameterListNode parameters;
    public final BoundStatementNode body;
    public final List<LiftedVariable> lifted;

    public BoundFunctionDeclarationNode(
            FunctionNode node,
            BoundTypeNode returnType,
            BoundNameExpressionNode name,
            BoundParameterListNode parameters,
            BoundStatementNode body,
            List<LiftedVariable> lifted
    ) {
        this(node, returnType, name, parameters, body, lifted, node.getRange());
    }

    public BoundFunctionDeclarationNode(
            FunctionNode node,
            BoundTypeNode returnType,
            BoundNameExpressionNode name,
            BoundParameterListNode parameters,
            BoundStatementNode body,
            List<LiftedVariable> lifted,
            TextRange range
    ) {
        super(BoundNodeType.FUNCTION_DECLARATION, range);
        this.syntaxNode = node;
        this.returnType = returnType;
        this.name = name;
        this.parameters = parameters;
        this.body = body;
        this.lifted = lifted;
    }

    public boolean isAsync() {
        return syntaxNode.modifiers.isAsync();
    }

    @Override
    public void accept(BinderTreeVisitor visitor) {
        visitor.explicitVisit(this);
    }

    @Override
    public void acceptChildren(BinderTreeVisitor visitor) {
        name.accept(visitor);
        parameters.accept(visitor);
        returnType.accept(visitor);
        body.accept(visitor);
    }

    @Override
    public boolean isOpen() {
        boolean incompleteReturnType = returnType.isMissing() && !(returnType instanceof BoundVoidTypeNode);
        return syntaxNode.parameters.isOpen() || incompleteReturnType || body.isOpen();
    }

    @Override
    public List<BoundNode> getChildren() {
        return List.of(name, parameters, returnType, body);
    }
}
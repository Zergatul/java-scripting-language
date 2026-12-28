package com.zergatul.scripting.binding.nodes;

import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.binding.BinderTreeVisitor;
import com.zergatul.scripting.parser.nodes.ParameterNode;
import com.zergatul.scripting.type.SType;
import org.jspecify.annotations.Nullable;

import java.util.List;

public class BoundParameterNode extends BoundNode {

    public final @Nullable ParameterNode syntaxNode;
    private final BoundNameExpressionNode name;
    private final @Nullable BoundTypeNode typeNode;
    private final SType type;

    public BoundParameterNode(ParameterNode syntaxNode, BoundNameExpressionNode name, BoundTypeNode typeNode) {
        super(BoundNodeType.PARAMETER, syntaxNode.getRange());
        this.syntaxNode = syntaxNode;
        this.name = name;
        this.typeNode = typeNode;
        this.type = typeNode.type;
    }

    public BoundParameterNode(BoundNameExpressionNode name, SType type) {
        this(name, type, TextRange.MISSING);
    }

    public BoundParameterNode(BoundNameExpressionNode name, SType type, TextRange range) {
        super(BoundNodeType.PARAMETER, range);
        this.syntaxNode = null;
        this.name = name;
        this.typeNode = null;
        this.type = type;
    }

    @Override
    public void accept(BinderTreeVisitor visitor) {
        visitor.explicitVisit(this);
    }

    @Override
    public void acceptChildren(BinderTreeVisitor visitor) {
        name.accept(visitor);
        if (typeNode != null) {
            typeNode.accept(visitor);
        }
    }

    public BoundNameExpressionNode getName() {
        return name;
    }

    @Nullable
    public BoundTypeNode getTypeNode() {
        return typeNode;
    }

    public SType getType() {
        return type;
    }

    @Override
    public List<BoundNode> getChildren() {
        return typeNode == null ? List.of(name) : List.of(name, typeNode);
    }
}
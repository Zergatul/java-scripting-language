package com.zergatul.scripting.binding.nodes;

import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.binding.BinderTreeVisitor;
import com.zergatul.scripting.parser.SyntaxFactory;
import com.zergatul.scripting.parser.nodes.MemberAccessExpressionNode;
import com.zergatul.scripting.type.PropertyReference;
import com.zergatul.scripting.type.SType;

import java.util.List;

public class BoundPropertyAccessExpressionNode extends BoundExpressionNode {

    public final MemberAccessExpressionNode syntaxNode;
    public final BoundExpressionNode callee;
    public final BoundPropertyNode property;
    public final BoundPropertyTarget target;

    public BoundPropertyAccessExpressionNode(BoundExpressionNode callee, PropertyReference property, BoundPropertyTarget target) {
        this(SyntaxFactory.missingMemberAccessExpression(), callee, new BoundPropertyNode(property), target, TextRange.MISSING);
    }

    public BoundPropertyAccessExpressionNode(
            MemberAccessExpressionNode node,
            BoundExpressionNode callee,
            BoundPropertyNode property,
            BoundPropertyTarget target
    ) {
        this(node, callee, property, target, node.getRange());
    }

    public BoundPropertyAccessExpressionNode(
            MemberAccessExpressionNode node,
            BoundExpressionNode callee,
            BoundPropertyNode property,
            BoundPropertyTarget target,
            TextRange range
    ) {
        super(BoundNodeType.PROPERTY_ACCESS_EXPRESSION, property.property.getType(), range);
        this.syntaxNode = node;
        this.callee = callee;
        this.property = property;
        this.target = target;
    }

    @Override
    public boolean canGet() {
        return property.property.canLoad();
    }

    @Override
    public SType getWriteType() {
        return property.property.getWriteType();
    }

    @Override
    public boolean canSet() {
        return property.property.canStore();
    }

    @Override
    public void accept(BinderTreeVisitor visitor) {
        visitor.explicitVisit(this);
    }

    @Override
    public void acceptChildren(BinderTreeVisitor visitor) {
        callee.accept(visitor);
    }

    @Override
    public List<BoundNode> getChildren() {
        return List.of(callee, property);
    }
}
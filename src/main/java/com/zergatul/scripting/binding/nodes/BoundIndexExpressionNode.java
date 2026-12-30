package com.zergatul.scripting.binding.nodes;

import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.binding.BinderTreeVisitor;
import com.zergatul.scripting.parser.SyntaxFactory;
import com.zergatul.scripting.parser.nodes.IndexExpressionNode;
import com.zergatul.scripting.type.SType;
import com.zergatul.scripting.type.operation.IndexOperation;

import java.util.List;

public class BoundIndexExpressionNode extends BoundExpressionNode {

    public final IndexExpressionNode syntaxNode;
    public final BoundExpressionNode callee;
    public final BoundExpressionNode index;
    public final IndexOperation operation;

    public BoundIndexExpressionNode(BoundExpressionNode callee, BoundExpressionNode index, IndexOperation operation) {
        this(SyntaxFactory.missingIndexExpression(), callee, index, operation, TextRange.MISSING);
    }

    public BoundIndexExpressionNode(IndexExpressionNode node, BoundExpressionNode callee, BoundExpressionNode index, IndexOperation operation) {
        this(node, callee, index, operation, node.getRange());
    }

    public BoundIndexExpressionNode(IndexExpressionNode node, BoundExpressionNode callee, BoundExpressionNode index, IndexOperation operation, TextRange range) {
        super(BoundNodeType.INDEX_EXPRESSION, operation.returnType, range);
        this.syntaxNode = node;
        this.callee = callee;
        this.index = index;
        this.operation = operation;
    }

    @Override
    public void accept(BinderTreeVisitor visitor) {
        visitor.explicitVisit(this);
    }

    @Override
    public void acceptChildren(BinderTreeVisitor visitor) {
        callee.accept(visitor);
        index.accept(visitor);
    }

    @Override
    public SType getWriteType() {
        return operation.writeType;
    }

    @Override
    public boolean canSet() {
        return operation.canSet();
    }

    @Override
    public List<BoundNode> getChildren() {
        return List.of(callee, index);
    }
}
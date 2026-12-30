package com.zergatul.scripting.binding.nodes;

import com.zergatul.scripting.InternalException;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.binding.BinderTreeVisitor;
import com.zergatul.scripting.parser.SyntaxFactory;
import com.zergatul.scripting.parser.nodes.AssignmentStatementNode;
import com.zergatul.scripting.type.SNull;
import com.zergatul.scripting.type.operation.NoOpCastOperation;

import java.util.List;
import java.util.function.UnaryOperator;

public class BoundAssignmentStatementNode extends BoundStatementNode {

    public final AssignmentStatementNode syntaxNode;
    public final BoundExpressionNode left;
    public final BoundAssignmentOperatorNode operator;
    public final BoundExpressionNode right;

    public BoundAssignmentStatementNode(BoundExpressionNode left, BoundAssignmentOperatorNode operator, BoundExpressionNode right) {
        this(SyntaxFactory.missingAssignmentStatement(), left, operator, right, TextRange.MISSING);
    }

    public BoundAssignmentStatementNode(AssignmentStatementNode node, BoundExpressionNode left, BoundAssignmentOperatorNode operator, BoundExpressionNode right) {
        this(node, left, operator, right, node.getRange());
    }

    public BoundAssignmentStatementNode(AssignmentStatementNode node, BoundExpressionNode left, BoundAssignmentOperatorNode operator, BoundExpressionNode right, TextRange range) {
        super(BoundNodeType.ASSIGNMENT_STATEMENT, range);
        this.syntaxNode = node;
        this.left = left;
        this.operator = operator;
        this.right = right;
    }

    // Evaluate the location before a suspension or a conditional store.
    // Save only the receiver and index, never the value being assigned.
    public static BoundExpressionNode captureTarget(BoundExpressionNode left, UnaryOperator<BoundExpressionNode> save) {
        return switch (left) {
            case BoundNameExpressionNode name -> name;
            case BoundPropertyAccessExpressionNode access -> access.callee instanceof BoundStaticReferenceExpression ?
                    access : new BoundPropertyAccessExpressionNode(
                            access.syntaxNode, save.apply(access.callee), access.property, access.target);
            case BoundIndexExpressionNode index -> {
                BoundExpressionNode key = index.index;
                // The null type has no JVM storage. A null-valued expression
                // can still have side effects, so save it with the indexer's type.
                if (key.type == SNull.instance) {
                    key = new BoundImplicitCastExpressionNode(
                            key, new NoOpCastOperation(key.type, index.operation.indexType), key.getRange());
                }
                yield new BoundIndexExpressionNode(
                        index.syntaxNode, save.apply(index.callee), save.apply(key), index.operation);
            }
            default -> throw new InternalException();
        };
    }

    @Override
    public void accept(BinderTreeVisitor visitor) {
        visitor.explicitVisit(this);
    }

    @Override
    public void acceptChildren(BinderTreeVisitor visitor) {
        left.accept(visitor);
        operator.accept(visitor);
        right.accept(visitor);
    }

    @Override
    public boolean isOpen() {
        return syntaxNode.semicolon == null || syntaxNode.semicolon.isMissing();
    }

    @Override
    public List<BoundNode> getChildren() {
        return List.of(left, operator, right);
    }
}
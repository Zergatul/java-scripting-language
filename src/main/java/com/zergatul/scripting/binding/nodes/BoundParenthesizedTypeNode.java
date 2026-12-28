package com.zergatul.scripting.binding.nodes;

import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.binding.BinderTreeVisitor;
import com.zergatul.scripting.parser.nodes.ParenthesizedTypeNode;

import java.util.List;

public class BoundParenthesizedTypeNode extends BoundTypeNode {

    public final ParenthesizedTypeNode syntaxNode;
    public final BoundTypeNode inner;

    public BoundParenthesizedTypeNode(ParenthesizedTypeNode node, BoundTypeNode inner) {
        this(node, inner, node.getRange());
    }

    public BoundParenthesizedTypeNode(ParenthesizedTypeNode node, BoundTypeNode inner, TextRange range) {
        super(BoundNodeType.PARENTHESIZED_TYPE, inner.type, range);
        this.syntaxNode = node;
        this.inner = inner;
    }

    @Override
    public void accept(BinderTreeVisitor visitor) {
        visitor.explicitVisit(this);
    }

    @Override
    public void acceptChildren(BinderTreeVisitor visitor) {
        inner.accept(visitor);
    }

    @Override
    public List<BoundNode> getChildren() {
        return List.of(inner);
    }
}
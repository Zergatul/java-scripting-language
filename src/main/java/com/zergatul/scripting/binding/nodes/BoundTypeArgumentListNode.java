package com.zergatul.scripting.binding.nodes;

import com.zergatul.scripting.binding.BinderTreeVisitor;
import com.zergatul.scripting.parser.nodes.TypeArgumentListNode;

import java.util.List;

public class BoundTypeArgumentListNode extends BoundNode {

    public final TypeArgumentListNode syntaxNode;
    public final List<BoundTypeNode> arguments;

    public BoundTypeArgumentListNode(TypeArgumentListNode node, List<BoundTypeNode> arguments) {
        super(BoundNodeType.TYPE_ARGUMENT_LIST, node.getRange());
        this.syntaxNode = node;
        this.arguments = arguments;
    }

    @Override
    public void accept(BinderTreeVisitor visitor) {
        visitor.explicitVisit(this);
    }

    @Override
    public void acceptChildren(BinderTreeVisitor visitor) {
        arguments.forEach(argument -> argument.accept(visitor));
    }

    @Override
    public List<BoundNode> getChildren() {
        return List.copyOf(arguments);
    }
}
package com.zergatul.scripting.binding.nodes;

import com.zergatul.scripting.binding.BinderTreeVisitor;
import com.zergatul.scripting.parser.nodes.ParameterizedTypeNode;
import com.zergatul.scripting.type.SType;

import java.util.ArrayList;
import java.util.List;

public class BoundParameterizedTypeNode extends BoundTypeNode {

    public final ParameterizedTypeNode syntaxNode;
    public final BoundTypeNode base;
    public final List<BoundTypeNode> arguments;

    public BoundParameterizedTypeNode(ParameterizedTypeNode node, BoundTypeNode base, List<BoundTypeNode> arguments, SType type) {
        super(BoundNodeType.PARAMETERIZED_TYPE, type, node.getRange());
        this.syntaxNode = node;
        this.base = base;
        this.arguments = arguments;
    }

    @Override
    public void accept(BinderTreeVisitor visitor) {
        visitor.explicitVisit(this);
    }

    @Override
    public void acceptChildren(BinderTreeVisitor visitor) {
        base.accept(visitor);
        arguments.forEach(argument -> argument.accept(visitor));
    }

    @Override
    public List<BoundNode> getChildren() {
        List<BoundNode> nodes = new ArrayList<>();
        nodes.add(base);
        nodes.addAll(arguments);
        return nodes;
    }
}
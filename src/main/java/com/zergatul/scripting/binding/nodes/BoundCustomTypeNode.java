package com.zergatul.scripting.binding.nodes;

import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.binding.BinderTreeVisitor;
import com.zergatul.scripting.parser.nodes.CustomTypeNode;
import com.zergatul.scripting.parser.nodes.ImportNode;
import com.zergatul.scripting.type.SType;
import org.jspecify.annotations.Nullable;

import java.util.List;

public class BoundCustomTypeNode extends BoundTypeNode {

    public final CustomTypeNode syntaxNode;
    public final @Nullable ImportNode sourceImport;

    public BoundCustomTypeNode(CustomTypeNode node, SType type) {
        this(node, type, node.getRange(), null);
    }

    public BoundCustomTypeNode(CustomTypeNode node, SType type, TextRange range) {
        this(node, type, range, null);
    }

    public BoundCustomTypeNode(CustomTypeNode node, SType type, ImportNode sourceImport) {
        this(node, type, node.getRange(), sourceImport);
    }

    private BoundCustomTypeNode(CustomTypeNode node, SType type, TextRange range, @Nullable ImportNode sourceImport) {
        super(BoundNodeType.CUSTOM_TYPE, type, range);
        this.sourceImport = sourceImport;
        this.syntaxNode = node;
    }

    @Override
    public void accept(BinderTreeVisitor visitor) {
        visitor.explicitVisit(this);
    }

    @Override
    public void acceptChildren(BinderTreeVisitor visitor) {}

    @Override
    public List<BoundNode> getChildren() {
        return List.of();
    }
}
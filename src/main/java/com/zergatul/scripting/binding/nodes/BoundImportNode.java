package com.zergatul.scripting.binding.nodes;

import com.zergatul.scripting.binding.BinderTreeVisitor;
import com.zergatul.scripting.parser.nodes.ImportNode;
import com.zergatul.scripting.type.SClassType;
import org.jspecify.annotations.Nullable;

import java.util.List;

public class BoundImportNode extends BoundCompilationUnitMemberNode {

    public final ImportNode syntaxNode;
    public final @Nullable SClassType importedType;

    public BoundImportNode(ImportNode node, @Nullable SClassType importedType) {
        super(BoundNodeType.IMPORT, node.getRange());
        this.syntaxNode = node;
        this.importedType = importedType;
    }

    @Override
    public boolean isOpen() {
        return syntaxNode.semicolon.isMissing();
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
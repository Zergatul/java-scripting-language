package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;

import java.util.List;

public class StaticReferenceNode extends ExpressionNode {

    public final TypeNode typeNode;

    public StaticReferenceNode(TypeNode typeNode, TextRange range) {
        super(ParserNodeType.STATIC_REFERENCE, range);
        this.typeNode = typeNode;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(typeNode);
    }
}
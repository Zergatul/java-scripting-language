package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;

import java.util.List;

public class TypePatternNode extends PatternNode {

    public final TypeNode typeNode;

    public TypePatternNode(TypeNode typeNode) {
        super(ParserNodeType.TYPE_PATTERN, typeNode.getRange());
        this.typeNode = typeNode;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(typeNode);
    }
}
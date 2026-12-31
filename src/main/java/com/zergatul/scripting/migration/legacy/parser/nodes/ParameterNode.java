package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;

import java.util.List;

public class ParameterNode extends ParserNode {

    private final TypeNode type;
    private final NameExpressionNode name;

    public ParameterNode(TypeNode type, NameExpressionNode name) {
        super(ParserNodeType.PARAMETER, TextRange.combine(type, name));
        this.type = type;
        this.name = name;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(type, name);
    }

    public TypeNode getType() {
        return type;
    }

    public NameExpressionNode getName() {
        return name;
    }
}
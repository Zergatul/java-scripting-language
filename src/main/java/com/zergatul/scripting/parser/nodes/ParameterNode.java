package com.zergatul.scripting.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.lexer.Token;
import com.zergatul.scripting.parser.ParserTreeVisitor;

import java.util.List;

public class ParameterNode extends ParserNode {

    private final NameExpressionNode name;
    public final Token colon;
    private final TypeNode type;

    public ParameterNode(
            NameExpressionNode name,
            Token colon,
            TypeNode type
    ) {
        super(ParserNodeType.PARAMETER, TextRange.combine(name, type));
        this.name = name;
        this.colon = colon;
        this.type = type;
    }

    @Override
    public void accept(ParserTreeVisitor visitor) {
        visitor.explicitVisit(this);
    }

    @Override
    public void acceptChildren(ParserTreeVisitor visitor) {
        name.accept(visitor);
        type.accept(visitor);
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(name, colon, type);
    }

    public TypeNode getType() {
        return type;
    }

    public NameExpressionNode getName() {
        return name;
    }
}
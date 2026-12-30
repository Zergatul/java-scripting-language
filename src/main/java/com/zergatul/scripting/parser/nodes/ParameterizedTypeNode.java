package com.zergatul.scripting.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.lexer.Token;
import com.zergatul.scripting.parser.ParserTreeVisitor;

import java.util.ArrayList;
import java.util.List;

public class ParameterizedTypeNode extends TypeNode {

    public final TypeNode base;
    public final Token open;
    public final SeparatedList<TypeNode> arguments;
    public final Token close;

    public ParameterizedTypeNode(TypeNode base, Token open, SeparatedList<TypeNode> arguments, Token close) {
        super(ParserNodeType.PARAMETERIZED_TYPE, TextRange.combine(base, close));
        this.base = base;
        this.open = open;
        this.arguments = arguments;
        this.close = close;
    }

    public boolean isDiamond() {
        return arguments.size() == 0;
    }

    @Override
    public void accept(ParserTreeVisitor visitor) {
        visitor.explicitVisit(this);
    }

    @Override
    public void acceptChildren(ParserTreeVisitor visitor) {
        base.accept(visitor);
        arguments.getNodes().forEach(argument -> argument.accept(visitor));
    }

    @Override
    public List<Locatable> getChildNodes() {
        List<Locatable> nodes = new ArrayList<>();
        nodes.add(base);
        nodes.add(open);
        nodes.addAll(arguments.getChildNodes());
        nodes.add(close);
        return nodes;
    }
}
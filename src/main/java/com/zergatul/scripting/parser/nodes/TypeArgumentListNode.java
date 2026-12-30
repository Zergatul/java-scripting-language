package com.zergatul.scripting.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.lexer.Token;
import com.zergatul.scripting.parser.ParserTreeVisitor;

import java.util.ArrayList;
import java.util.List;

public class TypeArgumentListNode extends ParserNode {

    public final Token open;
    public final SeparatedList<TypeNode> arguments;
    public final Token close;

    public TypeArgumentListNode(
            Token open,
            SeparatedList<TypeNode> arguments,
            Token close
    ) {
        super(ParserNodeType.TYPE_ARGUMENT_LIST, TextRange.combine(open, close));
        this.open = open;
        this.arguments = arguments;
        this.close = close;
    }

    @Override
    public void accept(ParserTreeVisitor visitor) {
        visitor.explicitVisit(this);
    }

    @Override
    public void acceptChildren(ParserTreeVisitor visitor) {
        for (TypeNode argument : arguments.getNodes()) {
            argument.accept(visitor);
        }
    }

    @Override
    public List<Locatable> getChildNodes() {
        List<Locatable> nodes = new ArrayList<>();
        nodes.add(open);
        nodes.addAll(arguments.getChildNodes());
        nodes.add(close);
        return nodes;
    }
}
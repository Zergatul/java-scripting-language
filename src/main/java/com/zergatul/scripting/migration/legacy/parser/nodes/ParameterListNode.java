package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.migration.legacy.lexer.Token;

import java.util.ArrayList;
import java.util.List;

public class ParameterListNode extends ParserNode {

    public final Token openParen;
    public final SeparatedList<ParameterNode> parameters;
    public final Token closeParen;

    public ParameterListNode(Token openParen, SeparatedList<ParameterNode> parameters, Token closeParen) {
        super(ParserNodeType.PARAMETER_LIST, TextRange.combine(openParen, closeParen));
        this.openParen = openParen;
        this.parameters = parameters;
        this.closeParen = closeParen;
    }

    @Override
    public List<Locatable> getChildNodes() {
        List<Locatable> nodes = new ArrayList<>();
        nodes.add(openParen);
        nodes.addAll(parameters.getChildNodes());
        nodes.add(closeParen);
        return nodes;
    }

    @Override
    public boolean isOpen() {
        return openParen.isMissing() || closeParen.isMissing();
    }
}
package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.migration.legacy.lexer.Token;

import java.util.ArrayList;
import java.util.List;

public class ArgumentsListNode extends ParserNode {

    public final Token openParen;
    public final SeparatedList<ExpressionNode> arguments;
    public final Token closeParen;

    public ArgumentsListNode(
            Token openParen,
            SeparatedList<ExpressionNode> arguments,
            Token closeParen
    ) {
        super(ParserNodeType.ARGUMENTS_LIST, TextRange.combine(openParen, closeParen));
        this.openParen = openParen;
        this.arguments = arguments;
        this.closeParen = closeParen;
    }

    @Override
    public List<Locatable> getChildNodes() {
        List<Locatable> nodes = new ArrayList<>();
        nodes.add(openParen);
        nodes.addAll(arguments.getChildNodes());
        nodes.add(closeParen);
        return nodes;
    }
}
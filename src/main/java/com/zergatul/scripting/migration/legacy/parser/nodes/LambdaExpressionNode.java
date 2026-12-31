package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.migration.legacy.lexer.Token;

import java.util.ArrayList;
import java.util.List;

public class LambdaExpressionNode extends ExpressionNode {

    public final Token openParen;
    public final SeparatedList<NameExpressionNode> parameters;
    public final Token closeParen;
    public final Token arrow;
    public final StatementNode body;

    public LambdaExpressionNode(
            Token openParen,
            SeparatedList<NameExpressionNode> parameters,
            Token closeParen,
            Token arrow,
            StatementNode body
    ) {
        super(ParserNodeType.LAMBDA_EXPRESSION, TextRange.combine(openParen, body));
        this.openParen = openParen;
        this.parameters = parameters;
        this.closeParen = closeParen;
        this.arrow = arrow;
        this.body = body;
    }

    @Override
    public List<Locatable> getChildNodes() {
        List<Locatable> nodes = new ArrayList<>();
        nodes.add(openParen);
        nodes.addAll(parameters.getChildNodes());
        nodes.add(closeParen);
        nodes.add(arrow);
        nodes.add(body);
        return nodes;
    }

    @Override
    public boolean isOpen() {
        return body.isOpen();
    }
}
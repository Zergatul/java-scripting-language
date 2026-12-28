package com.zergatul.scripting.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.lexer.Token;
import com.zergatul.scripting.parser.ParserTreeVisitor;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public class ForEachLoopStatementNode extends StatementNode {

    public final Token keyword;
    public final Token openParen;
    public final Token let;
    public final NameExpressionNode name;
    public final @Nullable Token colon;
    public final TypeNode typeNode;
    public final Token in;
    public final ExpressionNode iterable;
    public final Token closeParen;
    public final StatementNode body;

    public ForEachLoopStatementNode(
            Token keyword,
            Token openParen,
            Token let,
            NameExpressionNode name,
            @Nullable Token colon,
            TypeNode typeNode,
            Token in,
            ExpressionNode iterable,
            Token closeParen,
            StatementNode body
    ) {
        super(ParserNodeType.FOREACH_LOOP_STATEMENT, TextRange.combine(keyword, body));
        this.keyword = keyword;
        this.openParen = openParen;
        this.let = let;
        this.name = name;
        this.colon = colon;
        this.typeNode = typeNode;
        this.in = in;
        this.iterable = iterable;
        this.closeParen = closeParen;
        this.body = body;
    }

    @Override
    public void accept(ParserTreeVisitor visitor) {
        visitor.explicitVisit(this);
    }

    @Override
    public void acceptChildren(ParserTreeVisitor visitor) {
        name.accept(visitor);
        typeNode.accept(visitor);
        iterable.accept(visitor);
        body.accept(visitor);
    }

    @Override
    public List<Locatable> getChildNodes() {
        List<Locatable> nodes = new ArrayList<>();
        nodes.add(keyword);
        nodes.add(openParen);
        nodes.add(let);
        nodes.add(name);
        if (colon != null) {
            nodes.add(colon);
            nodes.add(typeNode);
        }
        nodes.add(in);
        nodes.add(iterable);
        nodes.add(closeParen);
        nodes.add(body);
        return nodes;
    }
}
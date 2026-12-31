package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.migration.legacy.lexer.Token;

import java.util.ArrayList;
import java.util.List;

public class ArrayInitializerExpressionNode extends ExpressionNode {

    public final Token keyword;
    public final TypeNode typeNode;
    public final Token openBrace;
    public final SeparatedList<ExpressionNode> list;
    public final Token closeBrace;

    public ArrayInitializerExpressionNode(
            Token keyword,
            TypeNode typeNode,
            Token openBrace,
            SeparatedList<ExpressionNode> list,
            Token closeBrace,
            TextRange range
    ) {
        super(ParserNodeType.ARRAY_INITIALIZER_EXPRESSION, range);
        this.keyword = keyword;
        this.typeNode = typeNode;
        this.openBrace = openBrace;
        this.list = list;
        this.closeBrace = closeBrace;
    }

    @Override
    public List<Locatable> getChildNodes() {
        List<Locatable> nodes = new ArrayList<>();
        nodes.add(keyword);
        nodes.add(typeNode);
        nodes.add(openBrace);
        nodes.addAll(list.getChildNodes());
        nodes.add(closeBrace);
        return nodes;
    }
}
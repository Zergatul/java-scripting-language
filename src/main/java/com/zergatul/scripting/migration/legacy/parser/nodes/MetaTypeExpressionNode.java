package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.migration.legacy.lexer.Token;

import java.util.List;

public class MetaTypeExpressionNode extends ExpressionNode {

    public final Token keyword;
    public final Token openParen;
    public final TypeNode type;
    public final Token closeParen;

    public MetaTypeExpressionNode(Token keyword, Token openParen, TypeNode type, Token closeParen) {
        super(ParserNodeType.META_TYPE_EXPRESSION, TextRange.combine(keyword, closeParen));
        this.keyword = keyword;
        this.openParen = openParen;
        this.type = type;
        this.closeParen = closeParen;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(keyword, openParen, type, closeParen);
    }
}
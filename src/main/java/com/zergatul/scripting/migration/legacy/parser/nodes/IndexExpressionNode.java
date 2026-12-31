package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.migration.legacy.lexer.Token;

import java.util.List;

public class IndexExpressionNode extends ExpressionNode {

    public final ExpressionNode callee;
    public final Token openBracket;
    public final ExpressionNode index;
    public final Token closeBracket;

    public IndexExpressionNode(ExpressionNode callee, Token openBracket, ExpressionNode index, Token closeBracket) {
        super(ParserNodeType.INDEX_EXPRESSION, TextRange.combine(callee, closeBracket));
        this.callee = callee;
        this.openBracket = openBracket;
        this.index = index;
        this.closeBracket = closeBracket;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(callee, openBracket, index, closeBracket);
    }
}
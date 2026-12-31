package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.migration.legacy.lexer.Token;
import com.zergatul.scripting.migration.legacy.lexer.TokenType;

import java.util.List;

public class MemberAccessExpressionNode extends ExpressionNode {

    public final ExpressionNode callee;
    public final Token operator;
    public final NameExpressionNode name;

    public MemberAccessExpressionNode(ExpressionNode callee, Token operator, NameExpressionNode name) {
        super(ParserNodeType.MEMBER_ACCESS_EXPRESSION, TextRange.combine(callee, name));
        this.callee = callee;
        this.operator = operator;
        this.name = name;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(callee, operator, name);
    }

    public boolean isPrivate() {
        return operator.is(TokenType.DOT_HASH);
    }
}
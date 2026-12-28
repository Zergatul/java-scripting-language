package com.zergatul.scripting.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.lexer.Token;
import com.zergatul.scripting.lexer.TokenType;
import com.zergatul.scripting.parser.ParserTreeVisitor;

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
    public void accept(ParserTreeVisitor visitor) {
        visitor.explicitVisit(this);
    }

    @Override
    public void acceptChildren(ParserTreeVisitor visitor) {
        callee.accept(visitor);
        name.accept(visitor);
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(callee, operator, name);
    }

    public boolean isPrivate() {
        return operator.is(TokenType.DOT_HASH) || operator.is(TokenType.COLON_COLON_HASH);
    }

    public boolean isStaticAccess() {
        return operator.is(TokenType.COLON_COLON) || operator.is(TokenType.COLON_COLON_HASH);
    }
}
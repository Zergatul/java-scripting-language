package com.zergatul.scripting.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.lexer.Token;
import com.zergatul.scripting.parser.ParserTreeVisitor;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public class VariableDeclarationNode extends StatementNode {

    public final Token keyword;
    public final NameExpressionNode name;
    public final @Nullable Token colon;
    public final TypeNode type;
    public final @Nullable Token equal;
    public final @Nullable ExpressionNode expression;
    public final Token semicolon;

    public VariableDeclarationNode(
            Token keyword,
            NameExpressionNode name,
            @Nullable Token colon,
            TypeNode type,
            @Nullable Token equal,
            @Nullable ExpressionNode expression,
            Token semicolon
    ) {
        super(ParserNodeType.VARIABLE_DECLARATION, TextRange.combine(keyword, semicolon));
        assert (equal != null) == (expression != null);
        this.keyword = keyword;
        this.name = name;
        this.colon = colon;
        this.type = type;
        this.equal = equal;
        this.expression = expression;
        this.semicolon = semicolon;
    }

    @Override
    public void accept(ParserTreeVisitor visitor) {
        visitor.explicitVisit(this);
    }

    @Override
    public boolean isOpen() {
        return (expression != null && expression.isOpen()) || name.isMissing();
    }

    @Override
    public List<Locatable> getChildNodes() {
        List<Locatable> nodes = new ArrayList<>();
        nodes.add(keyword);
        nodes.add(name);
        if (colon != null) {
            nodes.add(colon);
            nodes.add(type);
        }
        if (equal != null) {
            nodes.add(equal);
        }
        if (expression != null) {
            nodes.add(expression);
        }
        nodes.add(semicolon);
        return nodes;
    }

    @Override
    public void acceptChildren(ParserTreeVisitor visitor) {
        name.accept(visitor);
        type.accept(visitor);
        if (expression != null) {
            expression.accept(visitor);
        }
    }

    @Override
    public StatementNode updateWithSemicolon(Token semicolon) {
        return new VariableDeclarationNode(keyword, name, colon, type, equal, expression, semicolon);
    }
}
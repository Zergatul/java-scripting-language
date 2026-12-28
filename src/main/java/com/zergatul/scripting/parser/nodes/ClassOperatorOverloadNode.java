package com.zergatul.scripting.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.lexer.Token;
import com.zergatul.scripting.lexer.ValueToken;
import com.zergatul.scripting.parser.ParserTreeVisitor;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public class ClassOperatorOverloadNode extends ClassMemberNode {

    public final ValueToken keyword;
    public final Token openBracket;
    public final Token operator;
    public final Token closeBracket;
    public final ParameterListNode parameters;
    public final Token colon;
    public final TypeNode returnType;
    public final @Nullable Token equal;
    public final StatementNode body;

    public ClassOperatorOverloadNode(
            ValueToken keyword,
            Token openBracket,
            Token operator,
            Token closeBracket,
            ParameterListNode parameters,
            Token colon,
            TypeNode returnType,
            @Nullable Token equal,
            StatementNode body
    ) {
        super(ParserNodeType.CLASS_OPERATOR_OVERLOAD, TextRange.combine(keyword, body));
        this.keyword = keyword;
        this.openBracket = openBracket;
        this.operator = operator;
        this.closeBracket = closeBracket;
        this.parameters = parameters;
        this.colon = colon;
        this.returnType = returnType;
        this.equal = equal;
        this.body = body;
    }

    @Override
    public void accept(ParserTreeVisitor visitor) {
        visitor.explicitVisit(this);
    }

    @Override
    public void acceptChildren(ParserTreeVisitor visitor) {
        parameters.accept(visitor);
        returnType.accept(visitor);
        body.accept(visitor);
    }

    @Override
    public List<Locatable> getChildNodes() {
        List<Locatable> nodes = new ArrayList<>();
        nodes.add(keyword);
        nodes.add(openBracket);
        nodes.add(operator);
        nodes.add(closeBracket);
        nodes.add(parameters);
        nodes.add(colon);
        nodes.add(returnType);
        if (equal != null) {
            nodes.add(equal);
        }
        nodes.add(body);
        return nodes;
    }
}
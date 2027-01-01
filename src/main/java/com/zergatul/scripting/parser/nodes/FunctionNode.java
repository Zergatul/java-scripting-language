package com.zergatul.scripting.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.lexer.Token;
import com.zergatul.scripting.parser.ParserTreeVisitor;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public class FunctionNode extends CompilationUnitMemberNode {

    public final ModifiersNode modifiers;
    public final Token keyword;
    public final NameExpressionNode name;
    public final ParameterListNode parameters;
    public final Token colon;
    public final TypeNode returnType;
    public final @Nullable Token equal;
    public final StatementNode body;

    public FunctionNode(
            ModifiersNode modifiers,
            Token keyword,
            NameExpressionNode name,
            ParameterListNode parameters,
            Token colon,
            TypeNode returnType,
            @Nullable Token equal,
            StatementNode body
    ) {
        super(ParserNodeType.FUNCTION, TextRange.combine(modifiers, body));
        this.modifiers = modifiers;
        this.keyword = keyword;
        this.name = name;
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
        modifiers.accept(visitor);
        name.accept(visitor);
        parameters.accept(visitor);
        returnType.accept(visitor);
        body.accept(visitor);
    }

    @Override
    public List<Locatable> getChildNodes() {
        List<Locatable> nodes = new ArrayList<>(List.of(modifiers, keyword, name, parameters, colon, returnType));
        if (equal != null) {
            nodes.add(equal);
        }
        nodes.add(body);
        return nodes;
    }
}
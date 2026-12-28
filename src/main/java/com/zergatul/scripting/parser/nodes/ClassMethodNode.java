package com.zergatul.scripting.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.lexer.Token;
import com.zergatul.scripting.parser.ParserTreeVisitor;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public class ClassMethodNode extends ClassMemberNode {

    public final ModifiersNode modifiers;
    public final NameExpressionNode name;
    public final ParameterListNode parameters;
    public final Token colon;
    public final TypeNode type;
    public final @Nullable Token equal;
    public final StatementNode body;

    public ClassMethodNode(
            ModifiersNode modifiers,
            NameExpressionNode name,
            ParameterListNode parameters,
            Token colon,
            TypeNode type,
            @Nullable Token equal,
            StatementNode body
    ) {
        super(ParserNodeType.CLASS_METHOD, TextRange.combine(modifiers, body));
        this.modifiers = modifiers;
        this.name = name;
        this.parameters = parameters;
        this.colon = colon;
        this.type = type;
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
        type.accept(visitor);
        body.accept(visitor);
    }

    @Override
    public List<Locatable> getChildNodes() {
        List<Locatable> nodes = new ArrayList<>();
        nodes.add(modifiers);
        nodes.add(name);
        nodes.add(parameters);
        nodes.add(colon);
        nodes.add(type);
        if (equal != null) {
            nodes.add(equal);
        }
        nodes.add(body);
        return nodes;
    }
}
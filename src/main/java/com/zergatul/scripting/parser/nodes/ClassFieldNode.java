package com.zergatul.scripting.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.lexer.Token;
import com.zergatul.scripting.parser.ParserTreeVisitor;

import java.util.List;

public class ClassFieldNode extends ClassMemberNode {

    public final ModifiersNode modifiers;
    public final NameExpressionNode name;
    public final Token colon;
    public final TypeNode type;
    public final Token semicolon;

    public ClassFieldNode(
            ModifiersNode modifiers,
            NameExpressionNode name,
            Token colon,
            TypeNode type,
            Token semicolon
    ) {
        super(ParserNodeType.CLASS_FIELD, TextRange.combine(modifiers, semicolon));
        this.modifiers = modifiers;
        this.name = name;
        this.colon = colon;
        this.type = type;
        this.semicolon = semicolon;
    }

    @Override
    public void accept(ParserTreeVisitor visitor) {
        visitor.explicitVisit(this);
    }

    @Override
    public void acceptChildren(ParserTreeVisitor visitor) {
        modifiers.accept(visitor);
        name.accept(visitor);
        type.accept(visitor);
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(modifiers, name, colon, type, semicolon);
    }
}
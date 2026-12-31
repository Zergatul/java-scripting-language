package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.migration.legacy.lexer.Token;

import java.util.List;

public class ClassFieldNode extends ClassMemberNode {

    public final ModifiersNode modifiers;
    public final TypeNode type;
    public final NameExpressionNode name;
    public final Token semicolon;

    public ClassFieldNode(ModifiersNode modifiers, TypeNode type, NameExpressionNode name, Token semicolon) {
        super(ParserNodeType.CLASS_FIELD, TextRange.combine(modifiers, semicolon));
        this.modifiers = modifiers;
        this.type = type;
        this.name = name;
        this.semicolon = semicolon;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(modifiers, type, name, semicolon);
    }
}
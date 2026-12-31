package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.migration.legacy.lexer.Token;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public class ClassConstructorNode extends ClassMemberNode {

    public final ModifiersNode modifiers;
    public final Token keyword;
    public final ParameterListNode parameters;
    public final @Nullable Token colon;
    public final @Nullable ConstructorInitializerNode initializer;
    public final @Nullable Token arrow;
    public final StatementNode body;

    public ClassConstructorNode(
            ModifiersNode modifiers,
            Token keyword,
            ParameterListNode parameters,
            @Nullable Token colon,
            @Nullable ConstructorInitializerNode initializer,
            @Nullable Token arrow,
            StatementNode body,
            TextRange range
    ) {
        super(ParserNodeType.CLASS_CONSTRUCTOR, range);
        this.modifiers = modifiers;
        this.keyword = keyword;
        this.parameters = parameters;
        this.colon = colon;
        this.initializer = initializer;
        this.arrow = arrow;
        this.body = body;
    }

    @Override
    public List<Locatable> getChildNodes() {
        List<Locatable> nodes = new ArrayList<>();
        nodes.add(modifiers);
        nodes.add(keyword);
        nodes.add(parameters);
        if (colon != null) {
            nodes.add(colon);
        }
        if (initializer != null) {
            nodes.add(initializer);
        }
        if (arrow != null) {
            nodes.add(arrow);
        }
        nodes.add(body);
        return nodes;
    }
}
package com.zergatul.scripting.migration.legacy.parser;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.migration.legacy.lexer.ValueToken;
import com.zergatul.scripting.migration.legacy.parser.nodes.ParserNodeType;
import com.zergatul.scripting.migration.legacy.parser.nodes.PatternNode;
import com.zergatul.scripting.migration.legacy.parser.nodes.TypeNode;

import java.util.List;

public class DeclarationPatternNode extends PatternNode {

    public final TypeNode typeNode;
    public final ValueToken identifier;

    public DeclarationPatternNode(TypeNode typeNode, ValueToken identifier) {
        super(ParserNodeType.DECLARATION_PATTERN, TextRange.combine(typeNode, identifier));
        this.typeNode = typeNode;
        this.identifier = identifier;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(typeNode, identifier);
    }
}
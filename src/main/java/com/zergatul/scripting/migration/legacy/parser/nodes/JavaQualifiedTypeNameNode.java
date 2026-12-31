package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.migration.legacy.lexer.Token;

import java.util.List;

public class JavaQualifiedTypeNameNode extends ParserNode {

    public final List<Token> tokens;
    public final String value;

    public JavaQualifiedTypeNameNode(List<Token> tokens, String value) {
        super(ParserNodeType.JAVA_TYPE_NAME, TextRange.combine(tokens));
        this.tokens = tokens;
        this.value = value;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.copyOf(tokens);
    }
}
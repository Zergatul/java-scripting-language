package com.zergatul.scripting.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.lexer.Token;
import com.zergatul.scripting.parser.ParserTreeVisitor;

import java.util.List;

public class JavaTypeNode extends TypeNode {

    public final Token java;
    public final Token separator;
    public final JavaQualifiedTypeNameNode name;

    public JavaTypeNode(Token java, Token separator, JavaQualifiedTypeNameNode name) {
        super(ParserNodeType.JAVA_TYPE, TextRange.combine(java, name));
        this.java = java;
        this.separator = separator;
        this.name = name;
    }

    @Override
    public void accept(ParserTreeVisitor visitor) {
        visitor.explicitVisit(this);
    }

    @Override
    public void acceptChildren(ParserTreeVisitor visitor) {
        name.accept(visitor);
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.of(java, separator, name);
    }
}
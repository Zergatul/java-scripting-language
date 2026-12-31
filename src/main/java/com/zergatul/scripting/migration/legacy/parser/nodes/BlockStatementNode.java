package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;
import com.zergatul.scripting.migration.legacy.lexer.Token;

import java.util.ArrayList;
import java.util.List;

public class BlockStatementNode extends StatementNode {

    public final Token openBrace;
    public final List<StatementNode> statements;
    public final Token closeBrace;

    public BlockStatementNode(Token openBrace, List<StatementNode> statements, Token closeBrace) {
        super(ParserNodeType.BLOCK_STATEMENT, TextRange.combine(openBrace, closeBrace));
        this.openBrace = openBrace;
        this.statements = statements;
        this.closeBrace = closeBrace;
    }

    @Override
    public List<Locatable> getChildNodes() {
        List<Locatable> nodes = new ArrayList<>();
        nodes.add(openBrace);
        nodes.addAll(statements);
        nodes.add(closeBrace);
        return nodes;
    }

    @Override
    public boolean isOpen() {
        return closeBrace.isMissing();
    }
}
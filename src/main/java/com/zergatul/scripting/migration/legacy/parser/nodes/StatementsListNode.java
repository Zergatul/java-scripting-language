package com.zergatul.scripting.migration.legacy.parser.nodes;

import com.zergatul.scripting.Locatable;
import com.zergatul.scripting.TextRange;

import java.util.List;

public class StatementsListNode extends StatementNode {

    public final List<StatementNode> statements;

    public StatementsListNode(List<StatementNode> statements, TextRange range) {
        super(ParserNodeType.STATEMENTS_LIST, range);
        this.statements = statements;
    }

    @Override
    public List<Locatable> getChildNodes() {
        return List.copyOf(statements);
    }
}
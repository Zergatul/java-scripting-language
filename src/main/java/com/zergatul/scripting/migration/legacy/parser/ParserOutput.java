package com.zergatul.scripting.migration.legacy.parser;

import com.zergatul.scripting.DiagnosticMessage;
import com.zergatul.scripting.migration.legacy.parser.nodes.CompilationUnitNode;

import java.util.List;

public record ParserOutput(String code, CompilationUnitNode unit, List<DiagnosticMessage> diagnostics) {}

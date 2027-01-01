package com.zergatul.scripting.tests.completion.helpers;

import com.zergatul.scripting.completion.ClassSuggestion;
import com.zergatul.scripting.completion.ClassSuggestionType;
import com.zergatul.scripting.lexer.TokenType;
import com.zergatul.scripting.tests.completion.suggestions.JavaTypeNameSuggestion;
import com.zergatul.scripting.runtime.RuntimeType;
import com.zergatul.scripting.tests.completion.suggestions.CustomTypeSuggestion;
import com.zergatul.scripting.tests.completion.suggestions.KeywordSuggestion;
import com.zergatul.scripting.tests.completion.suggestions.MethodSuggestion;
import com.zergatul.scripting.tests.completion.suggestions.Suggestion;
import com.zergatul.scripting.tests.completion.suggestions.TypeSuggestion;
import com.zergatul.scripting.type.*;

import java.util.Arrays;
import java.util.List;

public class CommonSuggestions {

    public static final List<Suggestion> objectMethods = Arrays.stream(Object.class.getMethods())
            .map(method -> (Suggestion) new MethodSuggestion(new NativeMethodReference(method)))
            .toList();

    public static final List<Suggestion> unitMembers = List.of(
            new KeywordSuggestion(TokenType.IMPORT),
            new KeywordSuggestion(TokenType.STATIC),
            new KeywordSuggestion(TokenType.FUNCTION),
            new KeywordSuggestion(TokenType.CLASS),
            new KeywordSuggestion(TokenType.EXTENSION),
            new KeywordSuggestion(TokenType.TYPE));

    public static final Suggestion javaPrefix = new JavaTypeNameSuggestion(new ClassSuggestion("Java::", ClassSuggestionType.PACKAGE));

    public static final List<Suggestion> types = List.of(
            javaPrefix,
            new TypeSuggestion(SBoolean.instance),
            new TypeSuggestion(SInt8.instance),
            new TypeSuggestion(SInt16.instance),
            new TypeSuggestion(SInt.instance),
            new TypeSuggestion(SInt64.instance),
            new TypeSuggestion(SChar.instance),
            new TypeSuggestion(SFloat32.instance),
            new TypeSuggestion(SFloat.instance),
            new TypeSuggestion(SString.instance),
            new CustomTypeSuggestion(RuntimeType.class));

    public static final List<Suggestion> expressions = Lists.of(
            types,
            new KeywordSuggestion(TokenType.NULL),
            new KeywordSuggestion(TokenType.FALSE),
            new KeywordSuggestion(TokenType.TRUE),
            new KeywordSuggestion(TokenType.NEW),
            new KeywordSuggestion(TokenType.META_CAST),
            new KeywordSuggestion(TokenType.META_TYPE),
            new KeywordSuggestion(TokenType.META_TYPE_OF));

    public static final List<Suggestion> statements = Lists.of(
            expressions,
            new KeywordSuggestion(TokenType.LET),
            new KeywordSuggestion(TokenType.FOR),
            new KeywordSuggestion(TokenType.FOREACH),
            new KeywordSuggestion(TokenType.IF),
            new KeywordSuggestion(TokenType.WHILE),
            new KeywordSuggestion(TokenType.RETURN));

    public static final List<Suggestion> loopStatements = Lists.of(
            expressions,
            new KeywordSuggestion(TokenType.LET),
            new KeywordSuggestion(TokenType.FOR),
            new KeywordSuggestion(TokenType.FOREACH),
            new KeywordSuggestion(TokenType.IF),
            new KeywordSuggestion(TokenType.WHILE),
            new KeywordSuggestion(TokenType.RETURN),
            new KeywordSuggestion(TokenType.BREAK),
            new KeywordSuggestion(TokenType.CONTINUE));
}
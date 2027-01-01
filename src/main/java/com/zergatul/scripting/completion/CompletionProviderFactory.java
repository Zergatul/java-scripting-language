package com.zergatul.scripting.completion;

import com.zergatul.scripting.binding.BinderOutput;
import com.zergatul.scripting.binding.nodes.BoundCompilationUnitNode;
import com.zergatul.scripting.compiler.CompilationParameters;
import com.zergatul.scripting.parser.ParserErrors;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public class CompletionProviderFactory<T> {

    private final List<AbstractCompletionProvider<T>> providers;

    public CompletionProviderFactory(SuggestionFactory<T> factory) {
        this(factory, null);
    }

    public CompletionProviderFactory(
            SuggestionFactory<T> factory,
            @Nullable JavaInteropSuggestionProvider javaInteropSuggestionProvider
    ) {
        List<AbstractCompletionProvider<T>> providers = new ArrayList<>(List.of(
                new UnitMemberCompletionProvider<>(factory),
                new StaticConstantsCompletionProvider<>(factory),
                new ConstructorCompletionProvider<>(factory),
                new ModifiersCompletionProvider<>(factory),
                new AsyncCompletionProvider<>(factory),
                new AwaitCompletionProvider<>(factory),
                new TypesCompletionProvider<>(factory, javaInteropSuggestionProvider),
                new VoidCompletionProvider<>(factory),
                new FunctionsCompletionProvider<>(factory),
                new StaticFieldsCompletionProvider<>(factory),
                new MetaExpressionsCompletionProvider<>(factory),
                new InputParametersCompletionProvider<>(factory),
                new LocalVariablesCompletionProvider<>(factory),
                new DeclarationPatternVariablesCompletionProvider<>(factory),
                new ParametersCompletionProvider<>(factory),
                new ObjectMemberCompletionProvider<>(factory),
                new StatementsCompletionProvider<>(factory),
                new ElseKeywordCompletionProvider<>(factory),
                new LoopStatementsCompletionProvider<>(factory),
                new LoopVariablesCompletionProvider<>(factory),
                new ThisCompletionProvider<>(factory),
                new ClassMembersCompletionProvider<>(factory),
                new BasicExpressionStartCompletionProvider<>(factory),
                new BaseClassCompletionProvider<>(factory),
                new BaseMethodsCompletionProvider<>(factory)));
        if (javaInteropSuggestionProvider != null) {
            providers.add(new JavaTypeCompletionProvider<>(factory, javaInteropSuggestionProvider));
        }
        this.providers = List.copyOf(providers);
    }

    public List<T> getSuggestions(CompilationParameters parameters, BinderOutput output, int line, int column) {
        // While typing :: the parser skips the first colon. The recovered tree alone
        // would suggest a new statement or repeat completion for the preceding name.
        for (var diagnostic : output.diagnostics()) {
            if (diagnostic.range.endsWith(line, column) && diagnostic.range.getLength() == 1 &&
                    (diagnostic.code.equals(ParserErrors.StatementExpected.code()) ||
                     diagnostic.code.equals(ParserErrors.ClassMemberExpected.code())) &&
                    output.code().charAt(diagnostic.range.getPosition()) == ':') {
                return List.of();
            }
        }

        BoundCompilationUnitNode unit = output.unit();
        CompletionContext completionContext = CompletionContext.create(unit, line, column);
        List<T> suggestions = new ArrayList<>();
        for (AbstractCompletionProvider<T> provider : providers) {
            suggestions.addAll(provider.provide(parameters, output, completionContext));
        }
        return suggestions;
    }
}
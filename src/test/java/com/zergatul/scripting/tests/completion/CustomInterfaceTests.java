package com.zergatul.scripting.tests.completion;

import com.zergatul.scripting.lexer.TokenType;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import com.zergatul.scripting.tests.completion.helpers.CompletionTestHelper;
import com.zergatul.scripting.tests.completion.helpers.Lists;
import com.zergatul.scripting.tests.completion.helpers.TestCompletionContext;
import com.zergatul.scripting.tests.completion.suggestions.*;
import com.zergatul.scripting.type.*;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Function;

import static com.zergatul.scripting.tests.completion.helpers.CommonSuggestions.*;

public class CustomInterfaceTests {

    @Test
    public void inheritedInputParameterTest() {
        assertSuggestions("""
                intStorage.add(<cursor>
                """,
                StringInput.class,
                context -> Lists.of(
                        expressions,
                        new StaticConstantSuggestion(context, "intStorage"),
                        new InputParameterSuggestion("value", SString.instance)));
    }

    public interface Input<T> { void accept(T value); }
    public interface StringInput extends Input<String> { boolean equals(Object obj); }

    @Test
    public void externalParametersTest1() {
        assertSuggestions("""
                <cursor>
                """,
                Interface1.class,
                context -> Lists.of(
                        unitMembers,
                        statements,
                        new KeywordSuggestion(TokenType.ASYNC),
                        new StaticConstantSuggestion(context, "intStorage"),
                        new InputParameterSuggestion("value1", SInt.instance),
                        new InputParameterSuggestion("text", SString.instance)));
    }

    @Test
    public void externalParametersTest2() {
        assertSuggestions("""
                let a: int = 3;
                <cursor>
                """,
                Interface1.class,
                context -> Lists.of(
                        statements,
                        new StaticConstantSuggestion(context, "intStorage"),
                        new LocalVariableSuggestion(context, "a"),
                        new InputParameterSuggestion("value1", SInt.instance),
                        new InputParameterSuggestion("text", SString.instance)));
    }

    @Test
    public void externalParametersTest3() {
        assertSuggestions("""
                let a: int = 3;
                <cursor>
                let c: int = 5;
                """,
                Interface1.class,
                context -> Lists.of(
                        statements,
                        new StaticConstantSuggestion(context, "intStorage"),
                        new LocalVariableSuggestion(context, "a"),
                        new InputParameterSuggestion("value1", SInt.instance),
                        new InputParameterSuggestion("text", SString.instance)));
    }

    @Test
    public void externalParametersTest4() {
        assertSuggestions("""
                if (message.length > 0) {
                    intStorage.add(<cursor>
                }
                """,
                Interface2.class,
                context -> Lists.of(
                        expressions,
                        new StaticConstantSuggestion(context, "intStorage"),
                        new InputParameterSuggestion("message", SString.instance)));
    }

    @Test
    public void externalParametersTest5() {
        assertSuggestions("""
                function func(): void {
                    <cursor>
                }
                
                if (message.length > 0) {
                    func();
                }
                """,
                Interface2.class,
                context -> Lists.of(
                        statements,
                        new StaticConstantSuggestion(context, "intStorage"),
                        new FunctionSuggestion(context, "func")));
    }

    @Test
    public void externalParametersTest7() {
        assertSuggestions("""
                let x: int = a<cursor>
                """,
                Interface2.class,
                context -> Lists.of(
                        expressions,
                        new StaticConstantSuggestion(context, "intStorage"),
                        new InputParameterSuggestion("message", SString.instance)));
    }

    @Test
    public void externalParametersTest6() {
        assertSuggestions("""
                static x: int = a<cursor>
                
                if (message.length > 0) {
                    func();
                }
                """,
                Interface2.class,
                context -> Lists.of(
                        expressions,
                        new StaticConstantSuggestion(context, "intStorage"),
                        new StaticFieldSuggestion(context, "x")));
    }

    @Test
    public void externalParameterTest7() {
        assertSuggestions("""
                return a<cursor>
                """,
                Interface3.class,
                context -> Lists.of(
                        expressions,
                        new StaticConstantSuggestion(context, "intStorage"),
                        new InputParameterSuggestion("input", SInt.instance)));
    }

    private void assertSuggestions(String code, Class<?> functionalInterface, Function<TestCompletionContext, List<Suggestion>> expectedFactory) {
        CompletionTestHelper.assertSuggestions(ApiRoot.class, code, functionalInterface, expectedFactory);
    }

    public static class ApiRoot {
        public static IntStorage intStorage;
    }

    @FunctionalInterface
    public interface Interface1 {
        void invoke(int value1, String text);
    }

    @FunctionalInterface
    public interface Interface2 {
        void run(String message);
    }

    @FunctionalInterface
    public interface Interface3 {
        int run(int input);
    }
}
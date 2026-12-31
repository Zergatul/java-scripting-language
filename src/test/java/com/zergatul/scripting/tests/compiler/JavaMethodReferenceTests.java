package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.binding.BinderErrors;
import com.zergatul.scripting.compiler.CompilationParametersBuilder;
import com.zergatul.scripting.compiler.Compiler;
import com.zergatul.scripting.compiler.MethodUsagePolicy;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import com.zergatul.scripting.tests.compiler.helpers.StringStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;

import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.*;
import static org.junit.jupiter.api.Assertions.*;

public class JavaMethodReferenceTests {

    @BeforeEach
    public void setup() {
        Root.ints = new IntStorage();
        Root.strings = new StringStorage();
        Root.api = new Api<>();
    }

    @Test
    public void scriptFunctionTest() {
        compile(Root.class, """
                import java.util.*;
                function factory(): () => Collection<string> = Collections::emptyList;
                let one: string => List<string> = Collections::singletonList;
                let empty: () => List<string> = Collections::emptyList;
                strings.add(one("abc").get(0).toUpper());
                ints.add(empty().size());
                ints.add(factory()().size());
                let other: int => List<int> = List::of;
                other = Collections::singletonList;
                ints.add(other(41).get(0) + 1);
                """).run();
        assertEquals(List.of("ABC"), Root.strings.list);
        assertEquals(List.of(0, 0, 42), Root.ints.list);
    }

    @Test
    public void groupedReferencesTest() {
        compile(Root.class, """
                import java.util.*;
                let one: string => List<string> = (Collections::singletonList);
                let factory: () => List<string> = true ? Collections::emptyList : List::of;
                strings.add(one("one").get(0));
                ints.add(factory().size());
                let result = Optional::of("two").map((Collections::singletonList));
                strings.add(result.get().get(0));
                """).run();
        assertEquals(List.of("one", "two"), Root.strings.list);
        assertEquals(List.of(0), Root.ints.list);
    }

    @Test
    public void javaInterfaceTest() {
        compile(Root.class, """
                import java.util.*;
                import java.util.function.*;
                let one: Function<string, List<string>> = Collections::singletonList;
                let empty: Supplier<List<string>> = Collections::emptyList;
                strings.add(one.apply("abc").get(0).toUpper());
                ints.add(empty().size());
                ints.add(api.count(Collections::emptyList));
                strings.add(api.first(Collections::singletonList));
                let id: UnaryOperator<int> = api.identity;
                if (id(null) == null) { ints.add(id(42)); }
                """).run();
        assertEquals(List.of("ABC", "first"), Root.strings.list);
        assertEquals(List.of(0, 0, 42), Root.ints.list);
    }

    @Test
    public void receiverAndBoundsTest() {
        compile(Root.class, """
                import java.util.*;
                let bounded: string => string = api.same;
                let privateId: int => int = api.#secret;
                let number: int => int = api.number;
                let max: List<string> => string = Collections::max;
                strings.add(bounded("hello").toUpper());
                ints.add(privateId(41) + 1);
                ints.add(number(3));
                strings.add(max(List::of("a", "b")));
                """).run();
        assertEquals(List.of("HELLO", "b"), Root.strings.list);
        assertEquals(List.of(42, 3), Root.ints.list);
    }

    @Test
    public void overloadTest() {
        compile(Root.class, """
                import java.util.*;
                let one: string => List<string> = List::of;
                let fromArray: string[] => List<string> = List::of;
                let many: (string, string) => List<string> = List::of;
                ints.add(one("abc").size());
                ints.add(fromArray(["a", "b"]).size());
                ints.add(many("a", "b").size());
                let text: string => string = api.pick;
                let value: int => string = api.pick;
                strings.add(text("a"));
                strings.add(value(2));
                let exact: int => string = api.prefer;
                strings.add(exact(3));
                let boxed: Java::java.util.function.Function<int, string> = api.prefer;
                strings.add(boxed(3));
                """).run();
        assertEquals(List.of(1, 2, 2), Root.ints.list);
        assertEquals(List.of("text", "generic", "primitive", "generic"), Root.strings.list);
    }

    @Test
    public void callbackOverloadTest() {
        compile(Root.class, """
                ints.add(api.measure(api.length));
                ints.add(api.reverseMeasure(api.length));
                ints.add(api.measure(api.boxedLength));
                ints.add(api.consume(api.accept));
                ints.add(api.reverseConsume(api.accept));
                """).run();
        assertEquals(List.of(3, 3, -1, 1, 1), Root.ints.list);
    }

    @Test
    public void ambiguousCallbackTest() {
        var errors = getDiagnostics(Root.class, "api.choose(api.text);");
        assertEquals(List.of(BinderErrors.AmbiguousMethodReferenceTarget.code()), errors.stream().map(d -> d.code).toList());
        compile(Root.class, """
                let typed: Java::java.util.function.Supplier<string> = api.text;
                api.choose(typed);
                """).run();
    }

    @Test
    public void widerCallbackResultTest() {
        compile(Root.class, """
                import java.util.*;
                type Obj = Java::java.lang.Object;
                function get(): Optional<Obj> = Optional::of("a").map(api.identity);
                let o: Optional<Java::java.lang.CharSequence> = Optional::of("b").map(api.identity);
                let items: List<Obj> = api.many(api.text, api.text);
                let lists: Optional<Collection<string>> = Optional::of("c").map(Collections::singletonList);
                let choice: Optional<Obj> = true ? Optional::of("d").map(api.identity) : Optional::empty();
                strings.add(get().get().toString());
                strings.add(o.get().toString());
                strings.add(items.get(1).toString());
                strings.add(lists.get().iterator().next());
                strings.add(choice.get().toString());
                """).run();
        assertEquals(List.of("a", "b", "text", "c", "d"), Root.strings.list);

        var errors = getDiagnostics(Root.class, "import java.util.*; let items: List<int> = api.many(api.text, api.text);");
        assertEquals(List.of(BinderErrors.MethodInvalidArguments.code()), errors.stream().map(d -> d.code).toList());
    }

    @Test
    public void nestedInferenceTest() {
        compile(Root.class, """
                import java.util.*;
                let rows = List::of("abc").stream().map(Collections::singletonList).toList();
                strings.add(rows.get(0).get(0).toUpper());
                let result = api.apply("test", api.identity);
                ints.add(result.length);
                let names: List<string> = api.get(Collections::emptyList);
                ints.add(names.size());
                """).run();
        assertEquals(List.of("ABC"), Root.strings.list);
        assertEquals(List.of(4, 0), Root.ints.list);
    }

    @Test
    public void conditionalArgumentTest() {
        compile(Root.class, """
                import java.util.*;
                import java.util.function.*;
                let text = api.get(true ? api.text : api.other);
                ints.add(text.length);
                strings.add(api.get((false ? (api.text) : (true ? api.other : api.text))));
                let rows = List::of("abc").stream().map(false ? Collections::singletonList : List::of).toList();
                ints.add(rows.get(0).get(0).length);
                let empty: List<string> = api.get(true ? Collections::emptyList : List::of);
                ints.add(empty.size());
                let factory: Supplier<List<string>> = Collections::emptyList;
                let names = api.get(false ? factory : List::of);
                ints.add(names.size());
                """).run();
        assertEquals(List.of(4, 3, 0, 0), Root.ints.list);
        assertEquals(List.of("other"), Root.strings.list);
    }

    @Test
    public void mixedConditionalArgumentsTest() {
        compile(Root.class, """
                function apply(f: string => int): int = f("abc");
                function twice(i: int): int = i * 2;
                function inc(i: int): int = i + 1;
                function local(): string = "local";
                ints.add(apply(true ? api.length : api.boxedLength));
                strings.add(api.get(false ? api.text : (local)));
                let value = api.apply(4, false ? twice : inc);
                ints.add(value + 1);
                let extra = 10;
                let length = api.apply("abc", false ? api.length : (x => x.length + extra));
                ints.add(length);
                strings.add(api.get(false ? null : api.text));
                strings.add(api.get(true ? api.other : throw new Java::java.lang.RuntimeException()));
                """).run();
        assertEquals(List.of(3, 6, 13), Root.ints.list);
        assertEquals(List.of("local", "text", "other"), Root.strings.list);
    }

    @Test
    public void conditionalConstructorArgumentTest() {
        compile(Root.class, """
                import java.util.*;
                type Transform = Java::%s;
                let box = new Transform<>("abc", true ? Collections::singletonList : List::of);
                ints.add(box.value.get(0).length);
                """.formatted(Transform.class.getName())).run();
        assertEquals(List.of(3), Root.ints.list);
    }

    @Test
    public void standaloneScriptOverloadTest() {
        compile(Root.class, """
                function text(): string = "f";
                function id(value: int): int = value;
                strings.add(api.supply(text));
                strings.add(api.transform(id));
                """).run();
        assertEquals(List.of("supplier", "function"), Root.strings.list);
    }

    @Test
    public void conditionalConstructorBoundTest() {
        compile(Root.class, """
                import java.util.*;
                type Bounded = Java::%s;
                let names = List::of("a");
                let first = new Bounded<>(names, (() => List::of()));
                let second = new Bounded<>(names, true ? (() => List::of()) : Collections::emptyList);
                ints.add(first.value.size());
                ints.add(second.value.size());
                """.formatted(Bounded.class.getName())).run();
        assertEquals(List.of(0, 0), Root.ints.list);
    }

    @Test
    public void widerConditionalTargetTest() {
        compile(Root.class, """
                import java.util.*;
                let stream = List::of("a").stream();
                let names: Collection<string> = api.get(true ? stream.toList : Collections::emptySet);
                ints.add(names.iterator().next().length);
                let empty: Collection<string> = api.get(false ? stream.toList : Collections::emptySet);
                ints.add(empty.size());
                """).run();
        assertEquals(List.of(1, 0), Root.ints.list);
    }

    @Test
    public void conditionalOverloadsTest() {
        compile(Root.class, """
                ints.add(api.measure(true ? api.length : api.length));
                ints.add(api.reverseMeasure(false ? api.length : api.length));
                ints.add(api.measure(true ? api.boxedLength : api.boxedLength));
                ints.add(api.consume(true ? api.accept : x => strings.add(x.toUpper())));
                ints.add(api.reverseConsume(false ? (x => strings.add(x.toUpper())) : api.accept));
                strings.add(api.apply("abc", true ? api.pick : api.identity));
                """).run();
        assertEquals(List.of(3, 3, -1, 0, 0), Root.ints.list);
        assertEquals(List.of("text"), Root.strings.list);
        for (String code : List.of(
                "api.choose(true ? api.text : api.other);",
                "api.visit(true ? api.log : (x => api.log(x)));",
                "api.visit(false ? api.log : (x => { api.log(x); }));",
                "api.measure(true ? api.length : api.boxedLength);",
                "api.reverseMeasure(false ? api.boxedLength : api.length);")) {
            var errors = getDiagnostics(Root.class, code);
            assertEquals(List.of(BinderErrors.AmbiguousMethodReferenceTarget.code()), errors.stream().map(d -> d.code).toList(), code);
        }
    }

    @Test
    public void invalidConditionalArgumentsTest() {
        for (String code : List.of(
                "api.get(true ? api.text : api.length);",
                "api.apply(1, false ? api.length : api.identity);",
                "api.apply(1, true ? api.identity : (x, y) => x);",
                "api.count(true ? api.text : api.other);",
                "api.get(false ? 1 : api.text);")) {
            var errors = getDiagnostics(Root.class, code);
            assertEquals(List.of(BinderErrors.MethodInvalidArguments.code()), errors.stream().map(d -> d.code).toList(), code);
        }
        var errors = getDiagnostics(Root.class, "let f = true ? api.text : api.other;");
        assertEquals(List.of(BinderErrors.CannotDetermineConditionalExpressionType.code()), errors.stream().map(d -> d.code).toList());
    }

    @Test
    public void conditionalEvaluationTest() {
        compileAsync(Root.class, """
                async function choose(): boolean { ints.add(1); return false; }
                strings.add(api.get(await choose() ? api.receiver(2).text : api.receiver(3).other));
                """).run().join();
        assertEquals(List.of(1, 3), Root.ints.list);
        assertEquals(List.of("other"), Root.strings.list);
    }

    @Test
    public void constructorCallbackTest() {
        compile(Root.class, """
                import java.util.*;
                type Transform = Java::%s;
                let box = new Transform<>("name", Collections::singletonList);
                strings.add(box.value.get(0).toUpper());
                """.formatted(Transform.class.getName())).run();
        assertEquals(List.of("NAME"), Root.strings.list);
    }

    @Test
    public void erasedReturnTest() {
        var program = compile(Root.class, """
                let number: () => int = api.unchecked;
                ints.add(number());
                """);
        assertThrows(ClassCastException.class, program::run);
    }

    @Test
    public void invalidTargetTest() {
        for (var code : List.of(
                "let f: string => List<int> = Collections::singletonList;",
                "let f: (string, string) => List<string> = Collections::singletonList;",
                "let f: string => string = api.number;",
                "let f: int => int = api.same;",
                "let f: string => string = api.ambiguous;",
                "let f: List => string = api.head;",
                "let f: List<string> => int = api.head;",
                "let f: () => string = Collections::emptyList;")) {
            var diagnostics = getDiagnostics(Root.class, "import java.util.*; " + code);
            assertEquals(List.of(BinderErrors.CannotImplicitlyConvert.code()), diagnostics.stream().map(d -> d.code).toList(), code);
        }
    }

    @Test
    public void targetlessReferenceTest() {
        compile(Root.class, """
                import java.util.*;
                let one = Collections::singletonList;
                ints.add(one("one").size());
                """).run();
        var errors = getDiagnostics(Root.class, "import java.util.*; let of = List::of;");
        assertEquals(BinderErrors.LetOverloadedReference.code(), errors.getFirst().code);
    }

    @Test
    public void methodPolicyTest() {
        List<Class<?>> checked = new ArrayList<>();
        MethodUsagePolicy policy = method -> {
            if (method.getName().equals("pick")) {
                checked.add(method.getParameterTypes()[0]);
                return Optional.of("Restricted");
            }
            return Optional.empty();
        };
        var compiler = new Compiler(new CompilationParametersBuilder().setRoot(Root.class).setPolicy(policy).build());
        var result = compiler.compileInstance("let result = api.apply(1, api.pick);");
        assertEquals(List.of(Object.class), checked);
        assertEquals(List.of(BinderErrors.MethodUsageNotAllowed.code()), result.getDiagnostics().stream().map(d -> d.code).toList());

        checked.clear();
        result = compiler.compileInstance("let result = api.apply(\"a\", true ? api.identity : api.pick);");
        assertEquals(List.of(String.class), checked);
        assertEquals(List.of(BinderErrors.MethodUsageNotAllowed.code()), result.getDiagnostics().stream().map(d -> d.code).toList());
    }

    public static class Root {
        public static IntStorage ints;
        public static StringStorage strings;
        public static Api<String> api;
    }

    public static class Transform<T, R> {
        public final R value;

        public Transform(T item, Function<T, R> transform) { value = transform.apply(item); }
    }

    public static class Bounded<T, U extends T> {
        public final U value;

        public Bounded(T item, Supplier<U> factory) { value = factory.get(); }
    }

    public interface TextConsumer { void accept(String text); }

    public static class Api<T> {
        public String supply(Supplier<String> f) { return "supplier"; }
        public <R> String supply(Callable<R> f) { return "callable"; }
        public String transform(Function<Integer, Integer> f) { return "function"; }
        public <R> String transform(IntFunction<R> f) { return "intFunction"; }
        public void log(String value) {}
        public void visit(TextConsumer consumer) {}
        public void visit(Consumer<String> consumer) {}
        public int length(String value) { return value.length(); }
        public Integer boxedLength(String value) { return value.length(); }
        public <R> int measure(Function<String, R> f) { return -1; }
        public int measure(ToIntFunction<String> f) { return f.applyAsInt("abc"); }
        public int reverseMeasure(ToIntFunction<String> f) { return f.applyAsInt("abc"); }
        public <R> int reverseMeasure(Function<String, R> f) { return -1; }
        public void accept(Object item) {}
        public int consume(TextConsumer consumer) { return 0; }
        public int consume(Consumer<Object> consumer) { return 1; }
        public int reverseConsume(Consumer<Object> consumer) { return 1; }
        public int reverseConsume(TextConsumer consumer) { return 0; }
        public String text() { return "text"; }
        public String other() { return "other"; }
        public Api<T> receiver(int value) { Root.ints.add(value); return this; }
        public void choose(Supplier<String> factory) {}
        public void choose(Callable<String> factory) {}
        public <R> List<R> many(Supplier<R> a, Supplier<R> b) { return List.of(a.get(), b.get()); }
        @SuppressWarnings("unchecked")
        public <U> U unchecked() { return (U) Long.valueOf(42); }
        public <U> U identity(U item) { return item; }
        public <U extends T> U same(U item) { return item; }
        private <U> U secret(U item) { return item; }
        public <N extends Number & Comparable<N>> N number(N item) { return item; }
        public <U> U head(List<U> items) { return items.getFirst(); }
        public <U> String pick(U item) { return "generic"; }
        public String pick(String item) { return "text"; }
        public <U> String prefer(U item) { return "generic"; }
        public String prefer(int item) { return "primitive"; }
        public <U extends CharSequence> String ambiguous(U item) { return "text"; }
        public <U extends Comparable<U>> String ambiguous(U item) { return "comparable"; }
        public int count(Supplier<List<String>> factory) { return factory.get().size(); }
        public String first(Function<String, List<String>> one) { return one.apply("first").getFirst(); }
        public <U, R> R apply(U item, Function<U, R> f) { return f.apply(item); }
        public <R> R get(Supplier<R> factory) { return factory.get(); }
    }
}
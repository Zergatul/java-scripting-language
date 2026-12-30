package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.binding.BinderErrors;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import com.zergatul.scripting.tests.compiler.helpers.StringStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Function;

import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.*;
import static org.junit.jupiter.api.Assertions.*;

public class JavaMethodInferenceTests {

    @BeforeEach
    public void setup() {
        Root.ints = new IntStorage();
        Root.strings = new StringStorage();
    }

    @Test
    public void jdkFactoriesTest() {
        compile(Root.class, """
                import java.util.*;
                let names = List::of("a", "b");
                strings.add(names.get(0).toUpper());
                strings.add(Collections::max(names).toUpper());
                let scores = Map.of("a", 10, "b", 20);
                ints.add(scores.get("b") + 1);
                let table = Map::of("team", names);
                strings.add(table.get("team").get(1).toUpper());
                let copy: List<string> = List::copyOf(new ArrayList<string>(names));
                ints.add(copy.size());
                """).run();
        assertEquals(List.of("A", "B", "B"), Root.strings.list);
        assertEquals(List.of(21, 2), Root.ints.list);
    }

    @Test
    public void boxedAndNullTest() {
        compile(Root.class, """
                import java.util.*;
                let value = api.first(null, 1);
                if (value == null) { ints.add(api.first(3, null) + 2); }
                let numbers: List<int> = List::of(1, 2);
                ints.add(Collections::max(numbers));
                let empty = Collections::emptyList<string>();
                ints.add(empty.size());
                let untyped = Collections::emptyList();
                ints.add(untyped.size());
                """).run();
        assertEquals(List.of(5, 2, 0, 0), Root.ints.list);
        assertThrows(NullPointerException.class, compile(Root.class, "let v: int = api.first(null, 1);")::run);
    }

    @Test
    public void commonBoundTest() {
        compile(Root.class, """
                let a: Java::java.lang.Number = api.number(2, 3L);
                let b: Java::java.lang.Number = api.number(4L, 5);
                ints.add(a.intValue());
                ints.add(b.intValue());
                """).run();
        assertEquals(List.of(2, 4), Root.ints.list);
        error(BinderErrors.InvalidTypeArgumentBound.code(), "api.number(1, \"x\");");
    }

    @Test
    public void arraysTest() {
        compile(Root.class, """
                import java.util.*;
                let words = new string[] { "one", "two" };
                strings.add(List::of(words).get(0).toUpper());
                strings.add(Arrays::asList(words).get(1).toUpper());
                let values = new int[] { 7 };
                let single: List<int[]> = List::of(values);
                ints.add(single.get(0)[0]);
                let clone = Arrays::copyOf(words, 1);
                strings.add(clone[0]);
                """).run();
        assertEquals(List.of("ONE", "TWO", "one"), Root.strings.list);
        assertEquals(List.of(7), Root.ints.list);
    }

    @Test
    public void receiverBoundsAndOverloadsTest() {
        compile(Root.class, """
                strings.add(api.same("x").toUpper());
                strings.add(api.shadow("ok").toUpper());
                ints.add(api.shadow(1));
                strings.add(api.choose("hi"));
                strings.add(api.choose(5));
                strings.add(api.fixed("fixed"));
                strings.add(api.fixed<string>("generic"));
                strings.add(api.#secret("secret").toUpper());
                """).run();
        assertEquals(List.of("X", "OK", "text", "number", "fixed", "generic", "SECRET"), Root.strings.list);
        assertEquals(List.of(1), Root.ints.list);
        error(BinderErrors.InvalidTypeArgumentBound.code(), "api.same(1);");
        error(BinderErrors.InvalidTypeArgumentBound.code(), "api.choose(new Java::java.lang.Object());");
    }

    @Test
    public void nestedAndDependentTypesTest() {
        compile(Root.class, """
                import java.util.*;
                let data = List::of(List::of("name"));
                strings.add(api.nested(data).toUpper());
                strings.add(api.dependent(data.get(0)).toUpper());
                let words = new ArrayList<string>();
                words.add("abc");
                api.visit(words, word => strings.add(word.toUpper()));
                let fn: Java::java.util.function.Function<string, int> = word => 5;
                ints.add(api.invoke("abc", fn) + 1);
                """).run();
        assertEquals(List.of("NAME", "NAME", "ABC"), Root.strings.list);
        assertEquals(List.of(6), Root.ints.list);
    }

    @Test
    public void wildcardConstraintsTest() {
        compile(Root.class, """
                import java.util.*;
                let items = new ArrayList<Java::java.lang.Object>();
                items.add("old");
                Collections::copy(items, List::of("new"));
                strings.add(items.get(0).toString());
                let numbers = List::copyOf(api.numbers());
                ints.add(numbers.get(0).intValue());
                """).run();
        assertEquals(List.of("new"), Root.strings.list);
        assertEquals(List.of(42), Root.ints.list);
        error(BinderErrors.MethodInvalidArguments.code(), """
                import java.util.*;
                Collections::copy(new ArrayList<string>(), List::of(1));
                """);
    }

    @Test
    public void invariantArgumentsTest() {
        error(BinderErrors.MethodInvalidArguments.code(), """
                import java.util.*;
                api.add(new ArrayList<string>(), 1);
                """);
        error(BinderErrors.MethodInvalidArguments.code(), """
                import java.util.*;
                api.add(new ArrayList(), "x");
                """);
        error(BinderErrors.MethodInvalidArguments.code(), """
                import java.util.*;
                api.equalLists(List::of(1), List::of("a"));
                """);
    }

    @Test
    public void wildcardCaptureTest() {
        compile(Root.class, """
                import java.util.List;
                import java.util.stream.Collectors;
                let names = List::of("b", "a");
                let copy = names.stream().collect(Collectors::toList<string>());
                strings.add(copy.get(0).toUpper());
                strings.add(names.stream().collect(Collectors::joining(",")));
                ints.add(names.stream().collect(Collectors::toList()).size());
                ints.add(api.identity(api.numbers()).get(0).intValue());
                ints.add(api.unwrap(api.pendingNumber()).intValue());
                """).run();
        assertEquals(List.of("B", "b,a"), Root.strings.list);
        assertEquals(List.of(2, 42, 3), Root.ints.list);
        error(BinderErrors.MethodInvalidArguments.code(), "api.identity(api.numbers()).add(1);");
    }

    @Test
    public void independentCapturesTest() {
        for (String method : List.of("equalLists", "move")) {
            error(BinderErrors.MethodInvalidArguments.code(), """
                    import java.util.*;
                    let a = api.numbers();
                    let b = a;
                    a = new ArrayList<int>();
                    b = new ArrayList<float>();
                    api.%s(a, b);
                    """.formatted(method));
        }
    }

    @Test
    public void declarationSpecificityTest() {
        compile(Root.class, """
                import java.util.*;
                strings.add(api.match("a"));
                strings.add(api.match(1));
                strings.add(api.match(new ArrayList<string>()));
                strings.add(api.match(new string[] { "a" }));
                strings.add(api.match(new Java::java.lang.Object()));
                strings.add(api.match<string>("a"));
                """).run();
        assertEquals(List.of("text", "number", "collection", "array", "any", "any"), Root.strings.list);
    }

    @Test
    public void partialInferenceTest() {
        error(BinderErrors.MethodInvalidArguments.code(), "api.wrap(\"k\", api.raw());");
        error(BinderErrors.MethodInvalidArguments.code(), "api.arrays(\"k\", api.primitiveArrays());");
        compile(Root.class, """
                import java.util.*;
                let opt: string = api.dependentDefault("k", null);
                let m = api.wrap("k", List::of(1));
                ints.add(m.get("k").get(0) + 1);
                let arrays = api.arrays("k", Collections::singletonList(new string[] { "ok" }));
                strings.add(arrays.get("k").get(0)[0].toUpper());
                """).run();
        assertEquals(List.of(2), Root.ints.list);
        assertEquals(List.of("OK"), Root.strings.list);
    }

    @Test
    public void recursiveIntersectionTest() {
        compile(Root.class, """
                import java.util.List;
                let values = List::of(api.box().get());
                values = List::of(api.box().get());
                ints.add(values.get(0).intValue());
                """).run();
        assertEquals(List.of(5), Root.ints.list);
    }

    @Test
    public void scriptTypesTest() {
        compile(Root.class, """
                import java.util.*;
                class Word { text(): string = "word"; }
                class Words : ArrayList<Word> {}
                let words = new Words();
                words.add(new Word());
                strings.add(List::copyOf(words).get(0).text());
                strings.add(List::of(new Word()).get(0).text());
                let f: int => int = n => n + 3;
                let copy = api.shadow(f);
                ints.add(copy(1));
                """).run();
        assertEquals(List.of("word", "word"), Root.strings.list);
        assertEquals(List.of(4), Root.ints.list);
    }

    @Test
    public void asyncTest() {
        compileAsync(Root.class, """
                import java.util.concurrent.CompletableFuture;
                let a = await CompletableFuture::completedFuture("hello");
                strings.add(a.toUpper());
                let b = api.unwrap(CompletableFuture::completedFuture(2));
                ints.add(b + 1);
                """).run().join();
        assertEquals(List.of("HELLO"), Root.strings.list);
        assertEquals(List.of(3), Root.ints.list);
    }

    private void error(String expected, String script) {
        var diagnostics = getDiagnostics(Root.class, script);
        assertEquals(List.of(expected), diagnostics.stream().map(d -> d.code).toList(), script);
    }

    public static class Root {
        public static IntStorage ints;
        public static StringStorage strings;
        public static Api<String> api = new Api<>();
    }

    public record Box<T extends Number & Comparable<T>>(T value) {
        public T get() { return value; }
    }

    public static class Api<T> {
        public Box<?> box() { return new Box<>(5); }
        public <U> List<U> identity(List<U> values) { return values; }
        public <U> void move(Collection<U> to, Collection<U> from) { to.addAll(from); }
        public <U> String match(U value) { return "any"; }
        public String match(CharSequence value) { return "text"; }
        public String match(Number value) { return "number"; }
        public String match(Object[] value) { return "array"; }
        public <U> String match(Collection<U> value) { return "collection"; }
        public CompletableFuture<? extends Number> pendingNumber() { return CompletableFuture.completedFuture(3); }
        public <K, V extends K> V dependentDefault(K key, V value) { return value; }
        public List raw() { return List.of("bad"); }
        public List<int[]> primitiveArrays() { return new ArrayList<>(List.of(new int[] { 1 })); }
        public <K, V extends Number> Map<K, List<V>> wrap(K key, List<V> values) { return Map.of(key, values); }
        public <K, V> Map<K, List<V[]>> arrays(K key, List<V[]> values) { return Map.of(key, values); }
        public <U> U first(U a, U b) { return a; }
        public <U extends Number> U number(U a, U b) { return a; }
        public <U extends T> U same(U value) { return value; }
        public <T> T shadow(T value) { return value; }
        private <U> U secret(U value) { return value; }
        public <U extends CharSequence> String choose(U value) { return "text"; }
        public <U extends Number> String choose(U value) { return "number"; }
        public String fixed(String value) { return "fixed"; }
        public <U> String fixed(U value) { return "generic"; }
        public <U> U nested(List<List<U>> data) { return data.getFirst().getFirst(); }
        public <U, V extends Iterable<U>> U dependent(V data) { return data.iterator().next(); }
        public <U> void visit(List<U> values, Consumer<U> callback) { values.forEach(callback); }
        public <U> U invoke(T value, Function<? super T, ? extends U> callback) { return callback.apply(value); }
        public List<? extends Number> numbers() { return List.of(42); }
        public <U> void add(List<U> list, U value) { list.add(value); }
        public <U> void equalLists(List<U> first, List<U> second) {}
        public <U> U unwrap(CompletableFuture<U> future) { return future.join(); }
    }
}
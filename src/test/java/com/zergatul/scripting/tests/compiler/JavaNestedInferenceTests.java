package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.binding.BinderErrors;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.*;
import java.util.function.Function;

import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.*;
import static org.junit.jupiter.api.Assertions.*;

public class JavaNestedInferenceTests {

    @BeforeEach
    public void setup() {
        Root.ints = new IntStorage();
        Root.api = new Api();
    }

    @Test
    public void parameterTargetsTest() {
        compile(Root.class, """
                import java.util.*;
                function size(names: List<string>): int = names.size();
                let length: List<int> => int = items => items.size();
                ints.add(api.acceptNames(Collections::emptyList()));
                ints.add(size((List::of())));
                ints.add(length(Collections::emptyList()));
                let names = new ArrayList<string>(List::of());
                names.add("one");
                names.addAll(Collections::emptyList());
                ints.add(names.size());
                ints.add(api.collection(false ? List::of() : Set::of()));
                """).run();
        assertEquals(List.of(0, 0, 0, 1, 0), Root.ints.list);
    }

    @Test
    public void nestedFactoriesTest() {
        compile(Root.class, """
                import java.util.*;
                let lists: List<List<string>> = List::of(Collections::emptyList());
                ints.add(lists.get(0).size());
                let names: List<string> = List::copyOf(Collections::emptyList());
                ints.add(names.size());
                ints.add(api.acceptNames(api.identity(api.identity(List::of()))));
                let table: Map<string, List<int>> = Collections::singletonMap("a", List::of());
                ints.add(table.get("a").size());
                let raw = Collections::singletonList(List::of());
                ints.add(raw.get(0).size());
                """).run();
        assertEquals(List.of(0, 0, 0, 0, 0), Root.ints.list);
    }

    @Test
    public void siblingEvidenceTest() {
        compile(Root.class, """
                import java.util.*;
                let names = api.prepend("one", Collections::emptyList());
                ints.add(names.get(0).length);
                let name = api.or(api.value(), "two");
                ints.add(name.length);
                let numbers = api.prepend<int>(5, List::of());
                ints.add(numbers.get(0) + 1);
                let items = api.combine(Collections::emptyList(), List::of("four"));
                ints.add(items.get(0).length);
                """).run();
        assertEquals(List.of(3, 3, 6, 4), Root.ints.list);
    }

    @Test
    public void conflictingSiblingsTest() {
        compile(Root.class, """
                import java.util.*;
                import java.lang.Object;
                let mixed: List<Object> = List::of(List::of(), "a");
                ints.add(mixed.size());
                ints.add(List::of(List::of(), Set::of("a")).size());
                ints.add(Map::of("a", List::of(), "b", "text").size());
                let names = new ArrayList<string>();
                Objects::requireNonNullElse(names, List::of());
                Objects::requireNonNullElse(List::of(), names);
                api.or(api.number(), "a");
                """).run();
        assertEquals(List.of(2, 2, 2), Root.ints.list);
    }

    @Test
    public void partiallyKnownResultTest() {
        compile(Root.class, """
                import java.util.*;
                import java.util.stream.Collectors;
                import java.lang.Number;
                import java.lang.Object;
                function count(names: List<string>): Number = names.stream().collect(Collectors::counting());
                let names = List::of("a", "b");
                let total: float = names.stream().collect(Collectors::counting());
                let collection: Collection<Object> = names.stream().collect(Collectors::toList());
                let strings: List<string> = names.stream().collect(Collectors::toList());
                let values: Java::java.lang.Iterable<Object> = names.stream().collect(Collectors::toSet());
                let key: Java::java.lang.CharSequence = api.firstKey(api.keyed("abc"));
                ints.add(count(names).intValue());
                if (total == 2.0) { ints.add(collection.size()); }
                ints.add(key.length());
                ints.add(strings.get(0).length);
                """).run();
        assertEquals(List.of(2, 2, 3, 1), Root.ints.list);
    }

    @Test
    public void keepOriginalOverloadTest() {
        compile(Root.class, """
                ints.add(api.pick(api.value(), "a", "k"));
                ints.add(api.pair(api.value(), "a"));
                """).run();
        assertEquals(List.of(1, 2), Root.ints.list);
    }

    @Test
    public void rawFutureResultTest() {
        compile(Root.class, """
                import java.util.concurrent.CompletableFuture;
                let value = api.or(CompletableFuture::completedFuture(null), CompletableFuture::completedFuture("a")).get();
                let typed: CompletableFuture<string> = api.or(CompletableFuture::completedFuture(null), CompletableFuture::completedFuture("a"));
                if (value == null && typed.isDone()) { ints.add(1); }
                """).run();
        assertEquals(List.of(1), Root.ints.list);
    }

    @Test
    public void asyncConditionalTest() {
        compileAsync(Root.class, """
                import java.util.*;
                async function name(): string { ints.add(9); return "abc"; }
                ints.add(api.acceptNames(true ? List::of() : List::of(await name())));
                ints.add(api.acceptNames(false ? List::of() : List::of(await name())));
                """).run().join();
        assertEquals(List.of(0, 9, 1), Root.ints.list);
    }

    @Test
    public void overloadsTest() {
        compile(Root.class, """
                import java.util.*;
                ints.add(api.existing(api.value()));
                ints.add(api.narrow(List::of()));
                ints.add(api.select(List::of()));
                ints.add(api.select(Set::of()));
                ints.add(api.choose(api.value<string>()));
                """).run();
        assertEquals(List.of(1, 2, 3, 4, 5), Root.ints.list);
        error(BinderErrors.AmbiguousArgumentTarget.code(), "api.choose(api.value());");
    }

    @Test
    public void lambdaAndBoxingTest() {
        compile(Root.class, """
                import java.util.*;
                let suffix = "!";
                ints.add(api.callback(api.makeFunction(x => x.toUpper() + suffix)));
                ints.add(api.acceptNames(api.map(List::of("a"), x => null)));
                ints.add(api.nullable(api.value()));
                """).run();
        assertEquals(List.of(2, 1, 7), Root.ints.list);
        assertEquals(1, Root.api.calls);
        assertThrows(NullPointerException.class, compile(Root.class, "ints.add(api.value());")::run);
    }

    @Test
    public void rejectInvalidConversionsTest() {
        error(BinderErrors.MethodInvalidArguments.code(), """
                import java.util.*;
                api.acceptNames(Collections::emptyList<int>());
                """);
        error(BinderErrors.MethodInvalidArguments.code(), """
                import java.util.*;
                api.acceptNames(List::of(42));
                """);
        error(BinderErrors.MethodInvalidArguments.code(), """
                import java.util.*;
                let raw = Collections::emptyList();
                api.acceptNames(raw);
                """);
        error(BinderErrors.MethodInvalidArguments.code(), "api.acceptNames(api.raw());");
        error(BinderErrors.MethodInvalidArguments.code(), "api.acceptNames(api.numbers());");
        error(BinderErrors.NameDoesNotExist.code(), "api.acceptNames(api.identity(missing));");
    }

    @Test
    public void deepNestingTest() {
        String nested = "api.identity(".repeat(24) + "Java::java.util.List::of()" + ")".repeat(24);
        assertTimeout(Duration.ofSeconds(10), () ->
                compile(Root.class, "ints.add(api.acceptNames(" + nested + "));").run());
        assertEquals(List.of(0), Root.ints.list);
    }

    @Test
    public void expandingOverloadsTest() {
        String nested = "api.expand(".repeat(12) + "api.value()" + ")".repeat(12);
        assertTimeout(Duration.ofSeconds(10), () ->
                error(BinderErrors.ArgumentInferenceLimit.code(), "let value: string = " + nested + ";"));
    }

    private void error(String expected, String script) {
        var diagnostics = getDiagnostics(Root.class, script);
        assertEquals(List.of(expected), diagnostics.stream().map(d -> d.code).toList(), script);
    }

    public static class Root {
        public static IntStorage ints;
        public static Api api;
    }

    public static class Api {
        public int calls;
        public int acceptNames(List<String> names) { return names.size(); }
        public int collection(Collection<String> names) { return names.size(); }
        public <T> T identity(T value) { return value; }
        public <T> T value() { calls++; return null; }
        public <T extends Number> T number() { return null; }
        public <K, V> Map<K, V> keyed(K key) { return Collections.singletonMap(key, null); }
        public <K> K firstKey(Map<K, ?> map) { return map.keySet().iterator().next(); }
        public <T> int pick(T a, T b, String c) { return 1; }
        public int pick(Object a, Object b, Object c) { return -1; }
        public <T> int pair(T a, T b) { return 2; }
        public int pair(CharSequence a, Object b) { return -1; }
        public <T> T expand(List<T> values) { return null; }
        public <T> T expand(Set<T> values) { return null; }
        public <T> T expand(Collection<List<T>> values) { return null; }
        public <T> T or(T value, T fallback) { return value == null ? fallback : value; }
        public <T> List<T> prepend(T first, List<T> rest) { return List.of(first); }
        public <T> List<T> combine(List<T> first, List<T> second) { return second; }
        public int existing(Object value) { return 1; }
        public int existing(String value) { return -1; }
        public int narrow(Collection<String> values) { return -1; }
        public int narrow(List<String> values) { return 2; }
        public int select(List<String> values) { return 3; }
        public int select(Set<Integer> values) { return 4; }
        public int choose(String value) { return 5; }
        public int choose(Integer value) { return -1; }
        public int callback(Function<String, String> fn) { return fn.apply("x").length(); }
        public <T, R> Function<T, R> makeFunction(Function<T, R> fn) { return fn; }
        public <T, R> List<R> map(List<T> values, Function<T, R> fn) { return values.stream().map(fn).toList(); }
        public int nullable(Integer n) { return n == null ? 7 : 0; }
        public List raw() { return List.of(); }
        public <T extends Number> List<T> numbers() { return List.of(); }
    }
}
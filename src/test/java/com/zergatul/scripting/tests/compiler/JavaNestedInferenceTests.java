package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.binding.BinderErrors;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.*;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collector;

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
    public void dependentBoundTargetsTest() {
        compile(Root.class, """
                import java.lang.Number;
                import java.util.*;
                let items = api.numberList(new ArrayList<>());
                let typed: ArrayList<Number> = items;
                items.add(42);
                ints.add(typed.get(0).intValue());
                let empty = api.numberList(List::of());
                let other = api.numberList(Collections::emptyList());
                let first: List<Number> = empty;
                let second: List<Number> = other;
                ints.add(first.size() + second.size());
                let narrower: List<int> = api.numberList(new ArrayList<>());
                narrower.add(3);
                ints.add(narrower.get(0));
                """).run();
        assertEquals(List.of(42, 0, 3), Root.ints.list);
    }

    @Test
    public void dependentBoundsWaitForSiblingAndCallbackResultsTest() {
        compile(Root.class, """
                import java.util.*;
                import java.util.stream.Collectors;
                let lengths = api.fill(new ArrayList<>(), api.makeFunction(x => x.length));
                ints.add(lengths.get(0));
                let names = List::of("one", "two");
                let generated = api.generate(new ArrayList<>(), () => names.stream().collect(Collectors::toList()));
                ints.add(generated.get(0).get(1).length);
                let collected = api.collectInto(new ArrayList<>(), Collectors::toList());
                ints.add(collected.get(0).get(0).length);
                """).run();
        assertEquals(List.of(4, 3, 2), Root.ints.list);
    }

    @Test
    public void rejectInvalidDependentBoundArgumentsTest() {
        error(BinderErrors.MethodInvalidArguments.code(), """
                import java.util.*;
                let items = api.numberList(new ArrayList<>());
                items.add("wrong");
                """);
        error(BinderErrors.InvalidTypeArgumentBound.code(), """
                import java.util.*;
                api.numberList(new ArrayList<string>());
                """);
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
    public void nestedCollectorsTest() {
        compile(Root.class, """
                import java.util.*;
                import java.util.stream.Collectors;
                let names = List::of("a", "bb", "cc");
                let groups = names.stream().collect(Collectors::groupingBy(api.length));
                ints.add(groups.get(2).get(1).length);
                let lengths = names.stream().collect(Collectors::toMap(api.identity, api.length));
                ints.add(lengths.get("a"));
                let copy = names.stream().collect(Collectors::toList());
                ints.add(copy.get(2).length);
                let all: Collection<string> = names.stream().collect(Collectors::toList());
                ints.add(all.size());
                let byLength = names.stream().collect(Collectors::groupingBy(x => x.length));
                ints.add(byLength.get(1).get(0).length);
                let typed: Map<int, List<string>> = names.stream().collect(Collectors::groupingBy(api.length));
                ints.add(typed.get(2).size());
                """).run();
        assertEquals(List.of(2, 1, 2, 3, 1, 2), Root.ints.list);
    }

    @Test
    public void downstreamCollectorsTest() {
        compile(Root.class, """
                import java.util.*;
                import java.util.stream.Collectors;
                let names = List::of("a", "bb", "cc");
                let lengths = names.stream().collect(Collectors::mapping(api.length, Collectors::toList()));
                ints.add(lengths.get(1));
                let all: Collection<int> = names.stream().collect(Collectors::mapping(api.length, Collectors::toList()));
                ints.add(all.iterator().next());
                let incremented = names.stream().collect(Collectors::mapping(x => x.length + 1, Collectors::toList()));
                ints.add(incremented.get(1));
                let groups = names.stream().collect(Collectors::groupingBy(
                        api.length, Collectors::mapping(api.identity, Collectors::toList())));
                ints.add(groups.get(2).get(1).length);
                let counts = names.stream().collect(Collectors::groupingBy(api.length, Collectors::counting()));
                if (counts.get(2) == 2L) { ints.add(counts.size()); }
                """).run();
        assertEquals(List.of(2, 1, 3, 2, 2), Root.ints.list);
    }

    @Test
    public void outerCollectorTargetsTest() {
        compile(Root.class, """
                import java.lang.Object;
                import java.util.*;
                import java.util.stream.Collectors;
                function size(values: List<Object>): int = values.size();
                let names = List::of("abc");
                let copy: List<Object> = List::copyOf(names.stream().collect(Collectors::toList()));
                let items: List<Object> = api.identity(names.stream().collect(Collectors::toList()));
                items.add(1);
                ints.add(copy.size());
                ints.add(items.size());
                ints.add(size(api.identity(names.stream().collect(Collectors::toList()))));
                let inferred = api.identity(names.stream().collect(Collectors::toList()));
                ints.add(inferred.get(0).length);
                let groups: Map<string, List<Object>> = api.identity(
                        names.stream().collect(Collectors::groupingBy(x => "k")));
                groups.get("k").add(2);
                ints.add(groups.get("k").size());
                let lists: Map<string, List<string>> = api.identity(
                        names.stream().collect(Collectors::toMap(x => "k", x => new ArrayList<>())));
                lists.get("k").add("ok");
                ints.add(lists.get("k").get(0).length);
                let empty: List<string> = api.identity(api.apply("abc", api.makeFunction(x => List::of())));
                ints.add(empty.size());
                """).run();
        assertEquals(List.of(1, 2, 1, 3, 2, 2, 0), Root.ints.list);
    }

    @Test
    public void collectorCaptureAcrossRetriesTest() {
        compile(Root.class, """
                import java.util.*;
                import java.util.stream.Collectors;
                let names = List::of("abc", "d", "e");
                let count = names.stream().collect(Collectors::collectingAndThen(
                        Collectors::groupingBy(api.length), groups => groups.size()));
                ints.add(count);
                let first = names.stream().collect(Collectors::collectingAndThen(
                        Collectors::toList(), items => items.get(0).length));
                ints.add(first);
                let groups = names.stream().collect(Collectors::groupingBy(api.length,
                        Collectors::collectingAndThen(Collectors::toList(), items => items.size())));
                ints.add(groups.get(1));
                """).run();
        assertEquals(List.of(2, 3, 2), Root.ints.list);
        // Two distinct calls must still have independent hidden accumulators.
        error(BinderErrors.MethodInvalidArguments.code(), """
                import java.util.stream.Collectors;
                api.sameAccumulator(Collectors::toList(), Collectors::toList(), "a");
                """);
    }

    @Test
    public void deepCollectorTargetsTest() {
        int depth = 6;
        String mapping = "Collectors::mapping(x => 1, ".repeat(depth) + "Collectors::toSet()" + ")".repeat(depth);
        compile(Root.class, """
                import java.util.*;
                import java.util.stream.Collectors;
                let names = List::of("abc");
                let values = names.stream().collect(%s);
                ints.add(values.iterator().next());
                let groups = names.stream().collect(Collectors::groupingBy(x => x.length,
                        Collectors::groupingBy(y => y.length, Collectors::groupingBy(z => z.length))));
                ints.add(groups.get(3).get(3).get(3).get(0).length);
                """.formatted(mapping)).run();
        assertEquals(List.of(1, 3), Root.ints.list);
    }

    @Test
    public void nestedCallbackTargetsTest() {
        compile(Root.class, """
                type Run = Java::%s;
                type Fn = Java::%s;
                let a = api.apply("abc", api.makeFunction(api.length));
                let b = new Run<>("abcd", (api.makeFunction(x => x.length)));
                let c = api.apply("ab", new Fn<>(api.length));
                ints.add(a + 1);
                ints.add(b.value + 1);
                ints.add(c + 1);
                """.formatted(Run.class.getName(), Fn.class.getName())).run();
        assertEquals(List.of(4, 5, 3), Root.ints.list);
    }

    @Test
    public void incompatibleNestedCallbacksTest() {
        error(BinderErrors.MethodInvalidArguments.code(), """
                import java.util.*;
                import java.util.stream.Collectors;
                let names = List::of("a").stream().collect(Collectors::toList());
                names.add(1);
                """);
        error(BinderErrors.MethodInvalidArguments.code(), """
                import java.util.*;
                import java.util.stream.Collectors;
                List::of(1).stream().collect(Collectors::groupingBy(api.length));
                """);
        error(BinderErrors.MethodInvalidArguments.code(), """
                import java.util.*;
                import java.util.stream.Collectors;
                let wrong: Map<int, List<int>> = List::of("a").stream().collect(Collectors::groupingBy(api.length));
                """);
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

    public static class Run<T, R> {
        public final R value;
        public Run(T item, Function<T, R> f) { value = f.apply(item); }
    }

    public static class Fn<T, R> implements Function<T, R> {
        private final Function<T, R> f;
        public Fn(Function<T, R> f) { this.f = f; }
        public R apply(T item) { return f.apply(item); }
    }

    public static class Api {
        public int calls;
        public int length(String value) { return value.length(); }
        public <T, R> R apply(T item, Function<T, R> f) { return f.apply(item); }
        public <T, A> void sameAccumulator(Collector<? super T, A, List<T>> a, Collector<? super T, A, List<T>> b, T item) {}
        public int acceptNames(List<String> names) { return names.size(); }
        public int collection(Collection<String> names) { return names.size(); }
        public <T> T identity(T value) { return value; }
        public <K extends Number, V extends List<K>> V numberList(V items) { return items; }
        public <T extends Number, C extends Collection<T>> C fill(C items, Function<String, T> f) {
            items.add(f.apply("four"));
            return items;
        }
        public <T, C extends Collection<T>> C generate(C items, Supplier<T> f) {
            items.add(f.get());
            return items;
        }
        public <T, C extends Collection<T>> C collectInto(C items, Collector<String, ?, T> collector) {
            items.add(List.of("ab").stream().collect(collector));
            return items;
        }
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
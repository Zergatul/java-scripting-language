package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.binding.BinderErrors;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.function.*;

import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.*;
import static org.junit.jupiter.api.Assertions.*;

public class JavaTargetInferenceTests {

    @BeforeEach
    public void setup() {
        Root.ints = new IntStorage();
        Root.api = new Api();
    }

    @Test
    public void jdkFactoriesTest() {
        compile(Root.class, """
                import java.util.*;
                static names: List<string> = Collections::emptyList();
                let scores: Map<string, List<int>> = Map::of();
                let order: Comparator<string> = Collections::reverseOrder();
                ints.add(names.size());
                ints.add(scores.size());
                ints.add(order.compare("a", "b"));
                names = (List::of());
                api.values = Collections::emptyList();
                ints.add(api.values.size());
                """).run();
        assertEquals(List.of(0, 0, 1, 0), Root.ints.list);
    }

    @Test
    public void returnAndInitializerTest() {
        compile(Root.class, """
                import java.util.*;
                type Names = List<string>;
                function empty(): Names = Collections::emptyList();
                function choose(flag: boolean): Names {
                    return flag ? List::of() : (Collections::emptyList());
                }
                let make: () => Names = () => Collections::emptyList();
                ints.add(empty().size());
                ints.add(choose(true).size());
                ints.add(make().size());
                let items = new string[] { api.value() };
                ints.add(items.length);
                """).run();
        assertEquals(List.of(0, 0, 0, 1), Root.ints.list);
    }

    @Test
    public void coalescingTargetsTest() {
        compile(Root.class, """
                import java.util.*;
                function empty(names: List<string>): List<string> = names ?? Collections::emptyList();
                let names: List<string> = null;
                let inferred = names ?? new ArrayList<>();
                inferred.add("abc");
                ints.add(inferred.get(0).length);
                let result: List<string> = api.value() ?? (names ?? new ArrayList<>());
                result.add("ab");
                ints.add(result.get(0).length);
                ints.add(empty(null).size());
                let current: ArrayList<string> = null;
                let sibling: List<string> = current ?? new LinkedList<>();
                sibling.add("x");
                ints.add(sibling.get(0).length);
                """).run();
        assertEquals(List.of(3, 2, 0, 1), Root.ints.list);
    }

    @Test
    public void preserveCompatibleFallbackTest() {
        compile(Root.class, """
                import java.util.*;
                let name: string = null;
                let number = name ?? api.port();
                ints.add(api.kind(number));
                ints.add(api.kind(name ?? api.port()));
                let raw: List = List::of(5);
                ints.add(api.kind(name ?? Collections::max(raw)));
                let current: ArrayList<string> = null;
                let other = current ?? api.linked();
                ints.add(api.kind(other));
                """).run();
        assertEquals(List.of(1, 1, 1, 1), Root.ints.list);
    }

    @Test
    public void coalescingParameterTest() {
        compile(Root.class, """
                import java.util.*;
                function size(names: List<string>): int = names.size();
                let current: ArrayList<string> = null;
                ints.add(size(current ?? new LinkedList<>()));
                ints.add(size(current ?? new LinkedList<string>()));
                ints.add(api.size(current ?? List::of()));
                ints.add(api.size(current ?? api.linked()));
                let indirect: List<string> = api.identity(current ?? new LinkedList<>());
                ints.add(indirect.size());
                let rows: ArrayList<string>[] = null;
                ints.add(api.replace(rows ?? [new LinkedList<>()]));
                """).run();
        assertEquals(List.of(0, 0, 0, 1, 0, 1), Root.ints.list);
    }

    @Test
    public void arrayLiteralBranchTest() {
        compile(Root.class, """
                import java.util.*;
                function count(items: int[]): int = items.length;
                ints.add(api.replace(null ?? [new ArrayList<string>()]));
                ints.add(api.replace(true ? [new ArrayList<string>()] : [new LinkedList<string>()]));
                ints.add(api.replace(false ? [new ArrayList<string>()] : [new ArrayList<string>()]));
                let rows: List<string>[] = null;
                let result = rows ?? [new ArrayList<string>()];
                ints.add(api.replace(result));
                let missing: int[] = null;
                let values: Java::java.lang.Object = missing ?? [];
                ints.add(api.kind(values));
                ints.add(count(([])) + count(true ? [] : []));
                """).run();
        assertEquals(List.of(1, 1, 1, 1, 1, 0), Root.ints.list);
    }

    @Test
    public void collectionTargetsTest() {
        compile(Root.class, """
                import java.util.*;
                function replace(rows: List<string>[]): int {
                    rows[0] = new LinkedList<>(List::of("abc"));
                    return rows[0].get(0).length;
                }
                let rows: List<string>[] = [new ArrayList<>(), Collections::emptyList()];
                rows[0].add("test");
                ints.add(rows[0].get(0).length);
                ints.add(replace([new ArrayList<>()]));
                ints.add(replace([new ArrayList<string>()]));
                let nested: List<string>[][] = [[], [List::of(), new ArrayList<>()]];
                nested[1][1].add("xy");
                ints.add(nested[1][1].get(0).length);
                let widened: long[] = [1, 2L];
                if (widened[0] == 1L) { ints.add(1); }
                """).run();
        assertEquals(List.of(4, 3, 3, 2, 1), Root.ints.list);
    }

    @Test
    public void nestedExpressionTargetsTest() {
        compile(Root.class, """
                import java.util.*;
                function size(names: List<string>): int = names.size();
                ints.add(size(null ?? new ArrayList<>()));
                let names: List<string> = api.identity(null ?? Collections::emptyList());
                let rows: List<string>[] = api.identity([new ArrayList<>()]);
                let more: List<string>[] = api.map(x => [Collections::emptyList()]);
                let values: List<string> = api.map(x => null ?? new ArrayList<>());
                ints.add(names.size() + rows[0].size() + more[0].size() + values.size());
                let nested: List<string> = api.identity(api.value() ?? List::of("abc"));
                let both: List<string> = api.map(x => api.value() ?? new ArrayList<>());
                let mixed: List<string>[] = api.identity([new ArrayList<>(), List::of("xy")]);
                ints.add(nested.get(0).length + both.size() + mixed[1].get(0).length);
                let array: List<string> = Arrays::asList([api.value()]);
                ints.add(array.size());
                """).run();
        assertEquals(List.of(0, 0, 5, 1), Root.ints.list);
    }

    @Test
    public void arrayFallbackTest() {
        compile(Root.class, """
                import java.util.*;
                let missing: List<string>[] = null;
                let rows = missing ?? [new ArrayList<>()];
                rows[0] = new LinkedList<>(List::of("abc"));
                ints.add(rows[0].get(0).length);
                missing ??= [];
                ints.add(missing.length);
                let values: string[] = [null, "x"];
                ints.add((values[0] ?? values[1]).length);
                """).run();
        assertEquals(List.of(3, 0, 1), Root.ints.list);
    }

    @Test
    public void invalidExpressionTargetsTest() {
        error(BinderErrors.BinaryOperatorNotDefined.code(), "let s: string = null ?? ints.add(1);");
        error(BinderErrors.BinaryOperatorNotDefined.code(), "let s: string = ints.add(1) ?? null;");
        error(BinderErrors.CannotImplicitlyConvert.code(), """
                import java.util.*;
                let names: List<string> = null;
                let raw: List = new ArrayList();
                let result: List<string> = names ?? raw;
                """);
        error(BinderErrors.CannotImplicitlyConvert.code(), """
                import java.util.*;
                let rows: List<string>[] = [List::of(), new ArrayList()];
                """);
        error(BinderErrors.CannotImplicitlyConvert.code(), """
                import java.util.*;
                let rows: List<string>[] = [new ArrayList<>(), List::of<int>()];
                """);
        error(BinderErrors.CannotInferCollectionExpressionTypes.code(), """
                import java.util.*;
                let rows = [new ArrayList<string>(), new LinkedList<string>()];
                """);
        for (String literal : List.of("[null]", "[[]]", "[x => x]", "[ints.add(1)]")) {
            error(BinderErrors.CannotInferCollectionElementType.code(), "let items = " + literal + ";");
        }
        error(BinderErrors.CannotInferCollectionExpressionTypes.code(), "api.identity([1, \"a\"]);");
        error(BinderErrors.CannotInferCollectionExpressionTypes.code(), "let items: Java::java.lang.Object = [1, \"a\"];");
    }

    @Test
    public void projectedResultTest() {
        compile(Root.class, """
                import java.util.*;
                let names: Collection<string> = Collections::emptyList();
                let map: Map<string, List<int>> = api.table();
                map.put("a", List::of(42));
                ints.add(map.get("a").get(0));
                ints.add(names.size());
                """).run();
        assertEquals(List.of(42, 0), Root.ints.list);
    }

    @Test
    public void missingArgumentsTest() {
        compile(Root.class, """
                import java.util.*;
                let map: Map<string, int> = Collections::singletonMap("a", null);
                if (map.get("a") == null) { ints.add(1); }
                let value: string = api.value();
                let array: string[] = api.array();
                let arrays: List<int[]> = Collections::emptyList();
                if (value == null) { ints.add(arrays.size()); }
                let number: long = api.identity(11);
                if (number == 11L) { ints.add(2); }
                """).run();
        assertEquals(List.of(1, 0, 2), Root.ints.list);
        assertThrows(NullPointerException.class, compile(Root.class, "let n: int = api.value();")::run);
    }

    @Test
    public void lambdaInputsTest() {
        compile(Root.class, """
                import java.util.*;
                let names: List<string> = api.apply(x => x == null ? 0 : x.length, n => ints.add(n + 1));
                let values: List<int> = Collections::singletonList(null);
                if (values.get(0) == null) { ints.add(names.size()); }
                """).run();
        assertEquals(List.of(1, 0), Root.ints.list);
    }

    @Test
    public void fieldTargetsTest() {
        compile(Root.class, """
                import java.util.*;
                api.producer = Collections::emptyList();
                api.consumer = Collections::emptyList();
                api.sink.value = Collections::emptyList();
                """).run();
        assertEquals(List.of(), Root.api.producer);
        assertEquals(List.of(), Root.api.consumer);
        assertEquals(List.of(), Root.api.sink.value);
    }

    @Test
    public void baseAndImplicitReceiverTest() {
        compile(Root.class, """
                import java.util.*;
                class Child : Java::%s {
                    names(): List<string> = base.copy(null);
                    numbersList(): List<int> = numbers();
                }
                let child = new Child();
                ints.add(child.names().size());
                ints.add(child.numbersList().size());
                """.formatted(Api.class.getName())).run();
        assertEquals(List.of(0, 0), Root.ints.list);
    }

    @Test
    public void overloadedLambdaTest() {
        compile(Root.class, """
                import java.util.Collections;
                ints.add(api.choose(() => Collections::emptyList()));
                ints.add(api.choose(() => { return Collections::emptyList(); }));
                """).run();
        assertEquals(List.of(0, 0), Root.ints.list);
    }

    @Test
    public void nestedFactoryTest() {
        compile(Root.class, """
                import java.util.*;
                let names: List<string> = api.nest(x => List::of());
                let raw = api.nest(x => List::of());
                ints.add(names.size() + raw.size());
                """).run();
        assertEquals(List.of(0), Root.ints.list);
        error(BinderErrors.CannotImplicitlyConvert.code(), """
                import java.util.*;
                let raw = api.nest(x => List::of());
                let names: List<string> = raw;
                """);
    }

    @Test
    public void preferExistingOverloadTest() {
        compile(Root.class, """
                ints.add(api.select(() => api.value()));
                ints.add(api.reverse(() => api.value()));
                ints.add(api.supply(() => api.value()));
                ints.add(api.transform(x => api.value()));
                ints.add(api.transform(x => { return api.value(); }));
                """).run();
        assertEquals(List.of(1, 2, 3, 4, 4), Root.ints.list);
    }

    @Test
    public void ambiguousTargetsTest() {
        error(BinderErrors.AmbiguousLambdaTarget.code(), "api.ambiguous(() => api.value());");
        compile(Root.class, "ints.add(api.ambiguous(() => api.value<string>()));").run();
        assertEquals(List.of(1), Root.ints.list);
    }

    @Test
    public void nestedLambdaTrialsTest() {
        // Every inner lambda depends on parameters recreated by outer
        // trials. Rebinding each subtree on every retry is exponential.
        int depth = 16;
        StringJoiner sum = new StringJoiner(" + ");
        for (int i = 0; i < depth; i++) {
            sum.add("x" + i);
        }
        String valid = "api.keep(" + sum + ")";
        String invalid = "missing + " + sum;
        for (int i = depth - 1; i >= 0; i--) {
            valid = "api.nest(x" + i + " => " + valid + ")";
            invalid = "api.map(x" + i + " => " + invalid + ")";
        }
        String init = "let names: Java::java.util.List<string> = " + valid + "; ints.add(names.size());";
        String broken = "let names = " + invalid + ";";
        assertTimeout(Duration.ofSeconds(10), () -> {
            compile(Root.class, init).run();
            error(BinderErrors.NameDoesNotExist.code(), broken);
        });
        assertEquals(List.of(0), Root.ints.list);
    }

    @Test
    public void conditionalAndWildcardTargetsTest() {
        compile(Root.class, """
                import java.util.*;
                function names(flag: boolean): Collection<string> = flag ? List::of() : Set::of();
                ints.add(names(true).size());
                ints.add(names(false).size());
                api.producer = api.produce();
                api.producer = false ? List::of() : List::of(1);
                api.box = api.boxed();
                api.tableView = api.sortedValues();
                """).run();
        assertEquals(List.of(0, 0), Root.ints.list);
        assertEquals(List.of(1), Root.api.producer);
        assertNotNull(Root.api.box);
        assertEquals(Map.of(), Root.api.tableView);
        error(BinderErrors.MethodInvalidArguments.code(), """
                api.sortedValuesWithKey("key").put("key", 1);
                """);
    }

    @Test
    public void asyncReturnsTest() {
        compileAsync(Root.class, """
                import java.util.*;
                async function first(): List<int> = List::of();
                async function second(): List<int> { return Collections::emptyList(); }
                let a = await first();
                let b = await second();
                ints.add(a.size() + b.size());
                """).run().join();
        assertEquals(List.of(0), Root.ints.list);
    }

    @Test
    public void invalidTargetsTest() {
        error(BinderErrors.CannotImplicitlyConvert.code(), """
                import java.util.*;
                let names: List<string> = Collections::emptyList<int>();
                """);
        error(BinderErrors.CannotImplicitlyConvert.code(), """
                import java.util.*;
                let names: List<string> = Collections::singletonList(1);
                """);
        error(BinderErrors.CannotImplicitlyConvert.code(), "let a: int[] = api.array();");
        error(BinderErrors.InvalidTypeArgumentBound.code(), """
                import java.util.*;
                let values: List<string> = api.numbers();
                """);
        error(BinderErrors.MethodInvalidArguments.code(), """
                import java.util.*;
                let names: List<string> = api.copy(new ArrayList());
                """);
        error(BinderErrors.CannotImplicitlyConvert.code(), """
                import java.util.*;
                let raw = Collections::emptyList();
                let names: List<string> = raw;
                """);
    }

    private void error(String expected, String script) {
        var diagnostics = getDiagnostics(Root.class, script);
        assertEquals(List.of(expected), diagnostics.stream().map(d -> d.code).toList(), script);
    }

    public static class Root {
        public static IntStorage ints;
        public static Api api;
    }

    public static class Table<V, K> extends HashMap<K, List<V>> {}

    public static class Box<T> {
        public T value;
    }

    public static class Api {
        public List<Integer> values;
        public List<? extends Number> producer;
        public List<? super String> consumer;
        public Box<? super List<String>> sink = new Box<Object>();

        public Box<? super ArrayList<String>> box;
        public Map<String, ?> tableView;

        public <T> List<? extends T> produce() { return List.of(); }
        public <T> Box<List<T>> boxed() { return new Box<>(); }
        public <K, V extends Comparable<V>> Map<K, V> sortedValues() { return new HashMap<>(); }
        public <K, V extends Comparable<V>> Map<K, V> sortedValuesWithKey(K key) { return new HashMap<>(); }

        public int select(Supplier<Object> s) { return 1; }
        public int select(Callable<Integer> s) { return -1; }
        public int reverse(Callable<Integer> s) { return -1; }
        public int reverse(Supplier<Object> s) { return 2; }
        public <R> int supply(Supplier<R> s) { return 3; }
        public int supply(IntSupplier s) { return s.getAsInt(); }
        public <R> int transform(Function<String, R> f) { return 4; }
        public int transform(ToIntFunction<String> f) { return f.applyAsInt("x"); }
        public int ambiguous(Supplier<String> s) { return 1; }
        public int ambiguous(Callable<Integer> s) { return 2; }

        public <T> List<T> nest(Function<Integer, List<T>> f) { return f.apply(1); }
        public <T> List<T> nest(BooleanSupplier f) { return List.of(); }
        public <T> List<T> keep(int value) { return List.of(); }
        public <R> R map(Function<Integer, R> f) { return f.apply(1); }

        public int choose(Supplier<List<String>> supplier) { return supplier.get().size(); }
        public int choose(Runnable action) { return -1; }
        public <V, K> Table<V, K> table() { return new Table<>(); }
        public <T> T value() { return null; }
        @SuppressWarnings("unchecked")
        public <T> T port() { return (T) Integer.valueOf(25565); }
        @SuppressWarnings("unchecked")
        public <T> T linked() { return (T) new LinkedList<>(List.of("x")); }
        public int kind(Object value) { return 1; }
        public int kind(String value) { return 2; }
        public int size(List<String> names) { return names.size(); }
        public int replace(List<String>[] rows) {
            rows[0] = new LinkedList<>(List.of("x"));
            return rows[0].size();
        }
        public <T> T[] array() { return null; }
        public <T> T identity(T value) { return value; }
        public <T extends Number> List<T> numbers() { return List.of(); }
        public <T> List<T> copy(List<T> values) { return values == null ? List.of() : values; }
        public <T, U> List<T> apply(Function<T, U> f, Consumer<U> consume) {
            consume.accept(f.apply(null));
            return List.of();
        }
    }
}
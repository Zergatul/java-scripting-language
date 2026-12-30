package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.binding.BinderErrors;
import com.zergatul.scripting.parser.ParserErrors;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.RandomAccess;
import java.util.concurrent.Callable;
import java.util.function.Function;
import java.util.function.Supplier;

import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.*;
import static org.junit.jupiter.api.Assertions.*;

public class JavaDiamondTests {

    @BeforeEach
    public void setup() {
        Root.ints = new IntStorage();
        Root.api = new Api();
    }

    @Test
    public void projectedTargetTest() {
        compile(Root.class, """
                import java.util.*;
                type Scores = Map<string, int>;
                let scores: Scores = new HashMap<>();
                scores.put("a", 41);
                if (scores.get("b") == null) {
                    ints.add(scores.get("a") + 1);
                }
                let groups: Collection<Scores> = new Java::java.util.ArrayList<>(2);
                groups.add(scores);
                ints.add(groups.iterator().next().get("a"));
                """).run();
        assertEquals(List.of(42, 41), Root.ints.list);
    }

    @Test
    public void constructorEvidenceTest() {
        compile(Root.class, """
                import java.util.*;
                type Items = ArrayList;
                let names = new Items<>(List::of("one"));
                ints.add(names.get(0).length);
                let map = new HashMap<>(Map::of("key", names));
                ints.add(map.get("key").get(0).length);
                let objects: List<Java::java.lang.Object> = new ArrayList<>(names);
                objects.add(42);
                ints.add(objects.size());
                """).run();
        assertEquals(List.of(3, 3, 2), Root.ints.list);
    }

    @Test
    public void nestedTargetsTest() {
        compile(Root.class, """
                import java.util.*;
                function empty(): List<string> = new ArrayList<>(List::of());
                let make: () => List<string> = () => new ArrayList<>();
                let names: List<string> = true ? new ArrayList<>(new ArrayList<>()) : make();
                names = new LinkedList<>();
                names.add("test");
                ints.add(names.get(0).length);
                ints.add(api.size(new ArrayList<>()));
                ints.add(empty().size());
                let groups: List<List<string>> = List::of(new ArrayList<>());
                groups.get(0).add("abc");
                ints.add(groups.get(0).get(0).length);
                """).run();
        assertEquals(List.of(4, 0, 0, 3), Root.ints.list);
    }

    @Test
    public void defaultArgumentTest() {
        compile(Root.class, """
                import java.util.*;
                let items = new ArrayList<>();
                items.add("one");
                items.add(2);
                let objects: List<Java::java.lang.Object> = items;
                ints.add(objects.size());
                """).run();
        assertEquals(List.of(2), Root.ints.list);
        error(BinderErrors.CannotImplicitlyConvert.code(),
                "import java.util.*; let items = new ArrayList<>(); let names: List<string> = items;");
        error(BinderErrors.CannotImplicitlyConvert.code(),
                "import java.util.*; let names: List<string> = new ArrayList();");
    }

    @Test
    public void genericConstructorAndLambdaTest() {
        compile(Root.class, """
                type Box = Java::%s;
                let box = new Box<>(() => "abc", 1);
                ints.add(box.get().length);
                let numbers: Box<int> = new Box<>(() => 2, 3);
                ints.add(numbers.get() + 2);
                """.formatted(Box.class.getName())).run();
        assertEquals(List.of(3, 4), Root.ints.list);
        error(BinderErrors.InvalidTypeArgumentBound.code(),
                "new Java::%s<>(() => 1, \"bad\");".formatted(Box.class.getName()));
    }

    @Test
    public void customTypeTest() {
        compileWithCustomType(Root.class, JavaGenericMemberTests.Custom.class, """
                let box = new Custom<>("hello");
                ints.add(box.item.length);
                let other: Custom<int> = new Custom<>(42);
                ints.add(other.item);
                """).run();
        assertEquals(List.of(5, 42), Root.ints.list);
    }

    @Test
    public void classBoundsTest() {
        compile(Root.class, """
                type Numbers = Java::%s;
                let numbers = new Numbers<>();
                numbers.add(42);
                ints.add(numbers.get(0).intValue());
                let copy = new Numbers<>(numbers.get(0));
                ints.add(copy.size());
                """.formatted(Numbers.class.getName())).run();
        assertEquals(List.of(42, 1), Root.ints.list);
        error(BinderErrors.InvalidTypeArgumentBound.code(),
                "new Java::%s<>(\"bad\");".formatted(Numbers.class.getName()));
    }

    @Test
    public void siblingFallbackTest() {
        compile(Root.class, """
                import java.util.*;
                type Pair = Java::%s;
                new Pair<>(List::of(), Set::of("a"));
                new Pair<>(new ArrayList<>(), new LinkedList<string>());
                new Pair<>(new HashMap<>(), new TreeMap<string, int>());
                new Pair<>(List::of(), Set::of("a"), "other");
                let pair: Pair<Collection<string>> = new Pair<>(new ArrayList<>(), new HashSet<>());
                pair.first.add("a");
                ints.add(pair.first.size());
                """.formatted(Pair.class.getName())).run();
        assertEquals(List.of(1), Root.ints.list);
    }

    @Test
    public void wildcardTargetTest() {
        compile(Root.class, """
                import java.util.*;
                type Chain = Java::%s;
                type Holder = Java::%s;
                type Box = Java::%s;
                api.chain = new Chain<>(() => 1, x => x + 1);
                api.box = new Box<>(() => api.number(), 1);
                api.holder = new Holder<>(List::of());
                """.formatted(Chain.class.getName(), Holder.class.getName(), Box.class.getName())).run();
        assertEquals(2, Root.api.chain.result);
        assertEquals(42, Root.api.box.get());
        assertEquals(List.of(), Root.api.holder.value);
    }

    @Test
    public void multipleBoundsTest() {
        compile(Root.class, """
                type Numbers = Java::%s;
                type Lists = Java::%s;
                let numbers = new Numbers<>();
                ints.add(numbers.size());
                let lists = new Lists<>("name");
                ints.add(lists.size());
                let known: Numbers<int> = new Numbers<>();
                known.add(42);
                ints.add(known.get(0));
                """.formatted(ComparableNumbers.class.getName(), RandomLists.class.getName())).run();
        assertEquals(List.of(0, 0, 42), Root.ints.list);
        error(BinderErrors.InvalidTypeArgumentBound.code(),
                "new Java::%s<>(api.number());".formatted(ComparableNumbers.class.getName()));
    }

    @Test
    public void overloadsTest() {
        compile(Root.class, """
                type Choice = Java::%s;
                ints.add(new Choice<>("text").selected);
                ints.add(new Choice<>(() => "text").selected);
                ints.add(new Choice<>(() => 1).selected);
                ints.add(new Choice("text").selected);
                ints.add(new Choice<int>(() => "text").selected);
                """.formatted(Choice.class.getName())).run();
        assertEquals(List.of(2, 3, 4, 2, 3), Root.ints.list);
    }

    @Test
    public void explicitConstructorOverloadsTest() {
        compile(Root.class, """
                type Action = Java::%s;
                ints.add(new Action(() => api.number()).selected);
                """.formatted(Action.class.getName())).run();
        assertEquals(List.of(1), Root.ints.list);
        error(BinderErrors.AmbiguousArgumentTarget.code(),
                "new Java::%s(() => Java::java.util.Collections::emptyList());".formatted(Ambiguous.class.getName()));
    }

    @Test
    public void shadowedConstructorParameterTest() {
        compile(Root.class, """
                import java.util.*;
                type Rows = Java::%s;
                let rows: List<List<string>> = new Rows<>(42);
                rows.add(List::of("abc"));
                ints.add(rows.get(0).get(0).length);
                """.formatted(Rows.class.getName())).run();
        assertEquals(List.of(3), Root.ints.list);
        error(BinderErrors.InvalidTypeArgumentBound.code(),
                "new Java::%s<>(\"bad\");".formatted(Rows.class.getName()));
    }

    @Test
    public void invalidDiamondTest() {
        error(BinderErrors.NotGenericType.code(), "new Java::java.util.Date<>();");
        error(BinderErrors.NotGenericType.code(), "type L = Java::java.util.ArrayList<string>; new L<>();");
        error(BinderErrors.ConstructorInvalidArguments.code(),
                "import java.util.*; let names: List<string> = new ArrayList<>(List::of(1));");
        error(ParserErrors.TypeExpected.code(), "import java.util.*; let names: List<>;");
        error(ParserErrors.TypeExpected.code(), "import java.util.*; let items = new List<>[1];");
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
        public Chain<? extends Number, ? extends Number> chain;
        public Box<? super Integer> box;
        public Holder<? super ArrayList<String>> holder;

        public Number number() { return 42; }
        public int size(List<String> names) { return names.size(); }
    }

    public static class Rows<T> extends ArrayList<List<T>> {
        public <T extends Number> Rows(T value) {}
    }

    public static class Action {
        public final int selected;

        public Action(Runnable action) { selected = 0; }
        public Action(Callable<Number> action) { selected = 1; }
    }

    public static class Ambiguous {
        public Ambiguous(Supplier<List<String>> supplier) {}
        public Ambiguous(Callable<List<Integer>> callable) {}
    }

    public static class Pair<T> {
        public final T first;

        public Pair(T first, T second) { this.first = first; }
        public <U extends T> Pair(T first, T second, U third) { this.first = first; }
    }

    public static class Chain<T, R> {
        public final R result;

        public Chain(Supplier<T> source, Function<T, R> function) { result = function.apply(source.get()); }
    }

    public static class Holder<T> {
        public final T value;

        public Holder(T value) { this.value = value; }
    }

    public static class ComparableNumbers<T extends Number & Comparable<T>> extends ArrayList<T> {
        public ComparableNumbers() {}
        public ComparableNumbers(T value) { add(value); }
    }

    public static class RandomLists<T extends List<String> & RandomAccess> extends ArrayList<T> {
        public RandomLists(String name) {}
    }

    public static class Numbers<T extends Number> extends ArrayList<T> {
        public Numbers() {}
        public Numbers(T value) { add(value); }
    }

    public static class Choice<T> {
        public final int selected;

        public Choice(T value) { selected = 1; }
        public Choice(String value) { selected = 2; }
        public Choice(Supplier<String> value) { selected = 3; }
        public Choice(Callable<Integer> value) { selected = 4; }
    }

    public static class Box<T> {
        private final T value;

        public <N extends Number> Box(Supplier<? extends T> supplier, N number) {
            value = supplier.get();
        }

        public T get() { return value; }
    }
}
package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.binding.BinderErrors;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.*;
import static org.junit.jupiter.api.Assertions.*;

public class JavaGenericConstructorTests {

    @BeforeEach
    public void setup() {
        Root.ints = new IntStorage();
    }

    @Test
    public void ownerBoundTest() {
        String prefix = "type Pair = Java::%s; ".formatted(JavaDiamondTests.Pair.class.getName());
        compile(Root.class, prefix + """
                type Names = Pair<string>;
                ints.add(new Names("abc", "b", "c").first.length);
                new Pair<string>("a", "b", null);
                new Pair("a", "b", 1);
                """).run();
        assertEquals(List.of(3), Root.ints.list);
        error(BinderErrors.InvalidTypeArgumentBound.code(), prefix + """
                new Pair<string>("a", "b", 1);
                """);
        error(BinderErrors.InvalidTypeArgumentBound.code(), prefix + """
                let pair: Pair<string> = new Pair<>("a", "b", 1);
                """);
        error(BinderErrors.InvalidTypeArgumentBound.code(), prefix + """
                class Child : Pair<string> { constructor() : base("a", "b", 1) {} }
                """);
    }

    @Test
    public void rawOwnerTest() {
        compile(Root.class, """
                import java.util.*;
                type Numbers = Java::%s;
                type Box = Java::%s;
                class Child : Numbers { constructor() : base(1, 2L) {} }
                ints.add(new Numbers(1, 2L).value.intValue());
                ints.add(new Child().value.intValue());
                new Box(List::of(1), List::of("a"));
                """.formatted(Numbers.class.getName(), Box.class.getName())).run();
        assertEquals(List.of(1, 1), Root.ints.list);
    }

    @Test
    public void nestedArgumentBoundTest() {
        String prefix = "import java.util.*; type Box = Java::%s; type Supplied = Java::%s; "
                .formatted(Box.class.getName(), Supplied.class.getName());
        compile(Root.class, prefix + """
                class Child : Box<List<string>> { constructor() : base(List::of()) {} }
                ints.add(new Child().value.size());
                ints.add(new Box<List<string>>(List::of()).value.size());
                let list = new Box<List<string>>(new ArrayList<>()).value;
                list.add("abc");
                ints.add(list.get(0).length);
                let empty = new Box<Optional<string>>(Optional::empty()).value;
                ints.add(empty.orElse("abc").length);
                ints.add(new Supplied<List<string>>(() => new ArrayList<>()).value.size());
                ints.add(new Supplied<List<string>>(() => List::of()).value.size());
                let box: Box<List<string>> = new Box<>(List::of());
                let supplied: Supplied<List<string>> = new Supplied<>(() => new ArrayList<>());
                ints.add(box.value.size() + supplied.value.size());
                ints.add(new Box<string>(List::of(), "xyz", text => text.toUpper()).value.length);
                """).run();
        assertEquals(List.of(0, 0, 3, 3, 0, 0, 0, 3), Root.ints.list);
        error(BinderErrors.InvalidTypeArgumentBound.code(), prefix + """
                new Box<List<string>>(List::of(1));
                """);
        error(BinderErrors.InvalidTypeArgumentBound.code(), prefix + """
                new Supplied<List<string>>(() => List::of(1));
                """);
    }

    @Test
    public void protectedBaseTest() {
        String prefix = "type Parent = Java::%s; ".formatted(Parent.class.getName());
        compile(Root.class, prefix + """
                class Child : Parent<string> {
                    constructor(text: string) : base(() => text) {}
                }
                ints.add(new Child("abc").value.length);
                """).run();
        assertEquals(List.of(3), Root.ints.list);
        error(BinderErrors.InvalidTypeArgumentBound.code(), prefix + """
                class Child : Parent<string> { constructor() : base(() => 1) {} }
                """);
        error(BinderErrors.NoOverloadedConstructors.code(), prefix + "new Parent<string>(() => 1);");
    }

    @Test
    public void nonGenericOwnerTest() {
        String prefix = "import java.util.*; type Size = Java::%s; ".formatted(Size.class.getName());
        compile(Root.class, prefix + """
                ints.add(new Size("abc", x => x.length).value);
                ints.add(new Size(List::of(), List::of("xyz")).value);
                """).run();
        assertEquals(List.of(3, 1), Root.ints.list);
        error(BinderErrors.ConstructorInvalidArguments.code(), prefix + """
                new Size(List::of(1), List::of("a"));
                """);
        error(BinderErrors.NoOverloadedConstructors.code(), prefix + "new Size(1);");
    }

    @Test
    public void commonOwnerBoundTest() {
        String prefix = "import java.lang.Number; type Choice = Java::%s; type Numbers = Java::%s; "
                .formatted(Choice.class.getName(), Numbers.class.getName());
        compile(Root.class, prefix + """
                ints.add(new Choice<Number>(1, 2L).selected);
                let choice: Choice<Number> = new Choice<>(2L, 1);
                ints.add(choice.selected);
                ints.add(new Numbers<Number>(1, 2L).value.intValue());
                """).run();
        assertEquals(List.of(3, 3, 1), Root.ints.list);
        error(BinderErrors.InvalidTypeArgumentBound.code(), prefix + """
                new Choice<Number>(1, "text");
                """);
    }

    @Test
    public void overloadAndShadowingTest() {
        compile(Root.class, """
                type Choice = Java::%s;
                type Rows = Java::%s;
                ints.add(new Choice<string>("text").selected);
                ints.add(new Choice<string>(1).selected);
                let rows = new Rows<string>(1);
                rows.add(Java::java.util.List::of("abc"));
                ints.add(rows.get(0).get(0).length);
                """.formatted(Choice.class.getName(), JavaDiamondTests.Rows.class.getName())).run();
        assertEquals(List.of(1, 2, 3), Root.ints.list);
    }

    private void error(String expected, String script) {
        var diagnostics = getDiagnostics(Root.class, script);
        assertEquals(List.of(expected), diagnostics.stream().map(d -> d.code).toList(), script);
    }

    public static class Root {
        public static IntStorage ints;
    }

    public static class Parent<T> {
        public final T value;

        protected <U extends T> Parent(Supplier<U> supplier) { value = supplier.get(); }
    }

    public static class Numbers<T extends Number> {
        public final T value;

        public <V extends T, U extends V> Numbers(U first, U second) { value = first; }
    }

    public static class Box<T> {
        public final T value;

        public <U extends T> Box(U value) { this.value = value; }
        public <U> Box(List<U> first, List<U> second) { value = null; }
        public <U extends List<T>, V> Box(U list, V item, Function<V, T> fallback) {
            value = list.isEmpty() ? fallback.apply(item) : list.get(0);
        }
    }

    public static class Supplied<T> extends Parent<T> {
        public <U extends T> Supplied(Supplier<U> supplier) { super(supplier); }
    }

    public static class Size {
        public final int value;

        public <U> Size(U item, Function<U, Integer> function) { value = function.apply(item); }
        public <U> Size(List<U> first, List<U> second) { value = first.size() + second.size(); }
    }

    public static class Choice<T> {
        public final int selected;

        public <U extends Comparable<T>> Choice(U value) { selected = 1; }
        public Choice(Object value) { selected = 2; }
        public <U extends T> Choice(U first, U second) { selected = 3; }
    }
}
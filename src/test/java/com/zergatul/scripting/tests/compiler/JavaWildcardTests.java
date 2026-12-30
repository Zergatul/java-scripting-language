package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.Getter;
import com.zergatul.scripting.IndexGetter;
import com.zergatul.scripting.IndexSetter;
import com.zergatul.scripting.Setter;
import com.zergatul.scripting.binding.BinderErrors;
import com.zergatul.scripting.tests.compiler.helpers.StringStorage;
import com.zergatul.scripting.type.CustomType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.*;

import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.*;
import static org.junit.jupiter.api.Assertions.*;

public class JavaWildcardTests {

    @BeforeEach
    public void setup() {
        Root.api = new Api();
        Root.strings = new StringStorage();
    }

    @Test
    public void upperAndLowerBoundsTest() {
        compile(Root.class, """
                api.readText(api.producer);
                api.readText(api.producer.subList(0, 1));
                api.writeText(api.consumer);
                api.writeText(api.consumer.subList(0, 0));
                api.consumer.add("direct");
                api.producer.add(null);
                api.any.add(null);
                strings.add(api.producer.get(0).toUpper());
                """).run();
        assertEquals(List.of("one", "one", "ONE"), Root.strings.list);
        assertEquals(List.of("added", "added", "direct"), Root.api.consumer);
        assertNull(Root.api.producer.get(1));
        for (String code : List.of("api.readText(api.consumer);", "api.writeText(api.producer);",
                "api.producer.add(1);", "api.producer.add(\"two\");", "api.any.add(1);",
                "api.consumer.add(1);", "api.writeText(api.any);")) {
            invalidCall(code);
        }
    }

    @Test
    public void boxedLowerBoundTest() {
        compile(Root.class, """
                api.scores.add(42);
                api.scores.add(null);
                let first: Java::java.lang.Object = api.scores.get(0);
                strings.add(first.toString());
                """).run();
        assertEquals(Arrays.asList(42, null), Root.api.scores);
        assertEquals(List.of("42"), Root.strings.list);
        invalidCall("api.scores.add(2.5);");
        assertEquals(BinderErrors.CannotImplicitlyConvert.code(),
                getDiagnostics(Root.class, "let n: int = api.scores.get(0);").getFirst().code);
    }

    @Test
    public void nestedWildcardsTest() {
        compile(Root.class, """
                import java.util.*;
                let rows = new ArrayList<List<string>>();
                let row = new ArrayList<string>();
                row.add("nested");
                rows.add(row);
                api.readRows(rows);
                api.readRows(api.rows);
                api.readAny(new ArrayList());
                """).run();
        assertEquals(List.of("nested", "row"), Root.strings.list);
        invalidCall("api.readRows(new Java::java.util.ArrayList<Java::java.util.List<int>>());");
        invalidCall("api.invariantRows(new Java::java.util.ArrayList<Java::java.util.List<string>>());");
        invalidCall("api.readText(new Java::java.util.ArrayList());");
        invalidCall("api.writeText(new Java::java.util.ArrayList());");
    }

    @Test
    public void substitutedBoundsTest() {
        compile(Root.class, """
                api.readBounded(api.bounded);
                strings.add(api.bounded.get().get(0).toUpper());
                strings.add(api.dependent.get().toUpper());
                strings.add(api.dependent.value.toUpper());
                """).run();
        assertEquals(List.of("bound", "BOUND", "DEPENDENT", "DEPENDENT"), Root.strings.list);
        invalidCall("api.dependent.set(\"unsafe\");");
        invalidCall("api.bounded.get().add(42);");
    }

    @Test
    public void recursiveBoundsTest() {
        compile(Root.class, """
                api.readComparable(api.recursive.get());
                strings.add(api.recursive.get().toString());
                """).run();
        assertEquals(List.of("recursive", "recursive"), Root.strings.list);
        invalidCall("api.recursive.get().compareTo(1);");
    }

    @Test
    public void recursiveWildcardAndEqualBoundsTest() {
        compile(Root.class, """
                import java.util.*;
                import java.lang.Number;
                api.readComparable(api.overlap.get());
                let values: List<Number> = api.exact;
                values.add(42);
                api.acceptExact(api.exact);
                """).run();
        assertEquals(List.of("1"), Root.strings.list);
        assertEquals(List.of(42), Root.api.exact);
        invalidCall("api.acceptExact(api.partial);");
        invalidCall("api.readNumberComparison(api.lowerComparison);");
    }

    @Test
    public void intersectionBoundsTest() {
        compile(Root.class, """
                strings.add(api.intersection.get().name);
                strings.add(api.intersection.get().label());
                strings.add(api.extra.get().name);
                strings.add(api.extra.get().label());
                api.readLabel(api.extra.get());
                api.readEntry(api.intersection.get());
                """).run();
        assertEquals(List.of("entry", "label", "entry", "label", "label", "entry"), Root.strings.list);
    }

    @Test
    public void fieldWriteTest() {
        compile(Root.class, """
                api.lower.value = "write";
                strings.add(api.lower.value.toString());
                api.upper.value = null;
                api.unknown.value = null;
                """).run();
        assertEquals(List.of("write"), Root.strings.list);
        assertNull(Root.api.upper.value);
        assertNull(Root.api.unknown.value);
        for (String code : List.of("api.lower.value = 1;", "api.upper.value = \"unsafe\";", "api.unknown.value = 1;")) {
            assertEquals(BinderErrors.CannotImplicitlyConvert.code(), getDiagnostics(Root.class, code).getFirst().code, code);
        }
    }

    @Test
    public void customPropertyAndIndexTest() {
        compileWithCustomType(Root.class, Cell.class, """
                api.cell.value = "one";
                strings.add(api.cell[0].toString());
                api.cell[0] = "two";
                strings.add(api.cell.value.toString());
                api.readOnly[0] = null;
                api.readOnly.value = null;
                """).run();
        assertEquals(List.of("one", "two"), Root.strings.list);
        for (String code : List.of("api.cell.value = 1;", "api.cell[0] = 1;", "api.readOnly[0] = \"unsafe\";")) {
            assertEquals(BinderErrors.CannotImplicitlyConvert.code(), getDiagnostics(Root.class, code, Cell.class).getFirst().code, code);
        }
    }

    @Test
    public void callbackCaptureTest() {
        compile(Root.class, """
                api.transform(s => s.toUpper());
                api.producer.forEach(s => strings.add(s.toUpper()));
                api.consumer.forEach(s => strings.add(s.toString()));
                api.producer.replaceAll(s => s);
                api.producer.replaceAll(s => null);
                """).run();
        assertEquals(List.of("TEXT", "ONE"), Root.strings.list);
        assertNull(Root.api.producer.getFirst());
        assertFalse(getDiagnostics(Root.class, "api.producer.replaceAll(s => \"unsafe\");").isEmpty());
    }

    @Test
    public void freshCaptureForEachReceiverTest() {
        invalidCall("""
                let items = api.any;
                let previous = items.subList(0, 0);
                items = api.producer;
                items.addAll(previous);
                """);
        invalidCall("""
                let before = api.any.subList(0, 0);
                api.producer.addAll(before);
                """);
        compile(Root.class, """
                let items = api.consumer;
                items.addAll(api.producer);
                api.readText(api.producer.subList(0, 1));
                """).run();
        assertEquals(List.of("one"), Root.api.consumer);
    }

    @Test
    public void nestedLambdaTargetTest() {
        compile(Root.class, """
                api.visitRows(row => strings.add(row.get(0).toUpper()));
                api.supplyRow(() => new Java::java.util.ArrayList<string>());
                """).run();
        assertEquals(List.of("LAMBDA"), Root.strings.list);
    }

    @Test
    public void lowerBoundLambdaTest() {
        compile(Root.class, """
                api.callbacks.add(s => s.toUpper());
                api.call();
                """).run();
        assertEquals(List.of("LAMBDA"), Root.strings.list);
    }

    @Test
    public void arrayAndCompoundWritesTest() {
        compile(Root.class, """
                strings.add(api.array.get()[0].toUpper());
                api.array.get()[0] = null;
                api.lowerArray.get()[0] = "ok";
                """).run();
        assertEquals(List.of("ARRAY"), Root.strings.list);
        assertNull(Root.api.array.value[0]);
        assertEquals("ok", Root.api.lowerArray.value[0]);
        for (String code : List.of("api.array.get()[0] = \"x\";", "api.lowerArray.get()[0] = 1;",
                "api.upper.value += \"x\";", "api.counter.value += 1;", "api.counter.value++;")) {
            assertFalse(getDiagnostics(Root.class, code).isEmpty(), code);
        }
    }

    @Test
    public void openCallbackTargetTest() {
        compile(Root.class, """
                import java.util.*;
                let m = new HashMap();
                m.computeIfAbsent("a", k => "v");
                strings.add(m.get("a").toString());
                let l = new ArrayList();
                l.add("q");
                l.stream().map(x => "v").forEach(x => strings.add(x.toString()));
                Comparator::comparing(s => "a");
                let o = Optional::of("x");
                strings.add(o.map(x => "y").get().toString());
                """).run();
        assertEquals(List.of("v", "v", "y"), Root.strings.list);
    }

    @Test
    public void identityCallbackOperationsTest() {
        compile(Root.class, """
                api.ints.replaceAll(n => {
                    let k: int = n;
                    strings.add((-n).toString());
                    return (n);
                });
                api.arrays.replaceAll(a => {
                    strings.add(a[0].toString());
                    foreach (let n in a) { strings.add(n.toString()); }
                    return a;
                });
                api.fns.replaceAll(f => { strings.add(f("abc")); return f; });
                """).run();
        assertEquals(List.of("-7", "1", "1", "2", "ABC"), Root.strings.list);
        assertFalse(getDiagnostics(Root.class, "api.ints.replaceAll(n => { n = 8; return n; });").isEmpty());
    }

    @Test
    public void inaccessibleCallbackBoundTest() {
        compile(Root.class, "api.hidden.replaceAll(x => x);").run();
        assertEquals(1, Root.api.hidden.size());
    }

    @Test
    public void invariantIntersectionTest() {
        assertFalse(getDiagnostics(Root.class, "api.visit(items => api.addEntry(items));").isEmpty());
        compile(Root.class, """
                let item = true ? api.intersection.get() : api.intersection.get();
                strings.add(item.label());
                """).run();
        assertEquals(List.of("label"), Root.strings.list);
    }

    @Test
    public void inferredWildcardReassignmentTest() {
        compile(Root.class, """
                let l = api.producer;
                let it = l.iterator();
                it = l.iterator();
                let view = l.subList(0, 1);
                view = l.subList(0, 1);
                strings.add(it.next().toUpper());
                strings.add(view.get(0).toUpper());
                """).run();
        assertEquals(List.of("ONE", "ONE"), Root.strings.list);
        invalidCall("let l = api.producer.subList(0, 1); l.add(\"unsafe\");");
    }

    @Test
    public void nestedInferredWildcardTest() {
        compile(Root.class, """
                let rows = api.upper.nested();
                rows = api.upper.nested();
                strings.add(rows.get(0).get(0).toUpper());
                """).run();
        assertEquals(List.of("UPPER"), Root.strings.list);
        invalidCall("let rows = api.upper.nested(); rows.add(new Java::java.util.ArrayList<string>());");
    }

    @Test
    public void scriptIntersectionTest() {
        compile(Root.class, """
                class My : Java::%s { constructor() : base() {} }
                let b = new Java::%s<My>();
                let value = b.lb.get();
                """.formatted(Entry.class.getName(), Holder.class.getName())).run();
    }

    @Test
    public void futureArrayTargetTest() {
        compile(Root.class, "api.futureArrays(x => {});").run();
    }

    @Test
    public void intersectionCaptureTest() {
        invalidCall("""
                let items = api.a.get();
                let prev = items.subList(0, 1);
                items = api.b.get();
                items.addAll(prev);
                """);
    }

    @Test
    public void capturedArrayCreationTest() {
        assertEquals(BinderErrors.CannotImplicitlyConvert.code(), getDiagnostics(Root.class, "api.wide.value = [];").getFirst().code);
        compile(Root.class, "api.narrow.value = [];").run();
        assertEquals(String[].class, Root.api.narrow.value.getClass());
    }

    private void invalidCall(String code) {
        assertEquals(BinderErrors.MethodInvalidArguments.code(), getDiagnostics(Root.class, code).getFirst().code, code);
    }

    public static class Root {
        public static Api api;
        public static StringStorage strings;
    }

    public static class Box<T> {
        public T value;
        public Box(T value) { this.value = value; }
        public T get() { return value; }
        public List<List<T>> nested() { return List.of(List.of(value)); }
        public void set(T value) { this.value = value; }
    }

    public static class ArrayBox<T> {
        public T[] value;
        public ArrayBox(T[] value) { this.value = value; }
        public T[] get() { return value; }
    }

    public static class Bounded<T extends List<String>> extends Box<T> {
        public Bounded(T value) { super(value); }
    }

    public static class Dependent<T, U extends T> extends Box<U> {
        public Dependent(U value) { super(value); }
    }

    public static class Numbers<T extends Number> extends ArrayList<T> {}

    public static class NumberComparison<T extends Number & Comparable<T>> extends ArrayList<T> {}

    public static class Recursive<T extends Comparable<T>> extends Box<T> {
        public Recursive(T value) { super(value); }
    }

    public interface Label { String label(); }
    public static class Entry { public String name = "entry"; }
    public static class Tagged extends Entry implements Label {
        public String label() { return "label"; }
    }

    public static class Intersection<T extends Entry & Label> extends Box<T> {
        public Intersection(T value) { super(value); }
    }

    public static class Base<T extends Entry> extends Box<T> {
        public Base(T value) { super(value); }
    }

    @CustomType(name = "Cell")
    public static class Cell<T> {
        private T item;
        @Getter(name = "value") public T get() { return item; }
        @Setter(name = "value") public void set(T value) { item = value; }
        @IndexGetter public T at(int index) { return item; }
        @IndexSetter public void put(int index, T value) { item = value; }
    }

    static class Hidden {}
    public interface EntryVisitor<T extends Entry & Label> { void visit(List<T> items); }
    public static class LabelBox<T extends Label> extends Box<T> {
        public LabelBox(T value) { super(value); }
    }
    public static class Holder<T extends Entry> {
        public LabelBox<? extends T> lb = new LabelBox<>(null);
    }
    public static class ListBox<T extends ArrayList<?>> extends Box<T> {
        public ListBox(T value) { super(value); }
    }
    public static class TaggedList<T> extends ArrayList<T> implements Label {
        public String label() { return "list"; }
    }

    public static class Api {
        public List<? extends Integer> ints = new ArrayList<>(List.of(7));
        public List<? extends int[]> arrays = new ArrayList<>(List.of(new int[] { 1, 2 }));
        public List<? extends Function<String, String>> fns = new ArrayList<Function<String, String>>(List.of(String::toUpperCase));
        public List<? extends Hidden> hidden = new ArrayList<>(List.of(new Hidden()));
        public ListBox<? extends Label> a = new ListBox<>(new TaggedList<String>());
        public ListBox<? extends Label> b = new ListBox<>(new TaggedList<Integer>());
        public ArrayBox<? extends CharSequence> wide = new ArrayBox<>(new String[1]);
        public ArrayBox<? super String> narrow = new ArrayBox<>(new CharSequence[1]);
        public void visit(EntryVisitor<?> visitor) {}
        public void addEntry(List<Entry> items) { items.add(new Entry()); }
        public void futureArrays(Consumer<? extends CompletableFuture<String>[]> consumer) {}

        public List<? extends String> producer = new ArrayList<>(List.of("one"));
        public ArrayList<? super CharSequence> consumer = new ArrayList<Object>();
        public List<? super Integer> scores = new ArrayList<Number>();
        public List<?> any = new ArrayList<Integer>();
        public List<? extends List<? extends String>> rows = List.of(List.of("row"));
        public Bounded<?> bounded = new Bounded<>(List.of("bound"));
        public Dependent<String, ?> dependent = new Dependent<>("dependent");
        public NumberComparison<? extends Comparable<? super Integer>> lowerComparison = new NumberComparison<Integer>();
        public void readNumberComparison(List<? extends Comparable<? extends Number>> items) {}
        public Numbers<? super Number> exact = new Numbers<Number>();
        public Numbers<? super Integer> partial = new Numbers<Number>();
        public void acceptExact(Numbers<Number> numbers) {}
        public Recursive<? extends Comparable<? extends Number>> overlap = new Recursive<>(1);
        public Recursive<?> recursive = new Recursive<>("recursive");
        public Intersection<?> intersection = new Intersection<>(new Tagged());
        public Base<? extends Label> extra = new Base<>(new Tagged());
        public Box<? super String> lower = new Box<Object>(null);
        public Box<? extends String> upper = new Box<>("upper");
        public Box<?> unknown = new Box<>(123);
        public Box<? extends Integer> counter = new Box<>(1);
        public ArrayBox<? extends String> array = new ArrayBox<>(new String[] { "array" });
        public ArrayBox<? super String> lowerArray = new ArrayBox<>(new Object[1]);
        private final List<Function<String, String>> functions = new ArrayList<>();
        public List<? super Function<String, String>> callbacks = functions;
        public void call() { Root.strings.add(functions.getFirst().apply("lambda")); }

        public interface Visitor<T> extends Consumer<List<T>> {}
        public interface Factory<T> extends Supplier<List<T>> {}
        public void visitRows(Visitor<? super String> visitor) { visitor.accept(List.of("lambda")); }
        public void supplyRow(Factory<? extends String> factory) { factory.get(); }
        public Cell<? super String> cell = new Cell<Object>();
        public Cell<? extends String> readOnly = new Cell<String>();

        public void readText(Collection<? extends CharSequence> items) { Root.strings.add(items.iterator().next().toString()); }
        public void writeText(Collection<? super String> items) { items.add("added"); }
        public void readAny(List<?> items) {}
        public void readRows(List<? extends List<? extends CharSequence>> rows) { Root.strings.add(rows.getFirst().getFirst().toString()); }
        public void invariantRows(List<List<?>> rows) {}
        public void readBounded(Bounded<? extends List<String>> box) { Root.strings.add(box.get().getFirst()); }
        public void readComparable(Comparable<?> value) { Root.strings.add(value.toString()); }
        public void readLabel(Label value) { Root.strings.add(value.label()); }
        public void readEntry(Entry value) { Root.strings.add(value.name); }
        public void transform(Function<? super String, ? extends String> fn) { Root.strings.add(fn.apply("text")); }
    }
}
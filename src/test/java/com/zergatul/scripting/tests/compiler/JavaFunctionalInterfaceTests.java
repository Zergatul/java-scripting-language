package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.InterfaceHelper;
import com.zergatul.scripting.binding.BinderErrors;
import com.zergatul.scripting.compiler.CompilationParametersBuilder;
import com.zergatul.scripting.compiler.Compiler;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import com.zergatul.scripting.tests.compiler.helpers.StringStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.*;
import static org.junit.jupiter.api.Assertions.*;

public class JavaFunctionalInterfaceTests {

    @BeforeEach
    public void setup() {
        Root.ints = new IntStorage();
        Root.strings = new StringStorage();
        Root.api = new Api();
    }

    @Test
    public void comparatorTest() {
        compile(Root.class, """
                import java.util.*;
                let byLength: Comparator<string> = (a, b) => a.length - b.length;
                ints.add(byLength("one", "x"));
                let names = new ArrayList<string>(List::of("a", "ccc", "bb"));
                names.sort((a, b) => b.length - a.length);
                strings.add(names.get(0));
                names.sort(byLength);
                strings.add(names.get(0));
                """).run();
        assertEquals(List.of(2), Root.ints.list);
        assertEquals(List.of("ccc", "a"), Root.strings.list);
    }

    @Test
    public void inheritedGenericMethodTest() {
        compile(Root.class, """
                type Mapper = Java::%s;
                let upper: Mapper<string> = x => x.toUpper();
                strings.add(upper("abc"));
                ints.add(api.map(x => x.length) + 1);
                """.formatted(Mapper.class.getName())).run();
        assertEquals(List.of("ABC"), Root.strings.list);
        assertEquals(List.of(4), Root.ints.list);
    }

    @Test
    public void covariantReturnTest() {
        compile(Root.class, """
                type Text = Java::%s;
                function name(): string = "function";
                let suffix = "!";
                let get: Text = () => "lambda" + suffix;
                strings.add(get().toUpper());
                api.read(get);
                api.read(name);
                api.read(api.name);
                """.formatted(Text.class.getName())).run();
        assertEquals(List.of("LAMBDA!", "lambda!", "lambda!", "function", "function", "method", "method"), Root.strings.list);
    }

    @Test
    public void parameterizedReturnTest() {
        compile(Root.class, """
                import java.util.*;
                type Values = Java::%s;
                let names: Values<string> = () => List::of("name");
                strings.add(names().get(0).toUpper());
                """.formatted(Values.class.getName())).run();
        assertEquals(List.of("NAME"), Root.strings.list);
    }

    @Test
    public void specializedParentTest() {
        compile(Root.class, """
                type Convert = Java::%s;
                function upper(value: string): string = value.toUpper();
                let convert: Convert = x => x.toUpper();
                strings.add(convert("abc"));
                api.convert(convert);
                api.convert(upper);
                """.formatted(Convert.class.getName())).run();
        assertEquals(List.of("ABC", "A", "B", "A", "B"), Root.strings.list);
    }

    @Test
    public void primitiveParameterTest() {
        compile(Root.class, """
                type Scale = Java::%s;
                function twice(x: int): int = x * 2;
                let scale: Scale = twice;
                ints.add(scale(21));
                """.formatted(Scale.class.getName())).run();
        assertEquals(List.of(42), Root.ints.list);
    }

    @Test
    public void entryPointTest() {
        var compiler = new Compiler(new CompilationParametersBuilder().setRoot(Root.class).setInterface(Convert.class).build());
        var method = InterfaceHelper.getFuncInterfaceMethod(Convert.class);
        var result = compiler.compileInstance("""
                function apply(value: string): string = value.toUpper();
                return apply(%s);
                """.formatted(method.getParameters()[0].getName()));
        assertTrue(result.isSuccess());
        Convert program = result.getProgram();
        Root.api.convert(program);
        assertEquals(List.of("A", "B"), Root.strings.list);
    }

    @Test
    public void wideEntryPointParameterTest() {
        var compiler = new Compiler(new CompilationParametersBuilder().setRoot(Root.class).setInterface(Wide.class).build());
        var result = compiler.compileInstance("return value + text.length;");
        assertTrue(result.isSuccess());
        Wide program = result.getProgram();
        assertEquals(42L, program.apply(39L, "abc"));
    }

    @Test
    public void openReturnTypesTest() {
        for (var type : List.of(ArraysFirst.class, ArraysLast.class)) {
            compile(Root.class, """
                    let f: Java::%s<string> = () => new string[] { "abc" };
                    ints.add(f()[0].length);
                    """.formatted(type.getName())).run();
            invalidLambda(type, "<string>", "() => new Java::java.lang.Object[1]");
        }
        for (var type : List.of(VariablesFirst.class, VariablesLast.class)) {
            compile(Root.class, """
                    let f: Java::%s<Java::java.lang.Object, string> = () => "abcd";
                    ints.add(f().length);
                    """.formatted(type.getName())).run();
            invalidLambda(type, "<Java::java.lang.Object, string>", "() => 12");
        }
        for (var type : List.of(WildcardsFirst.class, WildcardsLast.class)) {
            compile(Root.class, """
                    let f: Java::%s<string> = () => Java::java.util.List::of("abcde");
                    ints.add(f().get(0).length);
                    """.formatted(type.getName())).run();
            invalidLambda(type, "<string>", "() => Java::java.util.List::of(1)");
        }
        for (var type : List.of(IntersectionFirst.class, IntersectionLast.class)) {
            assertEquals(Result.class, InterfaceHelper.getFuncInterfaceMethod(type).getDeclaringClass());
        }
        assertEquals(List.of(3, 3, 4, 4, 5, 5), Root.ints.list);
    }

    private void invalidLambda(Class<?> type, String arguments, String lambda) {
        var diagnostics = getDiagnostics(Root.class, "let f: Java::%s%s = %s;".formatted(type.getName(), arguments, lambda));
        assertEquals(List.of(BinderErrors.CannotImplicitlyConvert.code()), diagnostics.stream().map(d -> d.code).toList());
    }

    @Test
    public void rawParameterTest() {
        for (var type : List.of(RawFirst.class, RawLast.class)) {
            assertEquals(Raw.class, InterfaceHelper.getFuncInterfaceMethod(type).getDeclaringClass());
            var errors = getDiagnostics(Root.class, """
                    let f: Java::%s = items => items.iterator().next().length;
                    """.formatted(type.getName()));
            assertEquals(BinderErrors.MemberDoesNotExist.code(), errors.getFirst().code);
        }
    }

    @Test
    public void boxedVoidTest() {
        var compiler = new Compiler(new CompilationParametersBuilder().setRoot(Root.class).setInterface(BoxedVoid.class).build());
        var result = compiler.compileInstance("return value + text.length;");
        assertTrue(result.isSuccess());
        BoxedVoid program = result.getProgram();
        assertEquals(42, program.apply(39, null, "abc"));
        compile(Root.class, """
                let f: Java::%s = (n, unused, s) => n + s.length;
                ints.add(f(39, null, "abc"));
                """.formatted(BoxedVoid.class.getName())).run();
        assertEquals(List.of(42), Root.ints.list);
    }

    @Test
    public void entryPointReturnTest() {
        var compiler = new Compiler(new CompilationParametersBuilder().setRoot(Root.class).setInterface(VoidResult.class).build());
        var result = compiler.compileInstance("return null;");
        assertTrue(result.isSuccess());
        VoidResult program = result.getProgram();
        assertNull(program.get());
        assertEquals(BinderErrors.NotAllPathReturnValue.code(), compiler.compileInstance("").getDiagnostics().getFirst().code);

        var wide = new Compiler(new CompilationParametersBuilder().setRoot(Root.class).setInterface(Wide.class).build());
        var partial = wide.compileInstance("if (value > 0) { return value; }");
        assertEquals(BinderErrors.NotAllPathReturnValue.code(), partial.getDiagnostics().getFirst().code);
    }

    @Test
    public void nonFunctionalInterfacesTest() {
        assertFalse(InterfaceHelper.isFuncInterface(ObjectMethods.class));
        assertFalse(InterfaceHelper.isFuncInterface(Overloaded.class));
        assertFalse(InterfaceHelper.isFuncInterface(Sealed.class));
        assertTrue(InterfaceHelper.isFuncInterface(Clone.class));
        assertTrue(InterfaceHelper.isFuncInterface(EqualsString.class));
        var diagnostics = getDiagnostics(Root.class, "let f: Java::%s = x => x;".formatted(Overloaded.class.getName()));
        assertEquals(List.of(BinderErrors.CannotImplicitlyConvert.code()), diagnostics.stream().map(d -> d.code).toList());
    }

    public static class Root {
        public static IntStorage ints;
        public static StringStorage strings;
        public static Api api;
    }

    public static class Api {
        public <R> R map(Mapper<R> mapper) { return mapper.apply("abc"); }
        public String name() { return "method"; }

        public void read(Text value) {
            Root.strings.add(((Characters) value).get().toString());
            assertEquals(((StringValue) value).get(), ((Supplier<String>) value).get());
            Root.strings.add(((StringValue) value).get());
        }

        public void convert(Convert value) {
            Root.strings.add(((Function<String, String>) value).apply("a"));
            Root.strings.add(((Transform) value).apply("b").toString());
        }
    }

    public interface ObjectMethods {
        boolean equals(Object other);
        int hashCode();
        String toString();
    }

    public interface First<T> { T apply(String text); }
    public interface Second<T> { T apply(String text); }
    @FunctionalInterface
    public interface Mapper<T> extends First<T>, Second<T>, ObjectMethods {}

    public interface Characters { CharSequence get(); }
    public interface StringValue { String get(); }
    @FunctionalInterface
    public interface Text extends Characters, StringValue, Supplier<String> {}

    public interface AnyValues { List<?> get(); }
    public interface TypedValues<T> { List<T> get(); }
    @FunctionalInterface
    public interface Values<T> extends AnyValues, TypedValues<T> {}

    public interface Objects { Object[] get(); }
    public interface ArrayResult<T> { T[] get(); }
    public interface ArraysFirst<T> extends ArrayResult<T>, Objects {}
    public interface ArraysLast<T> extends Objects, ArrayResult<T> {}
    public interface Result<T> { T get(); }
    public interface VariablesFirst<T, U extends T> extends Result<U>, Supplier<T> {}
    public interface VariablesLast<T, U extends T> extends Supplier<T>, Result<U> {}
    public interface ExtendsValues<T> { List<? extends T> get(); }
    public interface WildcardsFirst<T> extends ExtendsValues<T>, AnyValues {}
    public interface WildcardsLast<T> extends AnyValues, ExtendsValues<T> {}
    public interface IntersectionFirst<T extends Number & CharSequence> extends Result<T>, Characters {}
    public interface IntersectionLast<T extends Number & CharSequence> extends Characters, Result<T> {}
    public interface Raw { int size(Iterable items); }
    public interface Typed { int size(Iterable<String> items); }
    public interface RawFirst extends Raw, Typed {}
    public interface RawLast extends Typed, Raw {}
    public interface BoxedVoid { int apply(int value, Void unused, String text); }
    public interface VoidResult { Void get(); }

    public interface Transform { CharSequence apply(String text); }
    @FunctionalInterface
    public interface Convert extends Transform, Function<String, String> {
        static int count() { return 0; }
        default int size() { return 0; }
    }

    public interface Overloaded extends Transform { String apply(int value); }
    public interface Scale extends ObjectMethods { int apply(int value); }
    public interface Wide extends ObjectMethods { long apply(long value, String text); }
    public interface Clone extends ObjectMethods { Object clone(); }
    public interface EqualsString extends ObjectMethods { boolean equals(String text); }
    public sealed interface Sealed permits Implementation { void run(); }
    public static final class Implementation implements Sealed { public void run() {} }
}
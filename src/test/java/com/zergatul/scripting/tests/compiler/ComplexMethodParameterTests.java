package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.binding.BinderErrors;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import com.zergatul.scripting.tests.compiler.helpers.StringStorage;
import com.zergatul.scripting.tests.framework.ComparatorTest;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.compile;
import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.getDiagnostics;

public class ComplexMethodParameterTests extends ComparatorTest {

    @BeforeEach
    public void clean() {
        ApiRoot.intStorage = new IntStorage();
        ApiRoot.stringStorage = new StringStorage();
        ApiRoot.test = new TestApi();
    }

    @Test
    public void unaryOperatorMethodFailedTest() {
        String code = """
                test.getAttachmentTarget().modifyAttached⟦(1, 2)⟧;
                """;

        String candidates = """
                Candidates:
                modifyAttached(type: Java::com.zergatul.scripting.tests.compiler.ComplexMethodParameterTests$AttachmentType, modifier: Java::java.util.function.UnaryOperator): Java::java.lang.Object
                """;

        comparator.assertDiagnostics(
                ApiRoot.class, code, "⟦⟧",
                BinderErrors.MethodInvalidArguments,
                "modifyAttached",
                "int, int",
                candidates.trim());
    }

    @Test
    public void unaryOperatorMethodSuccessTest() {
        String code = """
                type Supplier = Java::java.util.function.Supplier;
                type UnaryOperator = Java::java.util.function.UnaryOperator;
                
                class AttachmentImpl : Java::com.zergatul.scripting.tests.compiler.ComplexMethodParameterTests$AttachmentType {
                    override initializer(): Supplier = () => "bo";
                }
                
                let obj = test.getAttachmentTarget().modifyAttached(
                    new AttachmentImpl(),
                    input => #cast(input, string) + #cast(input, string));
                stringStorage.add(#cast(obj, string));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(List.of("bobo"), ApiRoot.stringStorage.list);
    }

    @Test
    public void recursiveComparableTypeParameterFailedTest() {
        String code = """
                test.getValueTarget().getValueOrElse⟦(1, 2)⟧;
                """;

        String candidates = """
                Candidates:
                getValueOrElse(property: Java::com.zergatul.scripting.tests.compiler.ComplexMethodParameterTests$Property<Boxed<int>>, defaultValue: Boxed<int>): Boxed<int>
                """;

        comparator.assertDiagnostics(
                ApiRoot.class, code, "⟦⟧",
                BinderErrors.MethodInvalidArguments,
                "getValueOrElse",
                "int, int",
                candidates.trim());
    }

    @Test
    public void recursiveComparableTypeParameterSuccessTest() {
        String code = """
                type Comparable = Java::java.lang.Comparable;
                type StringProperty = Java::com.zergatul.scripting.tests.compiler.ComplexMethodParameterTests$Property<string>;
                
                class PropertyImpl : Java::com.zergatul.scripting.tests.compiler.ComplexMethodParameterTests$Property {
                    value: Comparable;
                    constructor(value: Comparable) = this.value = value;
                    override get(): Comparable = value;
                }
                
                let value1 = test.getValueTarget().getValueOrElse(#cast(new PropertyImpl("go"), StringProperty), "x");
                let value2 = test.getValueTarget().getValueOrElse(#cast(new PropertyImpl(null), StringProperty), "y");
                stringStorage.add(value1);
                stringStorage.add(value2);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(List.of("go", "y"), ApiRoot.stringStorage.list);

        String raw = code.replace("#cast(new PropertyImpl(null), StringProperty)", "new PropertyImpl(null)");
        Assertions.assertEquals(BinderErrors.MethodInvalidArguments.code(), getDiagnostics(ApiRoot.class, raw).getFirst().code);
    }

    public static class ApiRoot {
        public static IntStorage intStorage;
        public static StringStorage stringStorage;
        public static TestApi test;
    }

    @SuppressWarnings("unused")
    public static class TestApi {

        public AttachmentTarget getAttachmentTarget() {
            return new AttachmentTarget();
        }

        public ValueTarget getValueTarget() {
            return new ValueTarget();
        }
    }

    @SuppressWarnings("unused")
    public static class AttachmentTarget {
        public <A> A modifyAttached(AttachmentType<A> type, UnaryOperator<A> modifier) {
            return modifier.apply(type.initializer().get());
        }
    }

    @SuppressWarnings("unused")
    public interface AttachmentType<A> {
        Supplier<A> initializer();
    }

    @SuppressWarnings("unused")
    public static class ValueTarget {
        public <T extends Comparable<T>> T getValueOrElse(Property<T> property, T defaultValue) {
            if (property.get() != null) {
                return property.get();
            } else {
                return defaultValue;
            }
        }
    }

    @SuppressWarnings("unused")
    public abstract static class Property<T extends Comparable<T>> {
        public abstract T get();
    }
}
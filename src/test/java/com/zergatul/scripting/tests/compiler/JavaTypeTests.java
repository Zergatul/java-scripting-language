package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.binding.BinderErrors;
import com.zergatul.scripting.tests.compiler.helpers.BoolStorage;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import com.zergatul.scripting.tests.compiler.helpers.ObjectStorage;
import com.zergatul.scripting.tests.compiler.helpers.StringStorage;
import com.zergatul.scripting.tests.framework.ComparatorTest;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.compile;

public class JavaTypeTests extends ComparatorTest {

    @BeforeEach
    public void clean() {
        ApiRoot.boolStorage = new BoolStorage();
        ApiRoot.intStorage = new IntStorage();
        ApiRoot.stringStorage = new StringStorage();
        ApiRoot.objectStorage = new ObjectStorage();
        ApiRoot.api = new Api();
    }

    @Test
    public void basicTest() {
        String code = """
                let o: Java::java.lang.Object = api.getObject();
                intStorage.add(o.hashCode());
                stringStorage.add(o.toString());
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(List.of(ApiRoot.api.getObject().hashCode()), ApiRoot.intStorage.list);
        Assertions.assertIterableEquals(List.of(ApiRoot.api.getObject().toString()), ApiRoot.stringStorage.list);
    }

    @Test
    public void staticAccessOperatorsTest() {
        compile(ApiRoot.class, """
                typealias Math = Java::java.lang.Math;
                typealias Java = int;

                let n: Java;
                boolStorage.add(int::tryParse("42", ref n));
                intStorage.add(Math.abs(-n));
                intStorage.add(Math::abs(-7));
                intStorage.add(Java::java.lang.Math::abs(-10));
                let fn = Java::java.lang.Math::toIntExact;
                intStorage.add(fn(3L));
                boolStorage.add(Java.tryParse("123", ref n));
                intStorage.add(n);
                """).run();

        Assertions.assertEquals(List.of(true, true), ApiRoot.boolStorage.list);
        Assertions.assertEquals(List.of(42, 7, 10, 3, 123), ApiRoot.intStorage.list);
    }

    @Test
    public void staticAccessOnInstanceTest() {
        comparator.assertDiagnostics(ApiRoot.class, """
                api⟦::⟧getObject();
                """, "⟦⟧", BinderErrors.StaticAccessRequiresType);
    }

    @Test
    public void staticMembersTest() {
        String code = """
                intStorage.add(Java::com.zergatul.scripting.tests.compiler.JavaTypeTests$ClassA::getInt());
                intStorage.add(Java::com.zergatul.scripting.tests.compiler.JavaTypeTests$ClassA::field);
                boolStorage.add(Java::java.util.Objects::equals("qqq", "qqq"));
                boolStorage.add(Java::java.util.Objects::equals("qqq", "www"));
                
                Java::com.zergatul.scripting.tests.compiler.JavaTypeTests$ClassA::field = 100;
                intStorage.add(Java::com.zergatul.scripting.tests.compiler.JavaTypeTests$ClassA::field);
                Java::com.zergatul.scripting.tests.compiler.JavaTypeTests$ClassA::field += 10;
                intStorage.add(Java::com.zergatul.scripting.tests.compiler.JavaTypeTests$ClassA::field);
                Java::com.zergatul.scripting.tests.compiler.JavaTypeTests$ClassA::field++;
                intStorage.add(Java::com.zergatul.scripting.tests.compiler.JavaTypeTests$ClassA::field);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(List.of(123456, 654321, 100, 110, 111), ApiRoot.intStorage.list);
        Assertions.assertIterableEquals(List.of(true, false), ApiRoot.boolStorage.list);
    }

    @Test
    public void fieldAndOverloadedMethodsWithSameNameTest() {
        String code = """
                let instance = new Java::com.zergatul.scripting.tests.compiler.JavaTypeTests$Members();
                instance.value = 10;
                instance.value++;
                intStorage.add(instance.value);
                intStorage.add(instance.value());
                intStorage.add(instance.value(5));
                """;

        compile(ApiRoot.class, code).run();

        Assertions.assertIterableEquals(List.of(11, 22, 16), ApiRoot.intStorage.list);
    }

    @Test
    public void staticAndPrivateMemberCallsTest() {
        String code = """
                typealias Members = Java::com.zergatul.scripting.tests.compiler.JavaTypeTests$Members;
                intStorage.add(Members.shared);
                intStorage.add(Members.shared());
                let instance = new Members();
                intStorage.add(instance.#hidden);
                intStorage.add(instance.#hidden());
                """;

        compile(ApiRoot.class, code).run();

        Assertions.assertIterableEquals(List.of(1, 2, 3, 4), ApiRoot.intStorage.list);
    }

    @Test
    public void inheritedMemberCallsTest() {
        String code = """
                class Derived : Java::com.zergatul.scripting.tests.compiler.JavaTypeTests$Members {
                    test(): void {
                        value = 7;
                        intStorage.add(value());
                        intStorage.add(this.value(1));
                        intStorage.add(value);
                    }
                }
                new Derived().test();
                """;

        compile(ApiRoot.class, code).run();

        Assertions.assertIterableEquals(List.of(14, 8, 7), ApiRoot.intStorage.list);
    }

    @Test
    public void callableFieldAndMethodWithSameNameTest() {
        String code = """
                let instance = new Java::com.zergatul.scripting.tests.compiler.JavaTypeTests$Members();
                stringStorage.add(instance.task());
                stringStorage.add((instance.task)());
                stringStorage.add(instance.callback());
                """;

        compile(ApiRoot.class, code).run();

        Assertions.assertIterableEquals(List.of("method", "field", "callback"), ApiRoot.stringStorage.list);
    }

    @Test
    public void noOverloadDoesNotFallBackToCallableFieldTest() {
        String code = """
                let instance = new Java::com.zergatul.scripting.tests.compiler.JavaTypeTests$Members();
                instance.⟦process⟧(1);
                """;

        comparator.assertDiagnostics(
                ApiRoot.class, code, "⟦⟧",
                BinderErrors.NoOverloadedMethods,
                "process", 1, "Candidates:\nprocess(): void");
    }

    @Test
    public void enumTest() {
        String code = """
                function func(e: Java::com.zergatul.scripting.tests.compiler.JavaTypeTests$EnumA): int {
                    return e.getValue();
                }
                
                intStorage.add(func(Java::com.zergatul.scripting.tests.compiler.JavaTypeTests$EnumA::VAL_1));
                intStorage.add(func(Java::com.zergatul.scripting.tests.compiler.JavaTypeTests$EnumA::VAL_2));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(List.of(100, 200), ApiRoot.intStorage.list);
    }

    @Test
    public void compareTest() {
        String code = """
                function func1(e: Java::com.zergatul.scripting.tests.compiler.JavaTypeTests$EnumA): int {
                    return e == Java::com.zergatul.scripting.tests.compiler.JavaTypeTests$EnumA::VAL_1 ? 1 : 2;
                }
                
                function func2(e: Java::com.zergatul.scripting.tests.compiler.JavaTypeTests$EnumA): int {
                    return e != Java::com.zergatul.scripting.tests.compiler.JavaTypeTests$EnumA::VAL_1 ? 3 : 4;
                }
                
                intStorage.add(func1(Java::com.zergatul.scripting.tests.compiler.JavaTypeTests$EnumA::VAL_1));
                intStorage.add(func1(Java::com.zergatul.scripting.tests.compiler.JavaTypeTests$EnumA::VAL_2));
                intStorage.add(func2(Java::com.zergatul.scripting.tests.compiler.JavaTypeTests$EnumA::VAL_1));
                intStorage.add(func2(Java::com.zergatul.scripting.tests.compiler.JavaTypeTests$EnumA::VAL_2));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(List.of(1, 2, 4, 3), ApiRoot.intStorage.list);
    }

    @Test
    public void vectorTest() {
        String code = """
                let vector = new Java::java.util.Vector();
                vector.add(false);
                vector.add(1);
                vector.add(4000000000L);
                vector.add(api.fromFloat64(1.25));
                vector.add(1.5);
                vector.add('a');
                vector.add("qq");
                
                for (let i = 0; i < vector.size(); i++) {
                    stringStorage.add(vector.get(i).toString());
                }
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(List.of("false", "1", "4000000000", "1.25", "1.5", "a", "qq"), ApiRoot.stringStorage.list);
    }

    @Test
    public void hashtableTest() {
        String code = """
                let table = new Java::java.util.Hashtable();
                table.put(false, 100);
                table.put(200, true);
                table.put("qq", "ww");
                
                stringStorage.add(table.get("qq").toString());
                stringStorage.add(table.get(200).toString());
                stringStorage.add(table.get(false).toString());
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(List.of("ww", "true", "100"), ApiRoot.stringStorage.list);
    }

    @Test
    public void boxingTest() {
        String code = """
                let vector = new Java::java.util.Vector();
                for (let i = 0; i < 10; i++) {
                    vector.add(i);
                }
                
                let sum: int = 0;
                for (let i = 0; i < vector.size(); i++) {
                    if (vector.get(i) is int) {
                        sum += vector.get(i) as int;
                    } else {
                        intStorage.add(-1);
                    }
                }
                intStorage.add(sum);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(List.of(45), ApiRoot.intStorage.list);
    }

    @Test
    public void interfaceMethodTest() {
        String code = """
                let list: Java::java.util.List = new Java::java.util.Vector();
                for (let i = 10; i < 16; i++) {
                    list.add(i.toString());
                }
                
                list.addFirst("Q"); // default method
                
                for (let i = 0; i < list.size(); i++) {
                    stringStorage.add(list.get(i) as string);
                }
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(List.of("Q", "10", "11", "12", "13", "14", "15"), ApiRoot.stringStorage.list);
    }

    @Test
    public void functionReturnTypeTest() {
        String code = """
                function func(): Java::java.util.Vector[] {
                    let list = new Java::java.util.Vector();
                    for (let i = 1; i <= 5; i++) {
                        list.add(i);
                    }
                    return [list];
                }

                let list = func()[0];
                for (let i = 0; i < list.size(); i++) {
                    intStorage.add(list.get(i) as int);
                }
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(List.of(1, 2, 3, 4, 5), ApiRoot.intStorage.list);
    }

    @Test
    public void baseClassFieldTest() {
        String code = """
                let instance = new Java::com.zergatul.scripting.tests.compiler.JavaTypeTests$InheritedClass1();
                instance.enabled = true;
                boolStorage.add(instance.enabled);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(List.of(true), ApiRoot.boolStorage.list);
    }

    @Test
    public void characterTest() {
        String code = """
                typealias Character = Java::java.lang.Character;
                typealias String = Java::java.lang.String;
                
                let test: string = "";
                for (let i: int = 0; i < 6; i++) {
                    let ch = Character.toChars('A' + i);
                    test += String.valueOf(ch[0]);
                }
                stringStorage.add(test);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(List.of("ABCDEF"), ApiRoot.stringStorage.list);
    }

    @Test
    public void staticInterfaceMethodTest() {
        String code = """
                let instance = Java::com.zergatul.scripting.tests.compiler.JavaTypeTests$MyInterface::getInstance();
                stringStorage.add(instance.getName());
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(List.of("MyName"), ApiRoot.stringStorage.list);
    }

    @Test
    public void functionalInterfaceDirectInvocationTest() {
        String code = """
                let instance = Java::com.zergatul.scripting.tests.compiler.JavaTypeTests$MyCallable::getInstance();
                stringStorage.add(instance());
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(List.of("called"), ApiRoot.stringStorage.list);
    }

    @Test
    public void functionalInterfaceInvalidArgumentsTest() {
        String code = """
                let instance = Java::com.zergatul.scripting.tests.compiler.JavaTypeTests$IntCallable::getInstance();
                stringStorage.add(instance⟦("text")⟧);
                """;

        comparator.assertDiagnostics(
                ApiRoot.class, code, "⟦⟧",
                BinderErrors.CallableInvalidArguments,
                "string",
                "<invocable>(value: int): string");
    }

    @Test
    public void functionalInterfaceLambdaConversionTest() {
        String code = """
                typealias MyCallable = Java::com.zergatul.scripting.tests.compiler.JavaTypeTests$MyCallable;
                let callable: MyCallable = () => "lambda";
                stringStorage.add(callable());
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(List.of("lambda"), ApiRoot.stringStorage.list);
    }

    @Test
    public void functionalInterfaceFunctionGroupConversionTest() {
        String code = """
                typealias MyCallable = Java::com.zergatul.scripting.tests.compiler.JavaTypeTests$MyCallable;
                function getValue(): string = "function";
                
                let callable: MyCallable = getValue;
                stringStorage.add(callable());
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(List.of("function"), ApiRoot.stringStorage.list);
    }

    @Test
    public void functionalInterfaceMethodGroupConversionTest() {
        String code = """
                typealias MyCallable = Java::com.zergatul.scripting.tests.compiler.JavaTypeTests$MyCallable;
                let callable: MyCallable = api.getString;
                stringStorage.add(callable());
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(List.of("method"), ApiRoot.stringStorage.list);
    }

    @Test
    public void constructorInvalidArguments() {
        String code = """
                typealias ArrayList = Java::java.util.ArrayList;
                ⟦new ArrayList("hello", "world")⟧;
                """;

        String candidates = """
                Candidates:
                constructor Java::java.util.ArrayList()
                constructor Java::java.util.ArrayList(arg0: int)
                constructor Java::java.util.ArrayList(arg0: Java::java.util.Collection)""";

        comparator.assertDiagnostics(
                ApiRoot.class, code, "⟦⟧",
                BinderErrors.NoOverloadedConstructors,
                "Java::java.util.ArrayList", 2, candidates);
    }

    @Test
    public void defaultValueTest() {
        String code = """
                typealias ArrayList = Java::java.util.ArrayList;
                let list: ArrayList;
                objectStorage.add(list);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertEquals(1, ApiRoot.objectStorage.list.size());
        Assertions.assertNull(ApiRoot.objectStorage.list.getFirst());
    }

    public static class ApiRoot {
        public static BoolStorage boolStorage;
        public static IntStorage intStorage;
        public static StringStorage stringStorage;
        public static ObjectStorage objectStorage;
        public static Api api;
    }

    @SuppressWarnings("unused")
    public static class Api {

        private final Object object = new Object();

        public Object getObject() {
            return object;
        }

        public float fromFloat64(double value) {
            return (float) value;
        }

        public String getString() {
            return "method";
        }
    }

    @SuppressWarnings("unused")
    public static class ClassA {

        public static int field = 654321;

        public static int getInt() {
            return 123456;
        }
    }

    @SuppressWarnings("unused")
    public static class Members {
        public int value;
        public static final int shared = 1;
        private final int hidden = 3;
        public MyCallable task = () -> "field";
        public MyCallable callback = () -> "callback";
        public IntCallable process = Integer::toString;

        public int value() {
            return value * 2;
        }

        public int value(int delta) {
            return value + delta;
        }

        public static int shared() {
            return 2;
        }

        private int hidden() {
            return 4;
        }

        public String task() {
            return "method";
        }

        public void process() {}
    }

    @SuppressWarnings("unused")
    public enum EnumA {
        VAL_1(100),
        VAL_2(200);

        private final int value;

        EnumA(int value) {
            this.value  = value;
        }

        public int getValue() {
            return value;
        }
    }

    @SuppressWarnings("unused")
    public static class BaseClass1 {
        public boolean enabled;
    }

    @SuppressWarnings("unused")
    public static class InheritedClass1 extends BaseClass1 {
        public int color;
    }

    public interface MyInterface {

        static MyInterface getInstance() {
            return MyInterfaceImpl.INSTANCE;
        }

        String getName();
    }

    public static class MyInterfaceImpl implements MyInterface {

        public static final MyInterfaceImpl INSTANCE = new MyInterfaceImpl();

        private MyInterfaceImpl() {}

        @Override
        public String getName() {
            return "MyName";
        }
    }

    @SuppressWarnings("unused")
    public interface MyCallable {

        static MyCallable getInstance() {
            return () -> "called";
        }

        String invoke();
    }

    @SuppressWarnings("unused")
    public interface IntCallable {

        static IntCallable getInstance() {
            return value -> Integer.toString(value);
        }

        String invoke(int value);
    }
}
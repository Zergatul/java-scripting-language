package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.binding.BinderErrors;
import com.zergatul.scripting.tests.compiler.helpers.*;
import com.zergatul.scripting.tests.framework.ComparatorTest;
import com.zergatul.scripting.tests.utility.MarkedDiagnostic;
import com.zergatul.scripting.type.CustomType;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.*;

public class TypeCastExpressionTests extends ComparatorTest {

    @Test
    public void voidCastInputTest() {
        comparator.assertDiagnostics(ApiRoot.class, """
                function g(): void {}
                let a = ⟦g()⟧ as string;
                let b = #cast(⟪g()⟫, string);
                let c = #cast(⸨intStorage.add(1)⸩, int);
                """,
                new MarkedDiagnostic("⟦⟧", BinderErrors.VoidCastInput),
                new MarkedDiagnostic("⟪⟫", BinderErrors.VoidCastInput),
                new MarkedDiagnostic("⸨⸩", BinderErrors.VoidCastInput));
    }

    @Test
    public void untypedCastInputTest() {
        comparator.assertDiagnostics(ApiRoot.class, """
                let a = ⟦intStorage.add⟧ as string;
                let b = #cast(⟪[]⟫, int[]);
                let c = ⸨(x => x)⸩ as int;
                """,
                new MarkedDiagnostic("⟦⟧", BinderErrors.RuntimeOperandNeedsType),
                new MarkedDiagnostic("⟪⟫", BinderErrors.RuntimeOperandNeedsType),
                new MarkedDiagnostic("⸨⸩", BinderErrors.RuntimeOperandNeedsType));
    }

    @BeforeEach
    public void clean() {
        ApiRoot.boolStorage = new BoolStorage();
        ApiRoot.intStorage = new IntStorage();
        ApiRoot.int64Storage = new Int64Storage();
        ApiRoot.floatStorage = new FloatStorage();
        ApiRoot.stringStorage = new StringStorage();
        ApiRoot.api = new Api();
    }

    @Test
    public void boolTest() {
        String code = """
                boolStorage.add(false as boolean);
                boolStorage.add(true as boolean);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.boolStorage.list, List.of(false, true));
    }

    @Test
    public void intTest() {
        String code = """
                intStorage.add(0 as int);
                intStorage.add(1 as int);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(0, 1));
    }

    @Test
    public void arrayTest() {
        String code = """
                foreach (let val in [1, 2, 3] as int[]) {
                    intStorage.add(val);
                }
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(1, 2, 3));
    }

    @Test
    public void validCastValueTypeTest() {
        String code = """
                let a: long = 123;
                let b: long = a as long;
                int64Storage.add(b);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.int64Storage.list, List.of(123L));
    }

    @Test
    public void nonValidCastValueTypeTest() {
        String code = """
                let x = 1 as float;
                floatStorage.add(x);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.floatStorage.list, List.of(0.0));
    }

    @Test
    public void validCastReferenceTypeTest() {
        String code = """
                function func(): Java::java.lang.Object = "123";
                
                stringStorage.add(func() as string);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, List.of("123"));
    }

    @Test
    public void nonValidCastReferenceTypeTest() {
        String code = """
                function func(): Java::java.lang.Object = new Java::java.lang.Object();
                
                stringStorage.add(func() as string);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, Collections.singletonList((String) null));
    }

    @Test
    public void customTypesTest1() {
        String code = """
                let o1 = api.getBaseType();
                let o2 = api.getChildType();
                if (o1 is ChildType) {
                    intStorage.add((o1 as ChildType).getNumber());
                } else {
                    intStorage.add(100 - (o1 as BaseType).getNumber());
                }
                if (o2 is ChildType) {
                    intStorage.add((o2 as ChildType).getNumber());
                    intStorage.add((o2 as ChildType).getCount());
                }
                intStorage.add(o1.getNumber() + o2.getNumber());
                """;

        Runnable program = compileWithCustomTypes(ApiRoot.class, code, BaseType.class, ChildType.class);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(90, 20, 1, 30));
    }

    @Test
    public void boxedCastTest() {
        String code = """
                type Object = Java::java.lang.Object;
                type Integer = Java::java.lang.Integer;
                
                function getInt(): Object = 10;
                
                intStorage.add(getInt() as int);
                intStorage.add((20 as Integer).intValue());
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(10, 20));
    }

    public static class ApiRoot {
        public static BoolStorage boolStorage;
        public static IntStorage intStorage;
        public static Int64Storage int64Storage;
        public static FloatStorage floatStorage;
        public static StringStorage stringStorage;
        public static Api api;
    }

    @SuppressWarnings("unused")
    public static class Api {
        public BaseType getBaseType() {
            return new BaseType();
        }
        public BaseType getChildType() {
            return new ChildType();
        }
    }

    @SuppressWarnings("unused")
    @CustomType(name = "BaseType")
    public static class BaseType {
        public int getNumber() { return 10; }
    }

    @SuppressWarnings("unused")
    @CustomType(name = "ChildType")
    public static class ChildType extends BaseType {
        @Override
        public int getNumber() { return 20; }
        public int getCount() { return 1; }
    }
}
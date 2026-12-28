package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.binding.BinderErrors;
import com.zergatul.scripting.tests.compiler.helpers.BoolStorage;
import com.zergatul.scripting.tests.compiler.helpers.FloatStorage;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import com.zergatul.scripting.tests.compiler.helpers.StringStorage;
import com.zergatul.scripting.tests.framework.ComparatorTest;
import com.zergatul.scripting.tests.utility.MarkedDiagnostic;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.compile;

public class NullTests extends ComparatorTest {

    @BeforeEach
    public void clean() {
        ApiRoot.boolStorage = new BoolStorage();
        ApiRoot.intStorage = new IntStorage();
        ApiRoot.floatStorage = new FloatStorage();
        ApiRoot.stringStorage = new StringStorage();
    }

    @Test
    public void cannotAssignNullToValueTypesTest() {
        String code = """
                let b: boolean = ⟦null⟧;
                let i: int = ⟪null⟫;
                let c: char = ⸨null⸩;
                let f: float = ⟬null⟭;
                """;

        comparator.assertDiagnostics(
                ApiRoot.class, code,
                new MarkedDiagnostic(
                        "⟦⟧",
                        BinderErrors.CannotImplicitlyConvert,
                        "null", "boolean"),
                new MarkedDiagnostic(
                        "⟪⟫",
                        BinderErrors.CannotImplicitlyConvert,
                        "null", "int"),
                new MarkedDiagnostic(
                        "⸨⸩",
                        BinderErrors.CannotImplicitlyConvert,
                        "null", "char"),
                new MarkedDiagnostic(
                        "⟬⟭",
                        BinderErrors.CannotImplicitlyConvert,
                        "null", "float"));
    }

    @Test
    public void cannotReturnNullFromValueFunctionTest() {
        String code = """
                function f(): int = ⟦null⟧;
                function g(): boolean {
                    return ⟪null⟫;
                }
                """;

        comparator.assertDiagnostics(
                ApiRoot.class, code,
                new MarkedDiagnostic(
                        "⟦⟧",
                        BinderErrors.CannotImplicitlyConvert,
                        "null", "int"),
                new MarkedDiagnostic(
                        "⟪⟫",
                        BinderErrors.CannotImplicitlyConvert,
                        "null", "boolean"));
    }

    @Test
    public void cannotPassNullToValueParameterTest() {
        String code = """
                function takesInt(x: int): void {}
                function takesBool(b: boolean): void {}
                
                takesInt⟦(null)⟧;
                takesBool⟪(null)⟫;
                """;

        comparator.assertDiagnostics(
                ApiRoot.class, code,
                new MarkedDiagnostic(
                        "⟦⟧",
                        BinderErrors.FunctionInvalidArguments,
                        "takesInt",
                        "null",
                        "Candidates:\ntakesInt(x: int): void"),
                new MarkedDiagnostic(
                        "⟪⟫",
                        BinderErrors.FunctionInvalidArguments,
                        "takesBool",
                        "null",
                        "Candidates:\ntakesBool(b: boolean): void"));
    }

    @Test
    public void canPassNullToReferenceParameterTest() {
        String code = """
                function takesString(s: string): void = stringStorage.add(s);
                function takesObject(o: Java::java.lang.Object): void {
                    boolStorage.add(o == null);
                }
                
                takesString(null);
                takesObject(null);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        List<String> list = new ArrayList<>();
        list.add(null);
        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, list);
        Assertions.assertIterableEquals(ApiRoot.boolStorage.list, List.of(true));
    }

    @Test
    public void stringAsNullTest() {
        String code = """
                let s: string = null;
                stringStorage.add(s);
                stringStorage.add(null);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        List<String> list = new ArrayList<>();
        list.add(null);
        list.add(null);
        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, list);
    }

    @Test
    public void conditionalExpressionTest() {
        String code = """
                let b: boolean = true;
                let s: string = b ? null : "123";
                stringStorage.add(s);
                b = false;
                stringStorage.add(b ? null : "456");
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        List<String> list = new ArrayList<>();
        list.add(null);
        list.add("456");
        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, list);
    }

    @Test
    public void conditionalExpressionWithDifferentReferenceTypesTest() {
        String code = """
                typealias JObject = Java::java.lang.Object;
                typealias JString = Java::java.lang.String;
                
                let o: JObject = new JString("hi");
                let cond: boolean = true;
                
                // both sides null
                let s1: string = cond ? null : null;
                
                // null vs string
                let s2: string = cond ? "a" : null;
                let s3: string = cond ? null : "b";
                
                // null vs Java::String
                let js: JString = cond ? null : new JString("x");
                
                stringStorage.add(s1);
                stringStorage.add(s2);
                stringStorage.add(s3);
                stringStorage.add(js);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        List<String> list = new ArrayList<>();
        list.add(null);
        list.add("a");
        list.add(null);
        list.add(null);

        Assertions.assertIterableEquals(
                ApiRoot.stringStorage.list,
                list);
    }

    @Test
    public void conditionalExpressionIncompatibleTypesWithNullTest() {
        String code = """
                let b: boolean = true;
                let x = ⟦b ? null : 42⟧;
                """;

        comparator.assertDiagnostics(
                ApiRoot.class, code, "⟦⟧",
                BinderErrors.CannotDetermineConditionalExpressionType,
                "null", "int");
    }

    @Test
    public void nullCheckTest() {
        String code = """
                function func1(): string = null;
                function func2(): string = "00";
                
                boolStorage.add(func1() == null);
                boolStorage.add(func1() != null);
                boolStorage.add(func2() == null);
                boolStorage.add(func2() != null);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.boolStorage.list, List.of(true, false, false, true));
    }

    @Test
    public void nullEqualsNullTest() {
        String code = """
                boolStorage.add(null == null);
                boolStorage.add(null != null);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.boolStorage.list, List.of(true, false));
    }

    @Test
    public void nullEqualityVsValueTypesTest() {
        String code = """
                boolStorage.add(null == 0);
                boolStorage.add(0 == null);
                boolStorage.add(null != 0);
                boolStorage.add(0 != null);

                boolStorage.add(null == 0.0);
                boolStorage.add(0.0 == null);
                boolStorage.add(null != 0.0);
                boolStorage.add(0.0 != null);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(
                ApiRoot.boolStorage.list,
                List.of(
                        false, false, true, true,
                        false, false, true, true));
    }

    @Test
    public void nullEqualityWithReferencesTest() {
        String code = """
                let a: string = null;
                let b: string = null;
                let c: string = "x";
                
                boolStorage.add(a == null);
                boolStorage.add(null == b);
                boolStorage.add(a == b);
                boolStorage.add(a == c);
                boolStorage.add(c != null);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(
                ApiRoot.boolStorage.list,
                List.of(true, true, true, false, true));
    }

    @Test
    public void isOperatorWithNullAndAliasesTest() {
        String code = """
                typealias JString = Java::java.lang.String;
                
                let a: Java::java.lang.Object = null;
                let b: Java::java.lang.Object = new JString("hi");
                
                boolStorage.add(a is string);   // null
                boolStorage.add(a is JString);  // null
                boolStorage.add(b is string);   // underlying java.lang.String
                boolStorage.add(b is JString);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(
                ApiRoot.boolStorage.list,
                List.of(false, false, true, true));
    }

    @Test
    public void asOperatorWithNullAndAliasesTest() {
        String code = """
                typealias JString = Java::java.lang.String;
                
                let a: Java::java.lang.Object = null;
                let b: Java::java.lang.Object = new JString("hi");
                
                let s1: string = a as string;
                let s2: JString = a as JString;
                let s3: string = b as string;
                let s4: JString = b as JString;
                
                stringStorage.add(s1);
                stringStorage.add(s2);
                stringStorage.add(s3);
                stringStorage.add(s4);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(
                ApiRoot.stringStorage.list,
                Arrays.asList(null, null, "hi", "hi"));
    }

    @Test
    public void indexerOnNullThrowsTest() {
        String code = """
                let s: string = null;
                let c: char = s[0];
                """;

        Runnable program = compile(ApiRoot.class, code);

        Assertions.assertThrows(NullPointerException.class, program::run);
    }

    @Test
    public void lengthOnNullThrowsTest() {
        String code = """
                let s: string = null;
                let len: int = s.length;
                """;

        Runnable program = compile(ApiRoot.class, code);

        Assertions.assertThrows(NullPointerException.class, program::run);
    }

    @Test
    public void arraysWithNullsTest() {
        String code = """
                let arr: string[] = new string[3];
                arr[0] = null;
                arr[1] = "x";
                arr[2] = null;
                
                for (let i: int = 0; i < 3; i++) {
                    stringStorage.add(arr[i]);
                }
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(
                ApiRoot.stringStorage.list,
                Arrays.asList(null, "x", null));
    }

    @Test
    public void letNullTest() {
        String code = """
                ⟦let⟧ x = null;
                """;

        comparator.assertDiagnostics(
                ApiRoot.class, code, "⟦⟧",
                BinderErrors.LetNull);
    }

    @Test
    public void nullMembersTest() {
        String code = """
                null⟦.⟧abc();
                """;

        comparator.assertDiagnostics(
                ApiRoot.class, code, "⟦⟧",
                BinderErrors.CannotAccessNullMembers);
    }

    public static class ApiRoot {
        public static BoolStorage boolStorage;
        public static IntStorage intStorage;
        public static FloatStorage floatStorage;
        public static StringStorage stringStorage;
    }
}
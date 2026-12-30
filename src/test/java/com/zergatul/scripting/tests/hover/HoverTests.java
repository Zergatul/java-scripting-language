package com.zergatul.scripting.tests.hover;

import com.zergatul.scripting.Getter;
import com.zergatul.scripting.PropertyDescription;
import com.zergatul.scripting.documentation.DocumentationProvider;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import com.zergatul.scripting.tests.framework.ComparatorTest;
import com.zergatul.scripting.type.*;
import org.junit.jupiter.api.Test;

import java.util.List;

public class HoverTests extends ComparatorTest {

    @Test
    public void booleanLiteralTest() {
        assertHover("""
                let x = <cursor>true;
                """,
                4,
                List.of(
                        "boolean",
                        new DocumentationProvider().getTypeDocs(SBoolean.instance)));
    }

    @Test
    public void charLiteralTest() {
        assertHover("""
                let x = <cursor>'a';
                """,
                3,
                List.of(
                        "char",
                        new DocumentationProvider().getTypeDocs(SChar.instance)));
    }

    @Test
    public void int32LiteralTest() {
        assertHover("""
                let x = <cursor>1234;
                """,
                4,
                List.of(
                        "int",
                        new DocumentationProvider().getTypeDocs(SInt.instance)));
    }

    @Test
    public void int64LiteralTest() {
        assertHover("""
                let x = <cursor>123L;
                """,
                4,
                List.of(
                        "long",
                        new DocumentationProvider().getTypeDocs(SInt64.instance)));
    }

    @Test
    public void floatLiteralTest() {
        assertHover("""
                let x = <cursor>0.03;
                """,
                4,
                List.of(
                        "float",
                        new DocumentationProvider().getTypeDocs(SFloat.instance)));
    }

    @Test
    public void stringLiteralTest() {
        assertHover("""
                let x = <cursor>"aa";
                """,
                4,
                List.of(
                        "string",
                        new DocumentationProvider().getTypeDocs(SString.instance)));
    }

    @Test
    public void localVariableTest() {
        assertHover("""
                let <cursor>x = "aa";
                """,
                1,
                List.of("(local variable) x: string"));
    }

    @Test
    public void inferredJavaMethodTest() {
        assertHover("import java.util.List; let <cursor>names = List::of(\"a\", \"b\");", 5,
                List.of("(local variable) names: java.util.List<string>"));
        assertHover("import java.util.List; let <cursor>upper = List::of(\"a\").stream().map(x => x.toUpper());", 5,
                List.of("(local variable) upper: java.util.stream.Stream<string>"));
    }

    @Test
    public void parameterTest() {
        assertHover("""
                function func(a: int): void {
                    <cursor>a
                }
                """,
                1,
                List.of("(parameter) a: int"));
    }

    @Test
    public void externalStaticConstantTest() {
        assertHover("""
                <cursor>intStorage
                """,
                10,
                List.of("(external static constant) intStorage: com.zergatul.scripting.tests.compiler.helpers.IntStorage"));
    }

    @Test
    public void binaryOperationTest1() {
        assertHover("""
                let x = 1 <cursor>+ 2;
                """,
                1,
                List.of("operator [+](left: int, right: int): int"));
    }

    @Test
    public void binaryOperationTest2() {
        assertHover("""
                let x = [1, 2, 3] <cursor>+ 4;
                """,
                1,
                List.of("operator [+](left: int[], right: int): int[]"));
    }

    @Test
    public void classTest() {
        assertHover("""
                class MyType {}
                let <cursor>x: MyType;
                """,
                1,
                List.of("(local variable) x: MyType"));
    }

    @Test
    public void functionTest() {
        assertHover("""
                function func(abc: int): void{}
                <cursor>func();
                """,
                4,
                List.of("(function) func(abc: int): void"));
    }

    @Test
    public void methodTest() {
        assertHover("""
                "".<cursor>contains("");
                """,
                8,
                List.of("string.contains(str: string): boolean"));
    }

    @Test
    public void inferredMethodReferenceTest() {
        assertHover("""
                let check = "abc".<cursor>contains;
                """,
                8,
                List.of("string.contains(str: string): boolean"));
        assertHover("""
                let <cursor>check = "abc".contains;
                """,
                5,
                List.of("(local variable) check: string => boolean"));
    }

    @Test
    public void methodReferenceWithExplicitTypeTest() {
        assertHover("""
                let slice: int => string = "abc".<cursor>substring;
                """,
                9,
                List.of("string.substring(beginIndex: int): string"));
    }

    @Test
    public void inferredFunctionReferenceTest() {
        assertHover("""
                function twice(value: int): int = value * 2;
                let transform = <cursor>twice;
                """,
                5,
                List.of("(function) twice(value: int): int"));
    }

    @Test
    public void methodDocumentationTest() {
        assertHover("""
                "".<cursor>matches("");
                """,
                7,
                List.of(
                        "string.matches(regex: string): boolean",
                        "Returns true if string instance matches specified regex.\n" +
                        "For more documentation check https://docs.oracle.com/javase/8/docs/api/java/util/regex/Pattern.html\n"));
    }

    @Test
    public void fieldPropertyDocumentationTest() {
        assertHover("""
                let value: TestType;
                value.<cursor>field;
                """,
                TestType.class,
                5,
                List.of(
                        "(property) TestType.field: int",
                        "Field description."));
    }

    @Test
    public void getterPropertyDocumentationTest() {
        assertHover("""
                let value: TestType;
                value.<cursor>property;
                """,
                TestType.class,
                8,
                List.of(
                        "(property) TestType.property: int",
                        "Getter description."));
    }

    @Test
    public void extensionTest1() {
        assertHover("""
                extension(int) {
                    next(): int = <cursor>this + 1;
                }
                """,
                4,
                List.of("this: int"));
    }

    @Test
    public void extensionTest2() {
        assertHover("""
                extension(int) {
                    next(): int = this + 1;
                }
                
                (0).<cursor>next();
                """,
                4,
                List.of("(extension) int.next(): int"));
    }

    @Test
    public void baseKeywordInvalidExpressionTest() {
        assertHover("""
                class ClassA {
                    method(): void {}
                }
                class ClassB : ClassA {
                    method2(): void {
                        <cursor>base.
                    }
                }
                """,
                4,
                List.of("base: ClassA"));
    }

    @Test
    public void baseKeywordValidExpressionTest() {
        assertHover("""
                class ClassA {
                    method(): void {}
                }
                class ClassB : ClassA {
                    method2(): void {
                        <cursor>base.method();
                    }
                }
                """,
                4,
                List.of("base: ClassA"));
    }

    @Test
    public void classInitializerTest1() {
        assertHover("""
                class ClassA {
                    constructor(x: int) {}
                }
                class ClassB : ClassA {
                    constructor(a: int, b: int) : <cursor>base(a + b) {}
                }
                """,
                4,
                List.of("constructor ClassA(x: int)"));
    }

    @Test
    public void classInitializerTest2() {
        assertHover("""
                class ClassA {
                    constructor(x: int) {}
                    constructor(x: int, y: int) : <cursor>this(x + y) {}
                }
                """,
                4,
                List.of("constructor ClassA(x: int)"));
    }

    @Test
    public void importedTypeTest() {
        assertHover("import java.util.*; let names: List<string> = new <cursor>ArrayList<>();", 9,
                List.of("java.util.ArrayList<string>"));
        assertHover("import java.util.*; let list: <cursor>List<string>;", 4, List.of("java.util.List<string>"));
        assertHover("import java.util.Collections; Collections::<cursor>emptyList<string>();", 9,
                List.of("java.util.Collections.emptyList(): java.util.List<string>"));
        assertHover("import java.util.*; let names: List<string> = Collections::<cursor>emptyList();", 9,
                List.of("java.util.Collections.emptyList(): java.util.List<string>"));
        assertHover("import java.util.*; new ArrayList<string>(Collections::<cursor>emptyList());", 9,
                List.of("java.util.Collections.emptyList(): java.util.List<string>"));
        assertHover("import java.lang.Math; <cursor>Math::abs(-1);", 4, List.of("java.lang.Math"));
        assertHover("import <cursor>java.util.ArrayList;", 19, List.of("java.util.ArrayList"));
        assertHover("import java.util.*; let list: <cursor>ArrayList;", 9, List.of("java.util.ArrayList"));
    }

    @Test
    public void typeAliasTest1() {
        assertHover("""
                type Int = int;
                let i: <cursor>Int = 123;
                """,
                3,
                List.of("type Int = int"));
    }

    @Test
    public void typeAliasTest2() {
        assertHover("""
                type Int1 = Int2;
                type Int2 = Int3;
                type Int3 = Int4;
                type Int4 = int;
                let i: <cursor>Int1 = 123;
                """,
                4,
                List.of("type Int1 = int"));
    }

    @Test
    public void patternVariableTest() {
        assertHover("""
                type ArrayList = Java::java.util.ArrayList;
                if (new ArrayList().get(0) is string <cursor>str) {}
                """,
                3,
                List.of("(local variable) str: string"));
    }

    private static void assertHover(String code, int length, List<String> expected) {
        HoverTestHelper.assertHover(code, ApiRoot.class, length, expected);
    }

    private static void assertHover(String code, Class<?> customType, int length, List<String> expected) {
        HoverTestHelper.assertHover(code, ApiRoot.class, customType, length, expected);
    }

    @SuppressWarnings("unused")
    private static class ApiRoot {
        public static IntStorage intStorage;
    }

    @SuppressWarnings("unused")
    @CustomType(name = "TestType")
    public static class TestType {

        @PropertyDescription("Field description.")
        public int field;

        @Getter(name = "property")
        @PropertyDescription("Getter description.")
        public int getProperty() {
            return 0;
        }
    }
}
package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.DiagnosticMessage;
import com.zergatul.scripting.SingleLineTextRange;
import com.zergatul.scripting.binding.BinderErrors;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import com.zergatul.scripting.tests.compiler.helpers.StringStorage;
import com.zergatul.scripting.tests.framework.ComparatorTest;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.compile;
import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.getDiagnostics;

public class TypeAliasTests extends ComparatorTest {

    @BeforeEach
    public void clean() {
        ApiRoot.intStorage = new IntStorage();
        ApiRoot.stringStorage = new StringStorage();
    }

    @Test
    public void variableTest() {
        String code = """
                typealias Int = int;
                
                let i: Int = 123;
                intStorage.add(i);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.intStorage.list, List.of(123));
    }

    @Test
    public void parameterTest() {
        String code = """
                typealias str = string;
                function double(s: str): str = s + s;
                
                stringStorage.add(double("x"));
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, List.of("xx"));
    }

    @Test
    public void javaTypeTest() {
        String code = """
                typealias Class1 = Java::com.zergatul.scripting.tests.compiler.TypeAliasTests$Class1;
                typealias Class2 = Java::com.zergatul.scripting.tests.compiler.TypeAliasTests$Class2;
                
                let c1 = new Class1();
                let c2 = new Class2();
                stringStorage.add(c1.getValue() + c2.getValue());
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, List.of("Value1Value2"));
    }

    @Test
    public void javaTypeStaticMemberTest() {
        String code = """
                typealias Class1 = Java::com.zergatul.scripting.tests.compiler.TypeAliasTests$Class1;
                typealias Class2 = Java::com.zergatul.scripting.tests.compiler.TypeAliasTests$Class2;
                
                stringStorage.add(Class1.FIELD_S);
                stringStorage.add(Class1.staticMethod());
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(ApiRoot.stringStorage.list, List.of("Str", "Static"));
    }

    @Test
    public void forwardArrayAliasTest() {
        compile(ApiRoot.class, """
                typealias Matrix = Row[];
                typealias Row = Element[];
                typealias Element = Number;
                typealias Number = int;

                let row: Row = [10, 20];
                let matrix: Matrix = [row];
                intStorage.add(matrix[0][1]);
                """).run();

        Assertions.assertEquals(List.of(20), ApiRoot.intStorage.list);
    }

    @Test
    public void forwardFunctionAliasesTest() {
        compile(ApiRoot.class, """
                typealias Apply = (Value => Result, Value[]) => Result;
                typealias Result = Text;
                typealias Value = int;
                typealias Text = string;

                let apply: Apply = (mapper, values) => mapper(values[0]);
                stringStorage.add(apply(x => x.toString(), [42]));
                """).run();

        Assertions.assertEquals(List.of("42"), ApiRoot.stringStorage.list);
    }

    @Test
    public void longForwardChainTest() {
        StringBuilder code = new StringBuilder("typealias Items = T0[];\n");
        for (int i = 0; i < 5000; i++) {
            code.append("typealias T").append(i).append(" = T").append(i + 1).append(";\n");
        }
        code.append("""
                typealias T5000 = int;
                let items: Items = [42];
                intStorage.add(items[0]);
                """);

        compile(ApiRoot.class, code.toString()).run();
        Assertions.assertEquals(List.of(42), ApiRoot.intStorage.list);
    }

    @Test
    public void recursiveArrayAliasTest() {
        comparator.assertDiagnostics(ApiRoot.class, """
                ⟦typealias Items = Items[];⟧
                """, "⟦⟧", BinderErrors.TypeAliasLoop);
    }

    @Test
    public void recursiveFunctionAliasTest() {
        comparator.assertDiagnostics(ApiRoot.class, """
                ⟦typealias Callback = (Callback, Callback) => Callback;⟧
                """, "⟦⟧", BinderErrors.TypeAliasLoop);
    }

    @Test
    public void mixedAliasCycleTest() {
        comparator.assertDiagnostics(ApiRoot.class, """
                typealias Callbacks = Callback[];
                typealias Callback = (int) => Result;
                ⟦typealias Result = Callbacks;⟧
                """, "⟦⟧", BinderErrors.TypeAliasLoop);
    }

    @Test
    public void missingNestedTypeTest() {
        comparator.assertDiagnostics(ApiRoot.class, """
                typealias Callback = (Items, Items) => Items;
                typealias Items = ⟦Missing⟧[];
                """, "⟦⟧", BinderErrors.TypeNotDefined, "Missing");
    }

    @Test
    public void selfReferenceTest() {
        String code = """
                typealias MyType = MyType;
                """;

        comparator.assertEquals(
                List.of(
                        new DiagnosticMessage(BinderErrors.TypeAliasLoop, new SingleLineTextRange(1, 1, 0, 26))),
                getDiagnostics(ApiRoot.class, code));
    }

    @Test
    public void circularReferenceTest() {
        String code = """
                typealias MyType1 = MyType2;
                typealias MyType2 = MyType1;
                """;

        comparator.assertEquals(
                List.of(
                        new DiagnosticMessage(BinderErrors.TypeAliasLoop, new SingleLineTextRange(2, 1, 29, 28))),
                getDiagnostics(ApiRoot.class, code));
    }

    @Test
    public void redeclarationTest() {
        String code = """
                typealias MyType = int;
                typealias MyType = string;
                """;

        comparator.assertEquals(
                List.of(
                        new DiagnosticMessage(BinderErrors.SymbolAlreadyDeclared, new SingleLineTextRange(2, 11, 34, 6), "MyType")),
                getDiagnostics(ApiRoot.class, code));
    }

    public static class ApiRoot {
        public static IntStorage intStorage;
        public static StringStorage stringStorage;
    }

    @SuppressWarnings("unused")
    public static class Class1 {

        public final static String FIELD_S = "Str";

        public static String staticMethod() {
            return "Static";
        }

        public String getValue() {
            return "Value1";
        }

    }

    @SuppressWarnings("unused")
    public static class Class2 {
        public String getValue() {
            return "Value2";
        }
    }
}
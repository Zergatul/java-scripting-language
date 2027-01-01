package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.HideObjectMethods;
import com.zergatul.scripting.ScriptApi;
import com.zergatul.scripting.binding.BinderErrors;
import com.zergatul.scripting.tests.compiler.helpers.BoolStorage;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import com.zergatul.scripting.tests.compiler.helpers.StringStorage;
import com.zergatul.scripting.tests.framework.ComparatorTest;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.compile;

public class JavaClassesTests extends ComparatorTest {

    @BeforeEach
    public void clean() {
        ApiRoot.boolStorage = new BoolStorage();
        ApiRoot.intStorage = new IntStorage();
        ApiRoot.stringStorage = new StringStorage();
        ApiRoot.class3 = new Class3();
    }

    @Test
    public void inheritedMethodTest() {
        String code = """
                class3.do1(5);
                class3.do2(5);
                class3.do3(5);
                """;

        Runnable program = compile(ApiRoot.class, code);
        program.run();

        Assertions.assertIterableEquals(
                ApiRoot.intStorage.list,
                List.of(5, 15, 105));
    }

    @Test
    public void inheritedObjectMethodsTest() {
        Runnable program = compile(ApiRoot.class, """
                class3.notify();
                class3.notifyAll();
                intStorage.add(class3.hashCode());
                let describe = class3.toString;
                stringStorage.add(describe());
                stringStorage.add(class3.getClass().getName());
                boolStorage.add(class3.equals(class3));
                """);

        synchronized (ApiRoot.class3) {
            program.run();
        }

        Assertions.assertEquals(List.of(ApiRoot.class3.hashCode()), ApiRoot.intStorage.list);
        Assertions.assertEquals(List.of(ApiRoot.class3.toString(), Class3.class.getName()), ApiRoot.stringStorage.list);
        Assertions.assertEquals(List.of(true), ApiRoot.boolStorage.list);
    }

    @Test
    public void interfaceAndScriptObjectMethodsTest() {
        compile(ApiRoot.class, """
                type Named = Java::com.zergatul.scripting.tests.compiler.JavaClassesTests$Named;
                class Item : Named {
                    getHash(): int = hashCode();
                }
                let item = new Item();
                let named: Named = item;
                boolStorage.add(named.hashCode() == item.getHash());
                boolStorage.add(named.toString() == item.toString());
                boolStorage.add(named.equals(item));
                """).run();

        Assertions.assertEquals(List.of(true, true, true), ApiRoot.boolStorage.list);
    }

    @Test
    public void builtInObjectMethodsTest() {
        compile(ApiRoot.class, """
                let array = [1, 2];
                let f: int => int = x => x;
                boolStorage.add(array.equals(array));
                boolStorage.add(f.equals(f));
                stringStorage.add("text".toString());
                """).run();

        Assertions.assertEquals(List.of(true, true), ApiRoot.boolStorage.list);
        Assertions.assertEquals(List.of("text"), ApiRoot.stringStorage.list);
    }

    @Test
    public void extensionCannotReplaceInheritedObjectMethodTest() {
        comparator.assertDiagnostics(ApiRoot.class, """
                class Item {}
                extension(Item) {
                    ⟦toString⟧(): string = "item";
                }
                """, "⟦⟧", BinderErrors.MethodAlreadyDeclared);
    }

    @Test
    public void scriptApiDisplayNameTest() {
        comparator.assertDiagnostics(ApiRoot.class, "let obj = class3; obj.⟦missing⟧();",
                "⟦⟧", BinderErrors.MemberDoesNotExist, "Class3", "missing");
        comparator.assertDiagnostics(ApiRoot.class, "let obj: ⟦Class3⟧ = class3;",
                "⟦⟧", BinderErrors.TypeNotDefined, "Class3");
    }

    public interface Named {
        String toString();
    }

    public static class ApiRoot {
        public static BoolStorage boolStorage;
        public static IntStorage intStorage;
        public static StringStorage stringStorage;
        public static Class3 class3;
    }

    @HideObjectMethods
    @SuppressWarnings("unused")
    public static class Class3 extends Class2 {
        public void do3(int value) {
            ApiRoot.intStorage.add(100 + value);
        }
    }

    @SuppressWarnings("unused")
    @ScriptApi
    public static class Class2 extends Class1 {
        public void do2(int value) {
            ApiRoot.intStorage.add(10 + value);
        }
    }

    @SuppressWarnings("unused")
    public static class Class1 {
        public void do1(int value) {
            ApiRoot.intStorage.add(value);
        }
    }
}
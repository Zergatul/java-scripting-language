package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.binding.BinderErrors;
import com.zergatul.scripting.compiler.CompilationParametersBuilder;
import com.zergatul.scripting.compiler.Compiler;
import com.zergatul.scripting.compiler.JavaInteropPolicy;
import com.zergatul.scripting.tests.compiler.helpers.IntStorage;
import com.zergatul.scripting.tests.framework.ComparatorTest;
import com.zergatul.scripting.type.CustomType;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import static com.zergatul.scripting.tests.compiler.helpers.CompilerHelper.*;

public class ImportTests extends ComparatorTest {

    @BeforeEach
    public void clean() {
        ApiRoot.intStorage = new IntStorage();
    }

    @Test
    public void explicitAndWildcardTest() {
        compile(ApiRoot.class, """
                import java.lang.Math;
                import java.util.*;
                type Lists = ArrayList[];
                function count(list: ArrayList): int = list.size();
                let lists: Lists = new ArrayList[] { new ArrayList() };
                lists[0].add("entry");
                intStorage.add(count(lists[0]));
                intStorage.add(Math::abs(-10));
                intStorage.add(Math.abs(-7));
                """).run();
        Assertions.assertEquals(List.of(1, 10, 7), ApiRoot.intStorage.list);
    }

    @Test
    public void importedStringHasJavaMembersTest() {
        compile(ApiRoot.class, """
                import java.lang.String;
                import java.lang.Object;
                let obj: Object = "abc";
                let javaString: String = obj as String;
                intStorage.add(javaString.length());
                if (obj is String value) {
                    intStorage.add(value.length());
                }
                """).run();
        Assertions.assertEquals(List.of(3, 3), ApiRoot.intStorage.list);
    }

    @Test
    public void nestedClassAndKeywordPackageTest() {
        compile(ApiRoot.class, """
                import java.util.AbstractMap$SimpleEntry;
                import java.util.function.Supplier;
                let entry = new SimpleEntry("key", 42);
                let supplier: Supplier = () => entry.getValue();
                intStorage.add(#cast(supplier.get(), int));
                """).run();
        Assertions.assertEquals(List.of(42), ApiRoot.intStorage.list);
    }

    @Test
    public void importedBaseClassTest() {
        compile(ApiRoot.class, """
                import java.util.*;
                class Items : ArrayList {}
                let items = new Items();
                items.add(1);
                intStorage.add(items.size());
                """).run();
        Assertions.assertEquals(List.of(1), ApiRoot.intStorage.list);
    }

    @Test
    public void explicitWinsOverWildcardsTest() {
        compile(ApiRoot.class, """
                import java.sql.*;
                import java.util.Date;
                import java.util.*;
                import java.util.Date;
                let date: Date = new Date();
                """).run();
    }

    @Test
    public void explicitImportShadowsCustomTypeTest() {
        compileWithCustomTypes(ApiRoot.class, """
                import java.util.HashMap;
                let map: HashMap = new HashMap();
                intStorage.add(map.size());
                """, CustomMap.class).run();
        Assertions.assertEquals(List.of(0), ApiRoot.intStorage.list);
    }

    @Test
    public void wildcardShadowingTest() {
        compileWithCustomTypes(ApiRoot.class, """
                import java.util.*;
                import java.util.*;
                type Date = int;
                class ArrayList { count(): int = 7; }
                let n: Date = 8;
                intStorage.add(n);
                intStorage.add(new ArrayList().count());
                intStorage.add(new HashMap().value());
                """, CustomMap.class).run();
        Assertions.assertEquals(List.of(8, 7, 42), ApiRoot.intStorage.list);
    }

    @Test
    public void unusedWildcardConflictsAreAllowedTest() {
        compile(ApiRoot.class, """
                import java.sql.*;
                import java.util.*;
                let list = new ArrayList();
                """).run();
    }

    @Test
    public void ambiguousWildcardTest() {
        for (String statement : List.of("let d: ⟦Date⟧;", "let d = new ⟦Date⟧();", "⟦Date⟧::valueOf(1);")) {
            comparator.assertDiagnostics(ApiRoot.class, "import java.util.*; import java.sql.*; " + statement,
                    "⟦⟧", BinderErrors.AmbiguousImport, "Date", "Java::java.util.Date", "Java::java.sql.Date");
        }
    }

    @Test
    public void explicitImportConflictTest() {
        comparator.assertDiagnostics(ApiRoot.class, """
                import java.util.Date;
                import ⟦java.sql.Date⟧;
                """, "⟦⟧", BinderErrors.SymbolAlreadyDeclared, "Date");
        for (String declaration : List.of("type Date = int;", "class Date {}")) {
            comparator.assertDiagnostics(ApiRoot.class, "import ⟦java.util.Date⟧; " + declaration,
                    "⟦⟧", BinderErrors.SymbolAlreadyDeclared, "Date");
        }
    }

    @Test
    public void missingClassTest() {
        comparator.assertDiagnostics(ApiRoot.class, "import ⟦java.util.NotAClass⟧;",
                "⟦⟧", BinderErrors.JavaTypeDoesNotExist, "java.util.NotAClass");
        comparator.assertDiagnostics(ApiRoot.class, "let s: ⟦String⟧;",
                "⟦⟧", BinderErrors.TypeNotDefined, "String");
    }

    @Test
    public void policyDeniesImportsBeforeLoadingTest() {
        Compiler compiler = compiler(new Policy(false, null));
        for (String code : List.of("import java.lang.Math;", "import java.lang.*;")) {
            var result = compiler.compileInstance(code);
            Assertions.assertFalse(result.isSuccess());
            Assertions.assertEquals(List.of(BinderErrors.JavaTypeNotAllowed.code()),
                    result.getDiagnostics().stream().map(d -> d.code).toList());
        }
    }

    @Test
    public void importedMethodsRespectVisibilityPolicyTest() {
        Compiler compiler = compiler(new Policy(true, getClass().getClassLoader()) {
            @Override
            public boolean isMethodVisible(Method method) {
                return method.getDeclaringClass() != Math.class && method.getDeclaringClass() != List.class;
            }
        });
        for (String code : List.of("import java.lang.Math; Math::abs(-1);", "import java.util.List; List::of<string>();")) {
            var result = compiler.compileInstance(code);
            Assertions.assertFalse(result.isSuccess());
            Assertions.assertEquals(List.of(BinderErrors.MemberDoesNotExist.code()),
                    result.getDiagnostics().stream().map(d -> d.code).toList());
        }
    }

    @Test
    public void wildcardCacheIsScopedToCompilationTest() {
        List<String> attempts = new ArrayList<>();
        ClassLoader loader = new ClassLoader(getClass().getClassLoader()) {
            @Override
            public Class<?> loadClass(String name) throws ClassNotFoundException {
                if (name.startsWith("missing.")) {
                    attempts.add(name);
                }
                return super.loadClass(name);
            }
        };
        Compiler compiler = compiler(new Policy(true, loader));
        for (int i = 0; i < 2; i++) {
            var result = compiler.compileInstance("""
                    import missing.*;
                    import java.util.*;
                    let a: ArrayList = new ArrayList();
                    let b: ArrayList = new ArrayList();
                    """);
            Assertions.assertTrue(result.isSuccess());
        }
        Assertions.assertEquals(List.of("missing.ArrayList", "missing.ArrayList"), attempts);
    }

    private static Compiler compiler(JavaInteropPolicy policy) {
        return new Compiler(new CompilationParametersBuilder().setRoot(ApiRoot.class).setPolicy(policy).build());
    }

    private static class Policy extends JavaInteropPolicy {
        private final boolean allowed;
        private final ClassLoader loader;

        Policy(boolean allowed, ClassLoader loader) {
            this.allowed = allowed;
            this.loader = loader;
        }

        @Override
        public boolean isMethodVisible(Method method) {
            return true;
        }

        @Override
        public boolean isJavaTypeUsageAllowed() {
            return allowed;
        }

        @Override
        public String getJavaTypeUsageError() {
            return "Access denied";
        }

        @Override
        public ClassLoader getClassLoader() {
            Assertions.assertTrue(allowed);
            return loader;
        }
    }

    @CustomType(name = "HashMap")
    public static class CustomMap {
        public int value() {
            return 42;
        }
    }

    public static class ApiRoot {
        public static IntStorage intStorage;
    }
}
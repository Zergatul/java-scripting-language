package com.zergatul.scripting.tests.compiler;

import com.zergatul.scripting.AsyncRunnable;
import com.zergatul.scripting.compiler.CompilationParametersBuilder;
import com.zergatul.scripting.compiler.Compiler;
import com.zergatul.scripting.compiler.InstanceCompilationResult;
import com.zergatul.scripting.type.SVoidType;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

public class CheatSheetTests {

    @Test
    public void runCheatSheet() throws Exception {
        String file = "cheat-sheet.cs";
        Compiler compiler = new Compiler(new CompilationParametersBuilder()
                .setRoot(Object.class)
                .setInterface(AsyncRunnable.class)
                .setAsyncReturnType(SVoidType.instance)
                .setSourceFile(file)
                .emitLineNumbers(true)
                .emitVariableNames(true)
                .build());
        InstanceCompilationResult result = compiler.compileInstance(Files.readString(Path.of(file)));
        Assertions.assertTrue(result.isSuccess(), () -> result.getDiagnostics().stream()
                .map(d -> file + ":" + d.range.getLine1() + ":" + d.range.getColumn1() + " " + d.code + " " + d.message)
                .collect(Collectors.joining("\n")));

        AsyncRunnable program = result.getProgram();
        for (int run = 1; run <= 2; run++) {
            program.run().get(5, TimeUnit.SECONDS);
            Assertions.assertEquals(run, program.getClass().getField("runs").getInt(null));
        }
    }
}
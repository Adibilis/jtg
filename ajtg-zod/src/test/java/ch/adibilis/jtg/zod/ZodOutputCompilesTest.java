package ch.adibilis.jtg.zod;

import ch.adibilis.jtg.config.GeneratorConfig;
import ch.adibilis.jtg.model.types.*;
import ch.adibilis.jtg.parser.SpringReflectionParser;
import ch.adibilis.jtg.validation.Validation;
import ch.adibilis.jtg.writer.GeneratorContext;
import ch.adibilis.jtg.writer.TypeScriptFile;
import ch.adibilis.jtg.zod.fixtures.MapSizeRequest;
import ch.adibilis.jtg.zod.fixtures.PresenceRequest;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Compiles the emitted schemas with tsc against zod 4, the way consumers do (core's
 * packages/api-types runs tsc on this output), then runs src/test/ts/runtime-check.ts.
 * <p>
 * String assertions in {@link ZodTypeWriterTest} pin what is emitted; they cannot tell that
 * {@code z.record(...).max(10)} does not exist in zod 4. This test can: it emits one field for
 * every constraint on every kind of field type, so a constraint emitted onto a schema that has
 * no such method fails here instead of in a consumer's build.
 * <p>
 * Needs node (20+, for the global File) and npm. Without them, or offline without an earlier
 * install, the test is skipped locally; on CI (CI set) it fails instead.
 */
class ZodOutputCompilesTest {

    private static final Path PROJECT = Path.of("src/test/ts");
    private static final Path WORK = Path.of("target/zod-compile");
    private static final List<String> PROJECT_FILES =
            List.of("package.json", "package-lock.json", "tsconfig.json", "runtime-check.ts");

    @Test
    void emittedSchemasCompileAgainstZod4AndEnforceMapBounds() throws Exception {
        boolean onCi = System.getenv("CI") != null;
        assumeTrue(onCi || commandAvailable("node", "--version") && commandAvailable(npm(), "--version"),
                "node/npm not on PATH: skipping the tsc check of the emitted zod schemas");

        prepareWorkDir();
        writeGeneratedFiles(generate());

        // Both packages, so an interrupted install is not taken for a finished one.
        if (!Files.exists(WORK.resolve("node_modules/zod/package.json"))
                || !Files.exists(WORK.resolve("node_modules/typescript/bin/tsc"))) {
            deleteRecursively(WORK.resolve("node_modules"));
            Result install = exec(npm(), "ci", "--no-audit", "--no-fund");
            // Offline without a cached install: nothing to check against. CI must not skip.
            assumeTrue(onCi || install.exitCode() == 0,
                    "npm ci failed (offline?), skipping the tsc check:\n" + install.output());
            assertSucceeded(install, npm() + " ci");
        }
        assertSucceeded(exec("node", "node_modules/typescript/bin/tsc", "-p", "."), "tsc");
        assertSucceeded(exec("node", "dist/runtime-check.js"), "runtime-check");
    }

    private List<TypeScriptFile> generate() {
        GeneratorConfig fixtureConfig = new GeneratorConfig(
                List.of("ch.adibilis.jtg.zod.fixtures"), List.of("/out"), false, "", null, Map.of(), List.of(), 0
        );
        SpringReflectionParser parser = new SpringReflectionParser(fixtureConfig);
        parser.resolveType(MapSizeRequest.class);
        parser.resolveType(PresenceRequest.class);

        Map<String, Type> types = new LinkedHashMap<>(parser.getNamedTypes());
        for (Type extra : constraintMatrix()) {
            String name = extra instanceof EnumType e ? e.name() : ((ObjectType) extra).getName();
            types.put("matrix." + name, extra);
        }
        return new ZodTypeWriter().generate(new GeneratorContext(List.of(), types, fixtureConfig));
    }

    /**
     * One field per (constraint, field type) pair, each both required and optional; a
     * self-referential type holding every field type, so its hand-written interface is checked
     * against what the schema infers; and RuntimeCases, which runtime-check.ts parses values
     * against.
     */
    private List<Type> constraintMatrix() {
        ObjectType ref = new ObjectType("MatrixRef", "matrix", List.of());
        ref.setFields(List.of(new Field("id", PrimitiveType.String, true, List.of())));

        EnumType color = new EnumType("MatrixColor", List.of("RED", "GREEN"), "matrix");

        List<Type> fieldTypes = new ArrayList<>();
        for (PrimitiveType p : PrimitiveType.values()) fieldTypes.add(p);
        fieldTypes.addAll(List.of(
                new ArrayType(PrimitiveType.String),
                new ArrayType(ref),
                new ArrayType(new OptionalType(PrimitiveType.String)),
                new MapType(PrimitiveType.String, PrimitiveType.String),
                new MapType(PrimitiveType.String, ref),
                new MapType(PrimitiveType.String, new ArrayType(PrimitiveType.Int)),
                new MapType(color, PrimitiveType.String),
                new MapType(color, ref),
                new OptionalType(PrimitiveType.String),
                new OptionalType(new MapType(PrimitiveType.String, PrimitiveType.Int)),
                new OptionalType(ref),
                color,
                ref,
                new TypeVar("T")
        ));

        ObjectType tree = new ObjectType("MatrixTree", "matrix", List.of());
        List<Field> treeFields = new ArrayList<>();
        List<Type> treeTypes = new ArrayList<>(fieldTypes);
        treeTypes.addAll(List.of(tree, new ArrayType(tree), new MapType(color, tree), new OptionalType(tree)));
        int t = 0;
        for (Type type : treeTypes) {
            treeFields.add(new Field("req" + t, type, true, List.of(new Validation.NotNull(""))));
            treeFields.add(new Field("opt" + t, type, false, List.of(new Validation.Size(0, 5, ""))));
            t++;
        }
        tree.setFields(treeFields);

        List<Validation> constraints = List.of(
                new Validation.Min(1, ""),
                new Validation.Max(10, "at most \"{value}\" \\ ten"),
                new Validation.Size(1, 10, ""),
                new Validation.Size(0, 10, "between {min} and {max}"),
                new Validation.Size(2, Integer.MAX_VALUE, ""),
                new Validation.NotBlank(""),
                new Validation.NotNull(""),
                new Validation.NotEmpty("must not be empty"),
                new Validation.Pattern("^https?://[a-z]+$|de|fr", ""),
                new Validation.Email("bad email")
        );

        List<Field> fields = new ArrayList<>();
        int i = 0;
        for (Validation constraint : constraints) {
            for (Type type : fieldTypes) {
                fields.add(new Field("req" + i, type, true, List.of(constraint)));
                fields.add(new Field("opt" + i, type, false, List.of(constraint)));
                i++;
            }
        }
        // Constraints combine on one field the way @NotEmpty @Size(max = 10) would.
        fields.add(new Field("combined", new MapType(PrimitiveType.String, PrimitiveType.String), true,
                List.of(new Validation.NotEmpty(""), new Validation.Size(0, 10, ""))));

        ObjectType matrix = new ObjectType("ConstraintMatrix", "matrix", List.of());
        matrix.setFields(fields);

        ObjectType runtime = new ObjectType("RuntimeCases", "matrix", List.of());
        runtime.setFields(List.of(
                new Field("amount", PrimitiveType.BigInt, true,
                        List.of(new Validation.Min(5, ""), new Validation.Max(10, "at most {value}"))),
                new Field("nick", new OptionalType(PrimitiveType.String), true, List.of(new Validation.Size(1, 5, ""))),
                new Field("tags", new MapType(PrimitiveType.String, PrimitiveType.String), true,
                        List.of(new Validation.Size(2, 5, "{min} to {max} tags"))),
                new Field("colors", new MapType(color, PrimitiveType.String), true,
                        List.of(new Validation.Size(0, 1, "")))
        ));
        return List.of(ref, tree, color, matrix, runtime);
    }

    private void prepareWorkDir() throws IOException {
        Files.createDirectories(WORK);
        for (String name : PROJECT_FILES) {
            Path source = PROJECT.resolve(name);
            Path target = WORK.resolve(name);
            // A changed lockfile invalidates node_modules from an earlier run.
            if (name.equals("package-lock.json") && Files.exists(target)
                    && Files.mismatch(source, target) != -1) {
                deleteRecursively(WORK.resolve("node_modules"));
            }
            Files.copy(source, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
        deleteRecursively(WORK.resolve("src"));
        deleteRecursively(WORK.resolve("dist"));
    }

    private void writeGeneratedFiles(List<TypeScriptFile> files) throws IOException {
        assertThat(files).extracting(TypeScriptFile::getRelativePath)
                .contains("types/common/MapSizeRequest.ts", "types/matrix/ConstraintMatrix.ts");
        for (TypeScriptFile file : files) {
            Path path = WORK.resolve("src").resolve(file.getRelativePath());
            Files.createDirectories(path.getParent());
            Files.writeString(path, file.getBody(), StandardCharsets.UTF_8);
        }
    }

    private record Result(int exitCode, String output) {}

    // Output goes to a file, not a pipe: reading a pipe blocks until the process exits, so the
    // timeout could never fire on a hung npm or tsc.
    private Result exec(String... command) throws Exception {
        Path log = WORK.resolve("exec.log");
        Process process = new ProcessBuilder(command)
                .directory(WORK.toFile())
                .redirectErrorStream(true)
                .redirectOutput(log.toFile())
                .start();
        if (!process.waitFor(5, TimeUnit.MINUTES)) {
            process.destroyForcibly().waitFor();
            throw new AssertionError(String.join(" ", command) + " timed out:\n" + Files.readString(log));
        }
        return new Result(process.exitValue(), Files.readString(log));
    }

    private static void assertSucceeded(Result result, String what) {
        assertThat(result.exitCode())
                .withFailMessage("%s failed (exit %d):%n%s", what, result.exitCode(), result.output())
                .isZero();
    }

    private static boolean commandAvailable(String... command) {
        try {
            Process process = new ProcessBuilder(command)
                    .redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .start();
            if (!process.waitFor(30, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return false;
            }
            return process.exitValue() == 0;
        } catch (IOException | InterruptedException e) {
            return false;
        }
    }

    private static String npm() {
        return System.getProperty("os.name").toLowerCase(Locale.ROOT).startsWith("windows") ? "npm.cmd" : "npm";
    }

    private static void deleteRecursively(Path root) throws IOException {
        if (!Files.exists(root)) return;
        try (Stream<Path> walk = Files.walk(root)) {
            for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(p);
            }
        }
    }
}

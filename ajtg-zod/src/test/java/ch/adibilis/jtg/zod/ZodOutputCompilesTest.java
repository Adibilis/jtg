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
 * Needs node and npm. Without them the test is skipped locally and fails on CI (CI set).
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

        if (!Files.isDirectory(WORK.resolve("node_modules/zod"))) {
            run(npm(), "ci", "--no-audit", "--no-fund");
        }
        run("node", "node_modules/typescript/bin/tsc", "-p", ".");
        run("node", "dist/runtime-check.js");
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
     * One field per (constraint, field type) pair, required and optional alike, plus a
     * referenced object, an enum and a self-referential type so imports and z.lazy() are
     * compiled too.
     */
    private List<Type> constraintMatrix() {
        ObjectType ref = new ObjectType("MatrixRef", "matrix", List.of());
        ref.setFields(List.of(new Field("id", PrimitiveType.String, true, List.of())));

        ObjectType tree = new ObjectType("MatrixTree", "matrix", List.of());
        tree.setFields(List.of(
                new Field("name", PrimitiveType.String, true, List.of(new Validation.Size(1, 10, ""))),
                new Field("children", new ArrayType(tree), false, List.of(new Validation.Size(0, 5, "")))
        ));

        EnumType color = new EnumType("MatrixColor", List.of("RED", "GREEN"), "matrix");

        List<Validation> constraints = List.of(
                new Validation.Min(1, ""),
                new Validation.Max(10, "at most \"10\" \\ ten"),
                new Validation.Size(1, 10, ""),
                new Validation.Size(0, 10, "between 0 and 10"),
                new Validation.Size(2, Integer.MAX_VALUE, ""),
                new Validation.NotBlank(""),
                new Validation.NotNull(""),
                new Validation.NotEmpty("must not be empty"),
                new Validation.Pattern("^https?://[a-z]+$|de|fr", ""),
                new Validation.Email("bad email")
        );

        List<Type> fieldTypes = new ArrayList<>();
        for (PrimitiveType p : PrimitiveType.values()) fieldTypes.add(p);
        fieldTypes.addAll(List.of(
                new ArrayType(PrimitiveType.String),
                new ArrayType(ref),
                new MapType(PrimitiveType.String, PrimitiveType.String),
                new MapType(PrimitiveType.String, ref),
                new MapType(PrimitiveType.String, new ArrayType(PrimitiveType.Int)),
                new OptionalType(PrimitiveType.String),
                new OptionalType(new MapType(PrimitiveType.String, PrimitiveType.Int)),
                color,
                ref,
                new TypeVar("T")
        ));

        List<Field> fields = new ArrayList<>();
        int i = 0;
        for (Validation constraint : constraints) {
            for (Type type : fieldTypes) {
                fields.add(new Field("f" + i, type, i % 2 == 0, List.of(constraint)));
                i++;
            }
        }
        // Constraints combine on one field the way @NotEmpty @Size(max = 10) would.
        fields.add(new Field("combined", new MapType(PrimitiveType.String, PrimitiveType.String), true,
                List.of(new Validation.NotEmpty(""), new Validation.Size(0, 10, ""))));

        ObjectType matrix = new ObjectType("ConstraintMatrix", "matrix", List.of());
        matrix.setFields(fields);
        return List.of(ref, tree, color, matrix);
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

    private void run(String... command) throws Exception {
        Process process = new ProcessBuilder(command)
                .directory(WORK.toFile())
                .redirectErrorStream(true)
                .start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        if (!process.waitFor(5, TimeUnit.MINUTES)) {
            process.destroyForcibly();
            throw new AssertionError(String.join(" ", command) + " timed out");
        }
        assertThat(process.exitValue())
                .withFailMessage("%s failed (exit %d):%n%s", String.join(" ", command), process.exitValue(), output)
                .isZero();
    }

    private static boolean commandAvailable(String... command) {
        try {
            Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
            process.getInputStream().readAllBytes();
            return process.waitFor(30, TimeUnit.SECONDS) && process.exitValue() == 0;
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

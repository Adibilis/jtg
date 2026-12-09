package ch.adibilis.jtg.writer;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TypeScriptFileTest {

    // Specifiers are built segment by segment and joined with '/', never with the platform
    // separator (Windows wrote '..\types\X'). These shapes cover every branch.

    @Test
    void sameDirectoryGetsADotSlashPrefix() {
        assertThat(new TypeScriptFile("types/order/A.ts").resolveImportPath(new TypeScriptFile("types/order/B.ts")))
                .isEqualTo("./B");
    }

    @Test
    void siblingDirectoryIsJoinedWithForwardSlashes() {
        assertThat(new TypeScriptFile("endpoints/OrderApi.ts").resolveImportPath(new TypeScriptFile("types/order/dto/X.ts")))
                .isEqualTo("../types/order/dto/X");
    }

    @Test
    void subdirectoryIsJoinedWithForwardSlashes() {
        assertThat(new TypeScriptFile("types/A.ts").resolveImportPath(new TypeScriptFile("types/order/dto/X.ts")))
                .isEqualTo("./order/dto/X");
    }
}

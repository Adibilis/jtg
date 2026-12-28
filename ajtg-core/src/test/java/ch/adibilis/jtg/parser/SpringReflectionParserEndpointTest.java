package ch.adibilis.jtg.parser;

import ch.adibilis.jtg.config.GeneratorConfig;
import ch.adibilis.jtg.model.endpoints.*;
import ch.adibilis.jtg.model.types.*;
import ch.adibilis.jtg.parser.fixtures.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SpringReflectionParserEndpointTest {

    private SpringReflectionParser parser;

    @BeforeEach
    void setUp() {
        GeneratorConfig config = new GeneratorConfig(
                List.of("ch.adibilis.jtg.parser.fixtures"),
                List.of("/out"), false, "", null, Map.of(), List.of(), 0
        );
        parser = new SpringReflectionParser(config);
    }

    @Test
    void parsesGetEndpoint() {
        List<Endpoint> endpoints = parser.parseController(TestUserController.class);
        Endpoint get = endpoints.stream()
                .filter(e -> e.getMethodName().equals("getUser"))
                .findFirst().orElseThrow();

        assertThat(get.getHttpMethod()).isEqualTo(HttpMethod.GET);
        assertThat(get.getUrl()).isEqualTo("/api/users/{id}");
        assertThat(get.getUrlArgs()).hasSize(1);
        assertThat(get.getUrlArgs().get(0).name()).isEqualTo("id");
        assertThat(get.getReturnType()).isInstanceOf(ObjectType.class);
        assertThat(get.getClassName()).isEqualTo("TestUserController");
    }

    @Test
    void parsesPostEndpoint() {
        List<Endpoint> endpoints = parser.parseController(TestUserController.class);
        Endpoint post = endpoints.stream()
                .filter(e -> e.getMethodName().equals("createUser"))
                .findFirst().orElseThrow();

        assertThat(post.getHttpMethod()).isEqualTo(HttpMethod.POST);
        assertThat(post.getUrl()).isEqualTo("/api/users");
        assertThat(post.getBody()).isInstanceOf(ObjectType.class);
    }

    @Test
    void parsesPutEndpointWithPathVarAndBody() {
        List<Endpoint> endpoints = parser.parseController(TestUserController.class);
        Endpoint put = endpoints.stream()
                .filter(e -> e.getMethodName().equals("updateUser"))
                .findFirst().orElseThrow();

        assertThat(put.getHttpMethod()).isEqualTo(HttpMethod.PUT);
        assertThat(put.getUrlArgs()).hasSize(1);
        assertThat(put.getBody()).isNotNull();
    }

    @Test
    void parsesDeleteWithVoidReturn() {
        List<Endpoint> endpoints = parser.parseController(TestUserController.class);
        Endpoint delete = endpoints.stream()
                .filter(e -> e.getMethodName().equals("deleteUser"))
                .findFirst().orElseThrow();

        assertThat(delete.getHttpMethod()).isEqualTo(HttpMethod.DELETE);
        assertThat(delete.getReturnType()).isEqualTo(PrimitiveType.Void);
    }

    @Test
    void parsesQueryParams() {
        List<Endpoint> endpoints = parser.parseController(TestUserController.class);
        Endpoint list = endpoints.stream()
                .filter(e -> e.getMethodName().equals("listUsers"))
                .findFirst().orElseThrow();

        assertThat(list.getParams()).hasSize(2);
        assertThat(list.getParams().get(0).name()).isEqualTo("filter");
        assertThat(list.getParams().get(0).required()).isTrue();
        assertThat(list.getParams().get(1).name()).isEqualTo("sort");
        assertThat(list.getParams().get(1).required()).isFalse();
    }

    @Test
    void parsesMultiplePaths() {
        List<Endpoint> endpoints = parser.parseController(TestUserController.class);
        List<Endpoint> activeEndpoints = endpoints.stream()
                .filter(e -> e.getMethodName().equals("getActiveUsers"))
                .toList();

        assertThat(activeEndpoints).hasSize(2);
        assertThat(activeEndpoints.get(0).getUrl()).isEqualTo("/api/users/active");
        assertThat(activeEndpoints.get(1).getUrl()).isEqualTo("/api/users/enabled");
    }

    @Test
    void unwrapsMono() {
        List<Endpoint> endpoints = parser.parseController(TestUserController.class);
        Endpoint patch = endpoints.stream()
                .filter(e -> e.getMethodName().equals("patchUser"))
                .findFirst().orElseThrow();

        assertThat(patch.getReturnType()).isInstanceOf(ObjectType.class);
        assertThat(((ObjectType) patch.getReturnType()).getName()).isEqualTo("SimpleDto");
    }

    @Test
    void unwrapsFluxToArray() {
        List<Endpoint> endpoints = parser.parseController(TestUserController.class);
        Endpoint stream = endpoints.stream()
                .filter(e -> e.getMethodName().equals("streamUsers"))
                .findFirst().orElseThrow();

        assertThat(stream.getReturnType()).isInstanceOf(ArrayType.class);
    }

    @Test
    void handlesRawResponseEntity() {
        List<Endpoint> endpoints = parser.parseController(TestUserController.class);
        Endpoint raw = endpoints.stream()
                .filter(e -> e.getMethodName().equals("rawEntity"))
                .findFirst().orElseThrow();

        assertThat(raw.getReturnType()).isEqualTo(PrimitiveType.Void);
    }

    // --- File upload ---

    @Test
    void parsesRequestPartAsFileParam() {
        List<Endpoint> endpoints = parser.parseController(TestFileUploadController.class);
        Endpoint upload = endpoints.stream()
                .filter(e -> e.getMethodName().equals("upload"))
                .findFirst().orElseThrow();

        assertThat(upload.getFileParams()).hasSize(1);
        assertThat(upload.getFileParams().get(0).name()).isEqualTo("file");
        assertThat(upload.getParams()).hasSize(1);
        assertThat(upload.getParams().get(0).name()).isEqualTo("description");
    }

    @Test
    void parsesMultipartFileParamAsFileParam() {
        List<Endpoint> endpoints = parser.parseController(TestFileUploadController.class);
        Endpoint multi = endpoints.stream()
                .filter(e -> e.getMethodName().equals("multiUpload"))
                .findFirst().orElseThrow();

        assertThat(multi.getFileParams()).hasSize(1);
        assertThat(multi.getFileParams().get(0).name()).isEqualTo("avatar");
        assertThat(multi.getParams()).hasSize(1);
        assertThat(multi.getParams().get(0).name()).isEqualTo("name");
    }

    // --- Pagination ---

    @Test
    void parsesPagedEndpoint() {
        List<Endpoint> endpoints = parser.parseController(TestPaginatedController.class);
        Endpoint ep = endpoints.get(0);

        assertThat(ep).isInstanceOf(PagedEndpoint.class);
        PagedEndpoint paged = (PagedEndpoint) ep;
        assertThat(paged.getPageVariable()).isEqualTo("page");
        assertThat(paged.getPageSizeVariable()).isEqualTo("size");
        // page and size should NOT be in regular params
        assertThat(paged.getParams()).hasSize(1);
        assertThat(paged.getParams().get(0).name()).isEqualTo("filter");
    }

    // --- @RequestHeader ---

    @Test
    void parsesRequestHeaderWithConstantValueAsRequiredHeaderParam() {
        List<Endpoint> endpoints = parser.parseController(TestReplaceController.class);
        Endpoint replace = endpoints.stream()
                .filter(e -> e.getMethodName().equals("replace"))
                .findFirst().orElseThrow();

        assertThat(replace.getHeaders()).hasSize(1);
        HeaderParam header = replace.getHeaders().get(0);
        assertThat(header.field().name()).isEqualTo("ifMatch");
        assertThat(header.headerName()).isEqualTo("If-Match");
        assertThat(header.field().required()).isTrue();

        // Must NOT also be emitted as a query param (the bug this fixes).
        assertThat(replace.getParams()).isEmpty();
        assertThat(replace.getUrlArgs()).hasSize(1);
        assertThat(replace.getBody()).isNotNull();
    }

    @Test
    void parsesOptionalRequestHeader() {
        List<Endpoint> endpoints = parser.parseController(TestReplaceController.class);
        Endpoint ep = endpoints.stream()
                .filter(e -> e.getMethodName().equals("getWithOptionalHeader"))
                .findFirst().orElseThrow();

        assertThat(ep.getHeaders()).hasSize(1);
        HeaderParam header = ep.getHeaders().get(0);
        assertThat(header.field().name()).isEqualTo("traceId");
        assertThat(header.headerName()).isEqualTo("X-Trace-Id");
        assertThat(header.field().required()).isFalse();
        assertThat(ep.getParams()).isEmpty();
    }

    @Test
    void parsesRequestHeaderAlongsideQueryParam() {
        List<Endpoint> endpoints = parser.parseController(TestReplaceController.class);
        Endpoint ep = endpoints.stream()
                .filter(e -> e.getMethodName().equals("search"))
                .findFirst().orElseThrow();

        assertThat(ep.getParams()).hasSize(1);
        assertThat(ep.getParams().get(0).name()).isEqualTo("filter");

        assertThat(ep.getHeaders()).hasSize(1);
        assertThat(ep.getHeaders().get(0).field().name()).isEqualTo("apiVersion");
        assertThat(ep.getHeaders().get(0).headerName()).isEqualTo("X-Api-Version");
    }

    // --- ResponseEntity<T> detection (drives the "…WithResponse" ETag variant) ---

    @Test
    void marksParameterizedResponseEntityReturnForResponseVariant() {
        List<Endpoint> endpoints = parser.parseController(TestReplaceController.class);
        Endpoint replace = endpoints.stream()
                .filter(e -> e.getMethodName().equals("replace"))
                .findFirst().orElseThrow();

        assertThat(replace.isResponseEntity()).isTrue();
        assertThat(replace.getReturnType()).isInstanceOf(ObjectType.class);
    }

    @Test
    void plainReturnTypeIsNotMarkedAsResponseEntity() {
        List<Endpoint> endpoints = parser.parseController(TestUserController.class);
        Endpoint get = endpoints.stream()
                .filter(e -> e.getMethodName().equals("getUser"))
                .findFirst().orElseThrow();

        assertThat(get.isResponseEntity()).isFalse();
    }

    @Test
    void rawUnparameterizedResponseEntityIsNotMarkedAsResponseEntity() {
        List<Endpoint> endpoints = parser.parseController(TestUserController.class);
        Endpoint raw = endpoints.stream()
                .filter(e -> e.getMethodName().equals("rawEntity"))
                .findFirst().orElseThrow();

        assertThat(raw.isResponseEntity()).isFalse();
    }

    @Test
    void marksStringReturnsAsTextResponse() {
        List<Endpoint> endpoints = parser.parseController(TestTextController.class);

        assertThat(endpoints)
                .filteredOn(Endpoint::isTextResponse)
                .extracting(Endpoint::getMethodName)
                .containsExactlyInAnyOrder("plain", "entity", "mono");
        assertThat(endpoints).filteredOn(e -> e.getMethodName().equals("plain"))
                .extracting(Endpoint::getReturnType).containsExactly(PrimitiveType.String);
    }

    @Test
    void typeCustomMappedToStringIsNotATextResponse() {
        GeneratorConfig config = new GeneratorConfig(
                List.of("ch.adibilis.jtg.parser.fixtures"),
                List.of("/out"), false, "", null, Map.of("UUID", "string"), List.of(), 0
        );
        Endpoint uuid = new SpringReflectionParser(config).parseController(TestTextController.class).stream()
                .filter(e -> e.getMethodName().equals("uuid"))
                .findFirst().orElseThrow();

        assertThat(uuid.getReturnType()).isEqualTo(PrimitiveType.String);
        assertThat(uuid.isTextResponse()).isFalse();
    }
}

package ch.adibilis.jtg.angular;

import ch.adibilis.jtg.config.GeneratorConfig;
import ch.adibilis.jtg.model.endpoints.*;
import ch.adibilis.jtg.model.types.*;
import ch.adibilis.jtg.writer.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AngularServiceWriterTest {

    private GeneratorConfig config;

    @BeforeEach
    void setUp() {
        config = new GeneratorConfig(
                List.of("com.example"), List.of("/out"), false, "", null, Map.of(), List.of(), 0
        );
    }

    private Endpoint makeEndpoint(String className, String methodName, HttpMethod method,
                                   String url, Type returnType) {
        Endpoint ep = new Endpoint();
        ep.setClassName(className);
        ep.setMethodName(methodName);
        ep.setHttpMethod(method);
        ep.setUrl(url);
        ep.setReturnType(returnType);
        return ep;
    }

    @Test
    void generatesServiceClass() {
        ObjectType dto = new ObjectType("UserResponse", "user", List.of());
        Endpoint ep = makeEndpoint("UserController", "getUser", HttpMethod.GET,
                "/api/users/{id}", dto);
        ep.getUrlArgs().add(new Field("id", PrimitiveType.String));

        Map<String, Type> types = new LinkedHashMap<>();
        types.put("UserResponse", dto);
        GeneratorContext ctx = new GeneratorContext(List.of(ep), types, config);

        AngularServiceWriter writer = new AngularServiceWriter();
        List<TypeScriptFile> files = writer.generate(ctx);

        assertThat(files).hasSize(1);
        TypeScriptFile file = files.get(0);
        assertThat(file.getRelativePath()).isEqualTo("endpoints/user.service.ts");
        assertThat(file.getBody()).contains("export class UserService {");
        assertThat(file.getBody()).contains("private http = inject(HttpClient);");
        assertThat(file.getBody()).contains("baseURL = environment.serverUrl;");
    }

    @Test
    void generatesGetMethod() {
        ObjectType dto = new ObjectType("UserResponse", "user", List.of());
        Endpoint ep = makeEndpoint("UserController", "getUser", HttpMethod.GET,
                "/api/users/{id}", dto);
        ep.getUrlArgs().add(new Field("id", PrimitiveType.String));

        GeneratorContext ctx = new GeneratorContext(List.of(ep), Map.of(), config);

        AngularServiceWriter writer = new AngularServiceWriter();
        List<TypeScriptFile> files = writer.generate(ctx);

        String body = files.get(0).getBody();
        assertThat(body).contains("getUser(id: string, context?: HttpContext): Observable<UserResponse>");
        assertThat(body).contains("return this.http.get<UserResponse>");
        assertThat(body).contains("${id}");
    }

    @Test
    void generatesPostMethodWithBody() {
        ObjectType dto = new ObjectType("UserResponse", "user", List.of());
        ObjectType req = new ObjectType("CreateUserRequest", "user", List.of());
        Endpoint ep = makeEndpoint("UserController", "createUser", HttpMethod.POST,
                "/api/users", dto);
        ep.setBody(req);

        GeneratorContext ctx = new GeneratorContext(List.of(ep), Map.of(), config);

        AngularServiceWriter writer = new AngularServiceWriter();
        List<TypeScriptFile> files = writer.generate(ctx);

        String body = files.get(0).getBody();
        assertThat(body).contains("createUser(body: CreateUserRequest, context?: HttpContext): Observable<UserResponse>");
        assertThat(body).contains("this.http.post<UserResponse>");
        assertThat(body).contains("body");
    }

    @Test
    void generatesQueryParams() {
        Endpoint ep = makeEndpoint("UserController", "listUsers", HttpMethod.GET,
                "/api/users", new ArrayType(new ObjectType("UserResponse", "user", List.of())));
        ep.getParams().add(new Field("filter", PrimitiveType.String, true));
        ep.getParams().add(new Field("sort", PrimitiveType.String, false));

        GeneratorContext ctx = new GeneratorContext(List.of(ep), Map.of(), config);

        AngularServiceWriter writer = new AngularServiceWriter();
        List<TypeScriptFile> files = writer.generate(ctx);

        String body = files.get(0).getBody();
        assertThat(body).contains("const params = toHttpParams({ filter, sort });");
        assertThat(body).contains("import { toHttpParams } from '../utils/http-params';");
    }

    @Test
    void spreadsObjectTypeQueryParamIntoToHttpParams() {
        ObjectType filterType = new ObjectType("ContactFilterRequest", "contact", List.of());
        filterType.setFields(List.of(new Field("search", PrimitiveType.String, false)));
        Endpoint ep = makeEndpoint("ContactController", "search", HttpMethod.GET,
                "/api/contact", new ArrayType(new ObjectType("ContactResponse", "contact", List.of())));
        ep.getParams().add(new Field("filter", filterType, true));
        ep.getParams().add(new Field("sort", PrimitiveType.String, false));

        GeneratorContext ctx = new GeneratorContext(List.of(ep), Map.of(), config);

        AngularServiceWriter writer = new AngularServiceWriter();
        List<TypeScriptFile> files = writer.generate(ctx);

        String body = files.get(0).getBody();
        assertThat(body).contains("const params = toHttpParams({ ...filter, sort });");
    }

    @Test
    void emitsSharedHttpParamsUtilFileWhenAnyEndpointHasQueryParams() {
        Endpoint ep = makeEndpoint("UserController", "listUsers", HttpMethod.GET,
                "/api/users", new ArrayType(new ObjectType("UserResponse", "user", List.of())));
        ep.getParams().add(new Field("filter", PrimitiveType.String, true));

        GeneratorContext ctx = new GeneratorContext(List.of(ep), Map.of(), config);

        AngularServiceWriter writer = new AngularServiceWriter();
        List<TypeScriptFile> files = writer.generate(ctx);

        TypeScriptFile utilFile = files.stream()
                .filter(f -> f.getRelativePath().equals("utils/http-params.ts"))
                .findFirst().orElseThrow();

        assertThat(utilFile.getBody()).contains("export function toHttpParams(obj: Record<string, unknown>): HttpParams");
        assertThat(utilFile.getBody()).contains("if (value === null || value === undefined) continue;");
        assertThat(utilFile.getBody()).contains("value instanceof Date");
        assertThat(utilFile.getBody()).contains("Array.isArray(value)");
    }

    @Test
    void doesNotEmitHttpParamsUtilFileWhenNoEndpointHasQueryParams() {
        Endpoint ep = makeEndpoint("UserController", "getUser", HttpMethod.GET,
                "/api/users/{id}", new ObjectType("UserResponse", "user", List.of()));
        ep.getUrlArgs().add(new Field("id", PrimitiveType.String));

        GeneratorContext ctx = new GeneratorContext(List.of(ep), Map.of(), config);

        AngularServiceWriter writer = new AngularServiceWriter();
        List<TypeScriptFile> files = writer.generate(ctx);

        assertThat(files).extracting(TypeScriptFile::getRelativePath)
                .doesNotContain("utils/http-params.ts");
    }

    @Test
    void generatesVoidReturnType() {
        Endpoint ep = makeEndpoint("UserController", "deleteUser", HttpMethod.DELETE,
                "/api/users/{id}", PrimitiveType.Void);
        ep.getUrlArgs().add(new Field("id", PrimitiveType.String));

        GeneratorContext ctx = new GeneratorContext(List.of(ep), Map.of(), config);

        AngularServiceWriter writer = new AngularServiceWriter();
        List<TypeScriptFile> files = writer.generate(ctx);

        String body = files.get(0).getBody();
        assertThat(body).contains("Observable<void>");
    }

    @Test
    void generatesFileUpload() {
        ObjectType dto = new ObjectType("FileResponse", "common", List.of());
        Endpoint ep = makeEndpoint("FileController", "upload", HttpMethod.POST,
                "/api/files", dto);
        ep.getFileParams().add(new Field("file", PrimitiveType.File));
        ep.getParams().add(new Field("description", PrimitiveType.String, true));

        GeneratorContext ctx = new GeneratorContext(List.of(ep), Map.of(), config);

        AngularServiceWriter writer = new AngularServiceWriter();
        List<TypeScriptFile> files = writer.generate(ctx);

        String body = files.get(0).getBody();
        assertThat(body).contains("file: File");
        assertThat(body).contains("const formData = new FormData();");
        assertThat(body).contains("formData.append('file', file);");
        // No content-type header for file uploads
        assertThat(body).doesNotContain("headers");
    }

    @Test
    void generatesDateToISOString() {
        Endpoint ep = makeEndpoint("EventController", "listEvents", HttpMethod.GET,
                "/api/events", new ArrayType(PrimitiveType.String));
        ep.getParams().add(new Field("after", PrimitiveType.Date, true));

        GeneratorContext ctx = new GeneratorContext(List.of(ep), Map.of(), config);

        AngularServiceWriter writer = new AngularServiceWriter();
        List<TypeScriptFile> files = writer.generate(ctx);

        // ISO serialization is centralized in the shared toHttpParams helper, not the call site.
        String body = files.get(0).getBody();
        assertThat(body).contains("const params = toHttpParams({ after });");

        TypeScriptFile utilFile = files.stream()
                .filter(f -> f.getRelativePath().equals("utils/http-params.ts"))
                .findFirst().orElseThrow();
        assertThat(utilFile.getBody()).contains("value.toISOString()");
    }

    @Test
    void generatesLocalDateDateOnlySerialization() {
        // LocalDate (date-only) must serialize as yyyy-MM-dd via formatLocalDate, while a
        // LocalDateTime/Instant param on the same endpoint (both PrimitiveType.Date) keeps
        // going through the generic toHttpParams Date -> toISOString() path.
        Endpoint ep = makeEndpoint("InvoiceController", "listInvoices", HttpMethod.GET,
                "/api/invoices", new ArrayType(new ObjectType("InvoiceResponse", "invoice", List.of())));
        ep.getParams().add(new Field("invoiceDate", PrimitiveType.LocalDate, true));
        ep.getParams().add(new Field("updatedAfter", PrimitiveType.Date, false));

        GeneratorContext ctx = new GeneratorContext(List.of(ep), Map.of(), config);

        AngularServiceWriter writer = new AngularServiceWriter();
        List<TypeScriptFile> files = writer.generate(ctx);
        String body = files.get(0).getBody();

        // Signature type stays Date for LocalDate — only serialization changes.
        assertThat(body).contains("listInvoices(invoiceDate: Date, updatedAfter?: Date, context?: HttpContext): Observable<InvoiceResponse[]>");
        // LocalDate is pre-formatted date-only before hitting toHttpParams.
        assertThat(body).contains("const params = toHttpParams({ invoiceDate: formatLocalDate(invoiceDate), updatedAfter });");
        assertThat(body).contains("import { formatLocalDate, toHttpParams } from '../utils/http-params';");

        TypeScriptFile utilFile = files.stream()
                .filter(f -> f.getRelativePath().equals("utils/http-params.ts"))
                .findFirst().orElseThrow();
        // formatLocalDate lives in the shared utils file, date-only slice, still ISO-based Date handling for the rest.
        assertThat(utilFile.getBody()).contains("export function formatLocalDate(");
        assertThat(utilFile.getBody()).contains("d.toISOString().slice(0, 10)");
        assertThat(utilFile.getBody()).contains("value.toISOString()");
    }

    @Test
    void generatesLocalDatePathVariableDateOnlySerialization() {
        Endpoint ep = makeEndpoint("ScheduleController", "getSchedule", HttpMethod.GET,
                "/api/schedule/{scheduleDate}", new ObjectType("ScheduleResponse", "schedule", List.of()));
        ep.getUrlArgs().add(new Field("scheduleDate", PrimitiveType.LocalDate));

        GeneratorContext ctx = new GeneratorContext(List.of(ep), Map.of(), config);

        AngularServiceWriter writer = new AngularServiceWriter();
        List<TypeScriptFile> files = writer.generate(ctx);
        String body = files.get(0).getBody();

        assertThat(body).contains("getSchedule(scheduleDate: Date, context?: HttpContext): Observable<ScheduleResponse>");
        assertThat(body).contains("${formatLocalDate(scheduleDate)}");
        assertThat(body).contains("import { formatLocalDate } from '../utils/http-params';");
    }

    @Test
    void formatsLocalDateFieldsInsideSpreadObjectTypeQueryParam() {
        // A LocalDate field on a spread filter DTO must be overridden date-only right after
        // its own spread — later spreads (page) keep their key-collision semantics — while
        // plain Date-kind and non-date fields keep riding the generic spread.
        ObjectType filterType = new ObjectType("InvoiceFilterRequest", "invoice", List.of());
        filterType.setFields(List.of(
                new Field("search", PrimitiveType.String, false),
                new Field("invoiceDateAfter", PrimitiveType.LocalDate, false),
                new Field("invoiceDateBefore", new OptionalType(PrimitiveType.LocalDate), false),
                new Field("updatedAfter", PrimitiveType.Date, false)));
        ObjectType pageType = new ObjectType("PagingAndSortingRequest", "paging", List.of());
        pageType.setFields(List.of(new Field("page", PrimitiveType.Int, false)));
        Endpoint ep = makeEndpoint("InvoiceController", "filterInvoices", HttpMethod.GET,
                "/api/invoices", new ArrayType(new ObjectType("InvoiceResponse", "invoice", List.of())));
        ep.getParams().add(new Field("filter", filterType, true));
        ep.getParams().add(new Field("page", pageType, false));

        GeneratorContext ctx = new GeneratorContext(List.of(ep), Map.of(), config);

        AngularServiceWriter writer = new AngularServiceWriter();
        List<TypeScriptFile> files = writer.generate(ctx);
        String body = files.get(0).getBody();

        assertThat(body).contains("const params = toHttpParams({ ...filter, "
                + "invoiceDateAfter: formatLocalDate(filter.invoiceDateAfter), "
                + "invoiceDateBefore: formatLocalDate(filter.invoiceDateBefore), "
                + "...page });");
        // Import gating must see LocalDate fields inside the spread DTO, not just direct params.
        assertThat(body).contains("import { formatLocalDate, toHttpParams } from '../utils/http-params';");
    }

    @Test
    void formatsLocalDateFieldsOfOptionalSpreadParamWithOptionalChaining() {
        ObjectType filterType = new ObjectType("OrderFilterRequest", "order", List.of());
        filterType.setFields(List.of(new Field("fulfillmentDateAfter", PrimitiveType.LocalDate, false)));
        Endpoint ep = makeEndpoint("OrderController", "filterOrders", HttpMethod.GET,
                "/api/orders", new ArrayType(new ObjectType("OrderResponse", "order", List.of())));
        ep.getParams().add(new Field("filter", filterType, false));

        GeneratorContext ctx = new GeneratorContext(List.of(ep), Map.of(), config);

        AngularServiceWriter writer = new AngularServiceWriter();
        List<TypeScriptFile> files = writer.generate(ctx);
        String body = files.get(0).getBody();

        // Spreading undefined is legal, but a bare member access on it is not.
        assertThat(body).contains(
                "const params = toHttpParams({ ...filter, fulfillmentDateAfter: formatLocalDate(filter?.fulfillmentDateAfter) });");
    }

    @Test
    void usesKebabCaseFileName() {
        Endpoint ep = makeEndpoint("MediaUploadController", "upload", HttpMethod.POST,
                "/api/media", PrimitiveType.Void);

        GeneratorContext ctx = new GeneratorContext(List.of(ep), Map.of(), config);

        AngularServiceWriter writer = new AngularServiceWriter();
        List<TypeScriptFile> files = writer.generate(ctx);

        assertThat(files.get(0).getRelativePath()).contains("media-upload.service.ts");
    }

    @Test
    void usesConfigurableEnvironmentImportPath() {
        GeneratorConfig customConfig = new GeneratorConfig(
                List.of("com.example"), List.of("/out"), false, "",
                "../../env/environment", Map.of(), List.of(), 0
        );

        Endpoint ep = makeEndpoint("UserController", "getUser", HttpMethod.GET,
                "/api/users", PrimitiveType.String);

        GeneratorContext ctx = new GeneratorContext(List.of(ep), Map.of(), customConfig);

        AngularServiceWriter writer = new AngularServiceWriter();
        List<TypeScriptFile> files = writer.generate(ctx);

        assertThat(files.get(0).getBody()).contains("from '../../env/environment'");
    }

    @Test
    void generatesArrayParamViaToHttpParams() {
        Endpoint ep = makeEndpoint("SearchController", "search", HttpMethod.GET,
                "/api/search", PrimitiveType.String);
        ep.getParams().add(new Field("tags", new ArrayType(PrimitiveType.String), true));

        GeneratorContext ctx = new GeneratorContext(List.of(ep), Map.of(), config);

        AngularServiceWriter writer = new AngularServiceWriter();
        List<TypeScriptFile> files = writer.generate(ctx);

        String body = files.get(0).getBody();
        assertThat(body).contains("const params = toHttpParams({ tags });");

        // Array-join semantics live in the shared helper, not the call site.
        TypeScriptFile utilFile = files.stream()
                .filter(f -> f.getRelativePath().equals("utils/http-params.ts"))
                .findFirst().orElseThrow();
        assertThat(utilFile.getBody()).contains("Array.isArray(value)");
    }

    // --- @RequestHeader ---

    @Test
    void generatesRequiredHeaderParam() {
        Endpoint ep = makeEndpoint("ContactController", "replace", HttpMethod.PUT,
                "/api/contact/{contactId}", new ObjectType("ContactResponse", "contact", List.of()));
        ep.getUrlArgs().add(new Field("contactId", PrimitiveType.Int));
        ep.setBody(new ObjectType("ContactRequest", "contact", List.of()));
        ep.getHeaders().add(new HeaderParam(new Field("ifMatch", PrimitiveType.String, true), "If-Match"));

        GeneratorContext ctx = new GeneratorContext(List.of(ep), Map.of(), config);

        AngularServiceWriter writer = new AngularServiceWriter();
        String body = writer.generate(ctx).get(0).getBody();

        assertThat(body).contains("replace(body: ContactRequest, contactId: number, ifMatch: string, context?: HttpContext): Observable<ContactResponse>");
        assertThat(body).contains("const requestHeaders: Record<string, string> = { ...headers };");
        assertThat(body).contains("requestHeaders['If-Match'] = ifMatch;");
        assertThat(body).contains("{ headers: requestHeaders, context }");
    }

    @Test
    void generatesOptionalHeaderParam() {
        Endpoint ep = makeEndpoint("UserController", "getUser", HttpMethod.GET,
                "/api/users/{id}", new ObjectType("UserResponse", "user", List.of()));
        ep.getUrlArgs().add(new Field("id", PrimitiveType.String));
        ep.getHeaders().add(new HeaderParam(new Field("traceId", PrimitiveType.String, false), "X-Trace-Id"));

        GeneratorContext ctx = new GeneratorContext(List.of(ep), Map.of(), config);

        AngularServiceWriter writer = new AngularServiceWriter();
        String body = writer.generate(ctx).get(0).getBody();

        assertThat(body).contains("getUser(id: string, traceId?: string, context?: HttpContext): Observable<UserResponse>");
        assertThat(body).contains("if (traceId) {");
        assertThat(body).contains("requestHeaders['X-Trace-Id'] = traceId;");
    }

    // --- ResponseEntity<T> "…WithResponse" ETag variant ---

    @Test
    void generatesWithResponseVariantForResponseEntityEndpoint() {
        Endpoint ep = makeEndpoint("ContactController", "replace", HttpMethod.PUT,
                "/api/contact/{contactId}", new ObjectType("ContactResponse", "contact", List.of()));
        ep.getUrlArgs().add(new Field("contactId", PrimitiveType.Int));
        ep.setBody(new ObjectType("ContactRequest", "contact", List.of()));
        ep.getHeaders().add(new HeaderParam(new Field("ifMatch", PrimitiveType.String, true), "If-Match"));
        ep.setResponseEntity(true);

        GeneratorContext ctx = new GeneratorContext(List.of(ep), Map.of(), config);

        AngularServiceWriter writer = new AngularServiceWriter();
        String body = writer.generate(ctx).get(0).getBody();

        // Plain method still present, unwrapped return type, unbroken.
        assertThat(body).contains("replace(body: ContactRequest, contactId: number, ifMatch: string, context?: HttpContext): Observable<ContactResponse>");
        // New response-observing variant.
        assertThat(body).contains("replaceWithResponse(body: ContactRequest, contactId: number, ifMatch: string, context?: HttpContext): Observable<HttpResponse<ContactResponse>>");
        assertThat(body).contains("observe: 'response'");
        assertThat(body).contains("import { HttpClient, HttpContext, HttpResponse } from '@angular/common/http';");
    }

    @Test
    void doesNotGenerateWithResponseVariantWhenNotResponseEntity() {
        Endpoint ep = makeEndpoint("UserController", "getUser", HttpMethod.GET,
                "/api/users/{id}", new ObjectType("UserResponse", "user", List.of()));
        ep.getUrlArgs().add(new Field("id", PrimitiveType.String));

        GeneratorContext ctx = new GeneratorContext(List.of(ep), Map.of(), config);

        AngularServiceWriter writer = new AngularServiceWriter();
        String body = writer.generate(ctx).get(0).getBody();

        assertThat(body).doesNotContain("WithResponse");
        assertThat(body).doesNotContain("HttpResponse");
    }

    @Test
    void usesNamedImportAndCorrectPathForZodEmittedType() {
        // Endpoint returns an enum that lives in a Zod-emitted file: nested path,
        // no default export. The service file should reflect both.
        EnumType status = new EnumType("Status", List.of("OK", "BAD"), "common");
        Endpoint ep = makeEndpoint("StatusController", "getStatus", HttpMethod.GET,
                "/api/status", status);

        // Simulate what the Mojo populates: a type file at the Zod nested path
        // with hasDefaultExport=false.
        TypeScriptFile statusFile = new TypeScriptFile("types/common/Status.ts");
        statusFile.setHasDefaultExport(false);
        Map<String, TypeScriptFile> typeFiles = Map.of("Status", statusFile);

        GeneratorContext ctx = new GeneratorContext(List.of(ep), Map.of(), config, typeFiles);

        AngularServiceWriter writer = new AngularServiceWriter();
        TypeScriptFile file = writer.generate(ctx).get(0);

        assertThat(file.getBody()).contains("import { Status } from '../types/common/Status';");
    }

    @Test
    void usesDefaultImportAndCorrectPathForPlainType() {
        // Endpoint returns a plain ObjectType: flat path, default export.
        ObjectType dto = new ObjectType("UserResponse", "user", List.of());
        Endpoint ep = makeEndpoint("UserController", "getUser", HttpMethod.GET,
                "/api/users/{id}", dto);
        ep.getUrlArgs().add(new Field("id", PrimitiveType.String));

        TypeScriptFile dtoFile = new TypeScriptFile("types/UserResponse.ts");
        dtoFile.setHasDefaultExport(true);
        Map<String, TypeScriptFile> typeFiles = Map.of("UserResponse", dtoFile);

        GeneratorContext ctx = new GeneratorContext(List.of(ep), Map.of(), config, typeFiles);

        AngularServiceWriter writer = new AngularServiceWriter();
        TypeScriptFile file = writer.generate(ctx).get(0);

        assertThat(file.getBody()).contains("import UserResponse from '../types/UserResponse';");
    }

    @Test
    void fallsBackToLegacyFlatDefaultPathWhenTypeFilesEmpty() {
        // When no type writer ran first (or for an unknown type name),
        // the writer should keep the legacy `../types/<Name>` default import.
        ObjectType dto = new ObjectType("LegacyDto", "common", List.of());
        Endpoint ep = makeEndpoint("LegacyController", "get", HttpMethod.GET,
                "/api/legacy", dto);

        GeneratorContext ctx = new GeneratorContext(List.of(ep), Map.of(), config);

        AngularServiceWriter writer = new AngularServiceWriter();
        TypeScriptFile file = writer.generate(ctx).get(0);

        assertThat(file.getBody()).contains("import LegacyDto from '../types/LegacyDto';");
    }

    // --- context?: HttpContext ---

    private String generateBody(Endpoint ep) {
        GeneratorContext ctx = new GeneratorContext(List.of(ep), Map.of(), config);
        return new AngularServiceWriter().generate(ctx).get(0).getBody();
    }

    @Test
    void importsHttpContext() {
        Endpoint ep = makeEndpoint("UserController", "getUser", HttpMethod.GET,
                "/api/users/{id}", new ObjectType("UserResponse", "user", List.of()));
        ep.getUrlArgs().add(new Field("id", PrimitiveType.String));

        assertThat(generateBody(ep)).contains("import { HttpClient, HttpContext } from '@angular/common/http';");
    }

    @Test
    void passesContextOnPlainCall() {
        Endpoint ep = makeEndpoint("UserController", "listUsers", HttpMethod.GET,
                "/api/users", new ArrayType(new ObjectType("UserResponse", "user", List.of())));
        ep.getParams().add(new Field("filter", PrimitiveType.String, false));

        assertThat(generateBody(ep)).contains("""
                    listUsers(filter?: string, context?: HttpContext): Observable<UserResponse[]> {
                        const params = toHttpParams({ filter });
                        return this.http.get<UserResponse[]>(
                            this.baseURL + `/api/users`,
                            { headers, params, context }
                        );
                    }
                """);
    }

    @Test
    void passesContextOnCallWithoutParams() {
        Endpoint ep = makeEndpoint("UserController", "create", HttpMethod.POST,
                "/api/users", PrimitiveType.Void);

        assertThat(generateBody(ep)).contains("""
                    create(context?: HttpContext): Observable<void> {
                        return this.http.post<void>(
                            this.baseURL + `/api/users`,
                            null,
                            { headers, context }
                        );
                    }
                """);
    }

    @Test
    void passesContextOnDeleteWithBody() {
        Endpoint ep = makeEndpoint("UserController", "deleteMany", HttpMethod.DELETE,
                "/api/users", PrimitiveType.Void);
        ep.setBody(new ArrayType(PrimitiveType.Int));

        assertThat(generateBody(ep)).contains("""
                    deleteMany(body: number[], context?: HttpContext): Observable<void> {
                        return this.http.delete<void>(
                            this.baseURL + `/api/users`,
                            { headers, body, context }
                        );
                    }
                """);
    }

    @Test
    void passesContextOnFileUpload() {
        Endpoint ep = makeEndpoint("FileController", "upload", HttpMethod.POST,
                "/api/files", new ObjectType("FileResponse", "common", List.of()));
        ep.getFileParams().add(new Field("file", PrimitiveType.File));

        assertThat(generateBody(ep)).contains("""
                    upload(file: File, context?: HttpContext): Observable<FileResponse> {
                        const formData = new FormData();
                        formData.append('file', file);
                        return this.http.post<FileResponse>(
                            this.baseURL + `/api/files`,
                            formData,
                            { context }
                        );
                    }
                """);
    }

    @Test
    void passesContextOnWithResponseVariant() {
        Endpoint ep = makeEndpoint("ContactController", "get", HttpMethod.GET,
                "/api/contact/{contactId}", new ObjectType("ContactResponse", "contact", List.of()));
        ep.getUrlArgs().add(new Field("contactId", PrimitiveType.Int));
        ep.setResponseEntity(true);

        assertThat(generateBody(ep)).contains("""
                    getWithResponse(contactId: number, context?: HttpContext): Observable<HttpResponse<ContactResponse>> {
                        return this.http.get<ContactResponse>(
                            this.baseURL + `/api/contact/${contactId}`,
                            { headers, observe: 'response', context }
                        );
                    }
                """);
    }

    @Test
    void contextComesAfterOptionalQueryAndHeaderParams() {
        Endpoint ep = makeEndpoint("UserController", "getUser", HttpMethod.GET,
                "/api/users/{id}", new ObjectType("UserResponse", "user", List.of()));
        ep.getUrlArgs().add(new Field("id", PrimitiveType.String));
        ep.getHeaders().add(new HeaderParam(new Field("traceId", PrimitiveType.String, false), "X-Trace-Id"));
        ep.getParams().add(new Field("expand", PrimitiveType.Boolean, true));

        assertThat(generateBody(ep))
                .contains("getUser(id: string, expand: boolean, traceId?: string, context?: HttpContext)")
                .contains("{ headers: requestHeaders, params, context }");
    }

    @Test
    void failsWhenAnEndpointDeclaresAParameterNamedContext() {
        Endpoint ep = makeEndpoint("AuditController", "list", HttpMethod.GET,
                "/api/audit", PrimitiveType.Void);
        ep.getParams().add(new Field("context", PrimitiveType.String, false));
        GeneratorContext ctx = new GeneratorContext(List.of(ep), Map.of(), config);

        assertThatThrownBy(() -> new AngularServiceWriter().generate(ctx))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("AuditController.list")
                .hasMessageContaining("GET /api/audit")
                .hasMessageContaining("parameter named 'context'");
    }

    @Test
    void failsWhenAPathVariableOrHeaderIsNamedContext() {
        Endpoint path = makeEndpoint("AuditController", "get", HttpMethod.GET,
                "/api/audit/{context}", PrimitiveType.Void);
        path.getUrlArgs().add(new Field("context", PrimitiveType.String));
        Endpoint header = makeEndpoint("AuditController", "head", HttpMethod.GET,
                "/api/audit", PrimitiveType.Void);
        header.getHeaders().add(new HeaderParam(new Field("context", PrimitiveType.String, true), "X-Context"));

        for (Endpoint ep : List.of(path, header)) {
            GeneratorContext ctx = new GeneratorContext(List.of(ep), Map.of(), config);
            assertThatThrownBy(() -> new AngularServiceWriter().generate(ctx))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("AuditController." + ep.getMethodName());
        }
    }

    // --- responseType: 'text' for a String body ---

    @Test
    void requestsTextForStringResponse() {
        Endpoint ep = makeEndpoint("InvoiceController", "numberPreview", HttpMethod.GET,
                "/api/invoice/number-preview", PrimitiveType.String);
        ep.setTextResponse(true);

        assertThat(generateBody(ep)).contains("""
                    numberPreview(context?: HttpContext): Observable<string> {
                        return this.http.get(
                            this.baseURL + `/api/invoice/number-preview`,
                            { headers, responseType: 'text', context }
                        );
                    }
                """);
    }

    @Test
    void requestsTextOnPostWithBodyAndOnWithResponseVariant() {
        Endpoint ep = makeEndpoint("TemplateController", "render", HttpMethod.POST,
                "/api/template", PrimitiveType.String);
        ep.setBody(new ObjectType("TemplateRequest", "template", List.of()));
        ep.setResponseEntity(true);
        ep.setTextResponse(true);

        assertThat(generateBody(ep)).contains("""
                    render(body: TemplateRequest, context?: HttpContext): Observable<string> {
                        return this.http.post(
                            this.baseURL + `/api/template`,
                            body,
                            { headers, responseType: 'text', context }
                        );
                    }
                """).contains("""
                    renderWithResponse(body: TemplateRequest, context?: HttpContext): Observable<HttpResponse<string>> {
                        return this.http.post(
                            this.baseURL + `/api/template`,
                            body,
                            { headers, observe: 'response', responseType: 'text', context }
                        );
                    }
                """);
    }

    @Test
    void requestsTextOnDeleteWithBody() {
        Endpoint ep = makeEndpoint("TemplateController", "remove", HttpMethod.DELETE,
                "/api/template", PrimitiveType.String);
        ep.setBody(new ArrayType(PrimitiveType.Int));
        ep.setTextResponse(true);

        assertThat(generateBody(ep)).contains("""
                        return this.http.delete(
                            this.baseURL + `/api/template`,
                            { headers, body, responseType: 'text', context }
                        );
                """);
    }

    @Test
    void stringTypedValueWithoutTextFlagStaysJson() {
        Endpoint ep = makeEndpoint("TokenController", "id", HttpMethod.GET,
                "/api/token/id", PrimitiveType.String);

        assertThat(generateBody(ep))
                .contains("return this.http.get<string>(")
                .doesNotContain("responseType");
    }
}

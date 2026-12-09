// Run by ZodOutputCompilesTest after tsc: the emitted schemas must accept and reject what
// Bean Validation does. Throws (so node exits non-zero) after listing every mismatch.
import { MapSizeRequestModel } from './src/types/common/MapSizeRequest';
import { RuntimeCasesModel } from './src/types/matrix/RuntimeCases';
import { ConstraintMatrixModel } from './src/types/matrix/ConstraintMatrix';
import { MatrixTreeModel } from './src/types/matrix/MatrixTree';

const entries = (n: number): Record<string, string> =>
    Object.fromEntries(Array.from({ length: n }, (_, i) => [`k${i}`, 'v']));
const counts = (n: number): Record<string, number> =>
    Object.fromEntries(Array.from({ length: n }, (_, i) => [`k${i}`, i]));

const valid = { labels: entries(1), counts: counts(1), tags: ['a'] };

const cases: Array<[string, unknown, boolean]> = [
    ['all minimums', valid, true],
    ['labels: 10 entries', { ...valid, labels: entries(10) }, true],
    ['labels: 0 entries (@Size min 1)', { ...valid, labels: entries(0) }, false],
    ['labels: 11 entries (@Size max 10)', { ...valid, labels: entries(11) }, false],
    ['fields: absent (@Nullable)', valid, true],
    ['fields: null', { ...valid, fields: null }, true],
    ['fields: 0 entries (@Size max 10 only)', { ...valid, fields: entries(0) }, true],
    ['fields: 10 entries', { ...valid, fields: entries(10) }, true],
    ['fields: 11 entries', { ...valid, fields: entries(11) }, false],
    ['counts: 0 entries (@NotEmpty)', { ...valid, counts: counts(0) }, false],
    ['counts: absent (@NotEmpty)', { labels: entries(1), tags: ['a'] }, false],
];

// Built in ZodOutputCompilesTest: amount BigInteger @Min(5) @Max(10), nick Optional<@Size(1, 5)
// String>, tags @Size(2, 5) Map, colors @Size(max = 1) Map<MatrixColor, String>.
const base = { amount: 5n, tags: { a: 'x', b: 'y' }, colors: {} };
const runtimeCases: Array<[string, unknown, boolean]> = [
    ['runtime: minimums', base, true],
    ['runtime: amount 10n', { ...base, amount: 10n }, true],
    ['runtime: amount 4n (@Min 5)', { ...base, amount: 4n }, false],
    ['runtime: amount 11n (@Max 10)', { ...base, amount: 11n }, false],
    ['runtime: nick absent (Optional)', base, true],
    ['runtime: nick null (Optional)', { ...base, nick: null }, true],
    ['runtime: nick "abcde"', { ...base, nick: 'abcde' }, true],
    ['runtime: nick "" (@Size min 1)', { ...base, nick: '' }, false],
    ['runtime: nick "abcdef" (@Size max 5)', { ...base, nick: 'abcdef' }, false],
    ['runtime: tags 1 entry (@Size min 2)', { ...base, tags: { a: 'x' } }, false],
    ['runtime: colors one key of two (partial)', { ...base, colors: { RED: 'r' } }, true],
    ['runtime: colors both keys (@Size max 1)', { ...base, colors: { RED: 'r', GREEN: 'g' } }, false],
    ['runtime: colors unknown key', { ...base, colors: { BLUE: 'b' } }, false],
];

let failed = 0;
for (const [name, input, expected] of runtimeCases) {
    if (RuntimeCasesModel.safeParse(input).success !== expected) {
        failed++;
        console.error(`FAIL ${name}: expected ${expected ? 'valid' : 'invalid'}`);
    }
}

const messageOf = (result: { success: boolean; error?: { issues: Array<{ message: string }> } }) =>
    result.success ? '' : result.error?.issues[0]?.message;
const tagsMessage = messageOf(RuntimeCasesModel.safeParse({ ...base, tags: { a: 'x' } }));
if (tagsMessage !== '2 to 5 tags') {
    failed++;
    console.error(`FAIL tags message: got ${JSON.stringify(tagsMessage)}`);
}
const amountMessage = messageOf(RuntimeCasesModel.safeParse({ ...base, amount: 11n }));
if (amountMessage !== 'at most 10') {
    failed++;
    console.error(`FAIL amount message: got ${JSON.stringify(amountMessage)}`);
}

// The other generated modules must load and build their schemas without throwing.
for (const [name, model] of [['ConstraintMatrix', ConstraintMatrixModel], ['MatrixTree', MatrixTreeModel]] as const) {
    if (model.safeParse({}).success) {
        failed++;
        console.error(`FAIL ${name}: {} parsed although it has required fields`);
    }
}

for (const [name, input, expected] of cases) {
    const actual = MapSizeRequestModel.safeParse(input).success;
    if (actual !== expected) {
        failed++;
        console.error(`FAIL ${name}: expected ${expected ? 'valid' : 'invalid'}, got ${actual ? 'valid' : 'invalid'}`);
    }
}

const tooMany = MapSizeRequestModel.safeParse({ ...valid, labels: entries(11) });
const message = tooMany.success ? '' : tooMany.error.issues[0]?.message;
if (message !== 'must have at most 10 entries') {
    failed++;
    console.error(`FAIL labels message: got ${JSON.stringify(message)}`);
}

if (failed > 0) throw new Error(`runtime-check: ${failed} check(s) failed`);
console.log(`runtime-check: ${cases.length + runtimeCases.length + 5} checks passed`);

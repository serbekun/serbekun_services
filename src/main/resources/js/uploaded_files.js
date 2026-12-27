(function () {
    'use strict';

    const STORAGE_KEY = 'uploaded_files_session';
    let maxUploadSizeBytes = null;
    let maxUploadSizeLabel = 'unknown';
    let uploadMode = 'file';
    let textFormat = 'txt';

async function loadMaxUploadSize() {
    const limitEl = document.getElementById('uploadLimit');
    if (!limitEl) return;
    const controller = new AbortController();
    const timeoutId = setTimeout(() => controller.abort(), 5000);

    try {
        const resp = await fetch('/api/v0/uploaded-files/max-size', {
            cache: 'no-store',
            signal: controller.signal
        });
        if (!resp.ok) throw new Error('Failed: ' + resp.status);

        const data = await resp.json();
        maxUploadSizeBytes = Number(data.bytes);
        maxUploadSizeLabel = data.megabytes
                ? data.megabytes + ' MB'
                : formatSize(maxUploadSizeBytes);

        limitEl.textContent = 'max size: ' + maxUploadSizeLabel;
        limitEl.classList.remove('err');
        onFileSelected();
    } catch (e) {
        maxUploadSizeBytes = null;
        maxUploadSizeLabel = 'unknown';
        limitEl.textContent = 'max size: unavailable';
        limitEl.classList.add('err');
    } finally {
        clearTimeout(timeoutId);
    }
}

    function loadSessionFiles() {
    try {
        const raw = sessionStorage.getItem(STORAGE_KEY);
        return raw ? JSON.parse(raw) : [];
    } catch (e) {
        return [];
    }
}

function saveSessionFiles(files) {
    sessionStorage.setItem(STORAGE_KEY, JSON.stringify(files));
}

function addSessionFile(file) {
    const files = loadSessionFiles();
    // replace if same uuid
    const idx = files.findIndex(f => f.uuid === file.uuid);
    if (idx >= 0) files[idx] = file;
    else files.unshift(file);
    saveSessionFiles(files);
}

function removeSessionFile(uuid) {
    const files = loadSessionFiles().filter(f => f.uuid !== uuid);
    saveSessionFiles(files);
}

// ── File selection & drag-and-drop ──

function onFileSelected() {
    const input = document.getElementById('fileInput');
    const display = document.getElementById('fileNameDisplay');
    if (input.files && input.files.length > 0) {
        const file = input.files[0];
        display.textContent = file.name + ' (' + formatSize(file.size) + ')';
        display.classList.toggle('err', isFileTooLarge(file));
        document.getElementById('dropZoneText').style.display = 'none';
    } else {
        display.textContent = '';
        display.classList.remove('err');
        document.getElementById('dropZoneText').style.display = '';
    }
}

(function initDropZone() {
    const zone = document.getElementById('dropZone');
    if (!zone) return;
    zone.addEventListener('dragover', e => { e.preventDefault(); zone.classList.add('dragover'); });
    zone.addEventListener('dragleave', () => zone.classList.remove('dragover'));
    zone.addEventListener('drop', e => {
        e.preventDefault();
        zone.classList.remove('dragover');
        const files = e.dataTransfer.files;
        if (files.length > 0) {
            document.getElementById('fileInput').files = files;
            onFileSelected();
        }
    });
})();

// ── TTL presets ──

// Sets the ttl input to the chosen preset and highlights its button.
function setTtlPreset(btn, seconds) {
    document.getElementById('uploadTtl').value = String(seconds);
    highlightTtlPreset(seconds);
}

// Highlights the preset button matching the given seconds value, if any.
function highlightTtlPreset(seconds) {
    document.querySelectorAll('.ttl-preset').forEach(b => {
        b.classList.toggle('active', parseInt(b.dataset.ttl, 10) === seconds);
    });
}

// Keeps preset highlighting in sync when the ttl input is edited manually.
function syncTtlPresets() {
    const val = parseInt(document.getElementById('uploadTtl').value, 10);
    highlightTtlPreset(isNaN(val) ? null : val);
}

// ── Formatting ──

function formatSize(bytes) {
    if (bytes < 1024) return bytes + ' B';
    if (bytes < 1024 * 1024) return (bytes / 1024).toFixed(1) + ' KB';
    return (bytes / (1024 * 1024)).toFixed(1) + ' MB';
}

function isFileTooLarge(file) {
    return maxUploadSizeBytes !== null && file.size > maxUploadSizeBytes;
}

function formatExpiry(epochMs) {
    if (!epochMs || epochMs <= 0) return 'Never';
    const diff = epochMs - Date.now();
    if (diff <= 0) return 'Expired';
    const secs = Math.floor(diff / 1000);
    if (secs < 60) return secs + 's';
    if (secs < 3600) return Math.floor(secs / 60) + 'm ' + (secs % 60) + 's';
    const h = Math.floor(secs / 3600);
    const m = Math.floor((secs % 3600) / 60);
    return h + 'h ' + m + 'm';
}

// ── Shareable link ──

// Builds the full, copy-ready download URL for a file.
// Uses the current origin so it works on any deployment (dev/prod).
function buildDownloadUrl(uuid, token) {
    return window.location.origin
        + '/api/v0/uploaded-files/' + uuid
        + '/download?token=' + encodeURIComponent(token);
}

// ── Upload mode & text format ──

// Supported text formats: each maps an extension to a MIME type and a label.
const TEXT_FORMAT_GROUPS = [
    {
        group: 'text',
        items: [
            { ext: 'txt', mime: 'text/plain', label: 'Plain text' },
            { ext: 'md', mime: 'text/markdown', label: 'Markdown' },
            { ext: 'rst', mime: 'text/x-rst', label: 'reStructuredText' },
            { ext: 'tex', mime: 'application/x-tex', label: 'LaTeX' }
        ]
    },
    {
        group: 'data & config',
        items: [
            { ext: 'json', mime: 'application/json', label: 'JSON' },
            { ext: 'jsonl', mime: 'application/x-ndjson', label: 'JSON Lines' },
            { ext: 'csv', mime: 'text/csv', label: 'CSV' },
            { ext: 'tsv', mime: 'text/tab-separated-values', label: 'TSV' },
            { ext: 'xml', mime: 'application/xml', label: 'XML' },
            { ext: 'yaml', mime: 'application/yaml', label: 'YAML' },
            { ext: 'yml', mime: 'application/yaml', label: 'YAML (yml)' },
            { ext: 'toml', mime: 'application/toml', label: 'TOML' },
            { ext: 'ini', mime: 'text/plain', label: 'INI' },
            { ext: 'env', mime: 'text/plain', label: '.env' },
            { ext: 'sql', mime: 'application/sql', label: 'SQL' },
            { ext: 'graphql', mime: 'application/graphql', label: 'GraphQL' }
        ]
    },
    {
        group: 'web & markup',
        items: [
            { ext: 'html', mime: 'text/html', label: 'HTML' },
            { ext: 'css', mime: 'text/css', label: 'CSS' },
            { ext: 'svg', mime: 'image/svg+xml', label: 'SVG' }
        ]
    },
    {
        group: 'programming languages',
        items: [
            { ext: 'js', mime: 'text/javascript', label: 'JavaScript' },
            { ext: 'ts', mime: 'text/typescript', label: 'TypeScript' },
            { ext: 'jsx', mime: 'text/javascript', label: 'JSX' },
            { ext: 'tsx', mime: 'text/typescript', label: 'TSX' },
            { ext: 'py', mime: 'text/x-python', label: 'Python' },
            { ext: 'java', mime: 'text/x-java', label: 'Java' },
            { ext: 'c', mime: 'text/x-c', label: 'C' },
            { ext: 'h', mime: 'text/x-c', label: 'C header' },
            { ext: 'cpp', mime: 'text/x-c++', label: 'C++' },
            { ext: 'hpp', mime: 'text/x-c++', label: 'C++ header' },
            { ext: 'cs', mime: 'text/x-csharp', label: 'C#' },
            { ext: 'go', mime: 'text/x-go', label: 'Go' },
            { ext: 'rs', mime: 'text/x-rust', label: 'Rust' },
            { ext: 'rb', mime: 'text/x-ruby', label: 'Ruby' },
            { ext: 'php', mime: 'application/x-httpd-php', label: 'PHP' },
            { ext: 'swift', mime: 'text/x-swift', label: 'Swift' },
            { ext: 'kt', mime: 'text/x-kotlin', label: 'Kotlin' },
            { ext: 'scala', mime: 'text/x-scala', label: 'Scala' },
            { ext: 'lua', mime: 'text/x-lua', label: 'Lua' },
            { ext: 'sh', mime: 'application/x-sh', label: 'Shell' },
            { ext: 'bash', mime: 'application/x-sh', label: 'Bash' },
            { ext: 'zsh', mime: 'application/x-sh', label: 'Zsh' },
            { ext: 'ps1', mime: 'application/x-powershell', label: 'PowerShell' },
            { ext: 'bat', mime: 'text/plain', label: 'Batch' },
            { ext: 'r', mime: 'text/x-r', label: 'R' },
            { ext: 'dart', mime: 'text/x-dart', label: 'Dart' },
            { ext: 'pl', mime: 'text/x-perl', label: 'Perl' },
            { ext: 'hs', mime: 'text/x-haskell', label: 'Haskell' },
            { ext: 'ex', mime: 'text/x-elixir', label: 'Elixir' },
            { ext: 'erl', mime: 'text/x-erlang', label: 'Erlang' },
            { ext: 'vue', mime: 'text/plain', label: 'Vue' },
            { ext: 'svelte', mime: 'text/plain', label: 'Svelte' }
        ]
    }
];

const TEXT_FORMATS = {};
TEXT_FORMAT_GROUPS.forEach(g => g.items.forEach(it => { TEXT_FORMATS[it.ext] = it; }));

function initTextFormats() {
    const select = document.getElementById('textFormat');
    if (!select) return;
    TEXT_FORMAT_GROUPS.forEach(g => {
        const og = document.createElement('optgroup');
        og.label = g.group;
        g.items.forEach(it => {
            const opt = document.createElement('option');
            opt.value = it.ext;
            opt.textContent = it.label + ' (.' + it.ext + ')';
            og.appendChild(opt);
        });
        select.appendChild(og);
    });
    select.value = textFormat;
}

function setUploadMode(mode) {
    uploadMode = mode === 'text' ? 'text' : 'file';
    document.querySelectorAll('#uploadModes .upload-mode').forEach(b => {
        b.classList.toggle('active', b.dataset.mode === uploadMode);
    });
    document.getElementById('fileUploadField').style.display = uploadMode === 'file' ? '' : 'none';
    document.getElementById('textUploadField').style.display = uploadMode === 'text' ? '' : 'none';
    document.getElementById('uploadBtn').textContent = uploadMode === 'text' ? 'Upload Text' : 'Upload File';
    updateNamePlaceholder();
}

function setTextFormat(format) {
    textFormat = TEXT_FORMATS[format] ? format : 'txt';
    const select = document.getElementById('textFormat');
    if (select && select.value !== textFormat) select.value = textFormat;
    updateNamePlaceholder();
    renderHighlight();
}

function updateNamePlaceholder() {
    const nameInput = document.getElementById('uploadName');
    if (!nameInput) return;
    nameInput.placeholder = uploadMode === 'text'
        ? 'leave empty for note.' + textFormat
        : 'leave empty to use original filename';
}

// Appends the selected extension unless the caller already supplied one.
function textFileName(name) {
    const base = name || 'note';
    if (!name) return base + '.' + textFormat;
    if (/\.[a-z0-9]{1,10}$/i.test(base)) return base;
    return base + '.' + textFormat;
}

// ── Syntax highlighting ──

const KEYWORD_SETS = {
    json: 'true false null'.split(' '),
    js: 'abstract arguments async await boolean break byte case catch char class const constructor continue debugger declare default delete do double else enum export extends false final finally float for from function get goto if implements import in instanceof int interface is keyof let long module namespace native never new null number of package private protected public readonly return set short static string super switch symbol this throw true try type typeof undefined unique unknown var void while with yield'.split(' '),
    py: 'and as assert async await break class continue def del elif else except False finally for from global if import in is lambda None nonlocal not or pass raise return True try while with yield match case'.split(' '),
    java: 'abstract assert boolean break byte case catch char class const continue default do double else enum extends false final finally float for goto if implements import instanceof int interface long native new null package private protected public record return sealed permits short static strictfp super switch synchronized this throw throws transient true try var void volatile while yield'.split(' '),
    c: 'auto break case char const continue default do double else enum extern float for goto if inline int long NULL register restrict return short signed sizeof static struct switch true false typedef union unsigned void volatile while'.split(' '),
    cpp: 'auto bool break case catch char class const constexpr continue default delete do double else enum explicit export extern false final float for friend if inline int long mutable namespace new noexcept nullptr operator override private protected public register return short signed sizeof static struct switch template this throw true try typedef typename union unsigned using virtual void volatile while'.split(' '),
    cs: 'abstract as async await base bool break byte case catch char checked class const continue decimal default delegate do double else enum event explicit extern false finally fixed float for foreach goto if implicit in int interface internal is lock long namespace new null object operator out override params private protected public readonly record ref return sealed short sizeof static string struct switch this throw true try typeof uint ulong unchecked unsafe ushort using var virtual void volatile while'.split(' '),
    go: 'break case chan const continue default defer else fallthrough for func go goto if import interface map package range return select struct switch type var true false nil iota'.split(' '),
    rs: 'as async await break const continue crate dyn else enum extern false fn for if impl in let loop match mod move mut pub ref return self Self static struct super trait true type unsafe use where while'.split(' '),
    rb: 'BEGIN END alias and begin break case class def defined do else elsif end ensure false for if in module next nil not or redo rescue retry return self super then true undef unless until when while yield require include extend attr_accessor attr_reader attr_writer'.split(' '),
    php: 'abstract and array as break callable case catch class clone const continue declare default die do echo else elseif empty enddeclare endfor endforeach endif endswitch endwhile enum eval exit extends final finally fn for foreach function global goto if implements include include_once instanceof insteadof interface isset list match namespace new null or print private protected public readonly require require_once return static switch throw trait true false try unset use var while xor yield'.split(' '),
    swift: 'actor any as associatedtype async await break case catch class continue default defer deinit do else enum extension fallthrough false fileprivate final for func guard if import in init inout internal is let nil open operator private protocol public repeat rethrows return self Self some static struct subscript super switch throw throws true try typealias var where while'.split(' '),
    kt: 'abstract actual annotation as break by catch class companion const constructor continue crossinline data delegate do dynamic else enum expect external false final finally for fun get if import in infix init inline inner interface internal is lateinit noinline null object open operator out override package private protected public reified return sealed set super suspend tailrec this throw true try typealias typeof val var vararg when where while'.split(' '),
    scala: 'abstract case catch class def do else extends false final finally for forSome given if implicit import lazy match new null object override package private protected return sealed super then this throw trait true try type val var while with yield enum export using'.split(' '),
    lua: 'and break do else elseif end false for function goto if in local nil not or repeat return then true until while self require'.split(' '),
    sh: 'if then else elif fi for while until do done case esac in function return exit local export readonly declare set unset source alias true false echo printf cd pwd test'.split(' '),
    ps: 'begin break catch class continue data define do dynamicparam else elseif end enum exit filter finally for foreach from function if in param process return switch throw trap try until using var while true false null'.split(' '),
    bat: 'call cd cls copy del echo else endlocal errorlevel exist exit for goto if in mkdir move not pause rem rmdir set setlocal shift start title type'.split(' '),
    r: 'break else FALSE for function if Inf NA NaN next NULL repeat return TRUE while library require'.split(' '),
    dart: 'abstract as assert async await base break case catch class const continue covariant default deferred do double dynamic else enum export extends extension external factory false final finally for Function get hide if implements import in interface is late library mixin new null on operator part required rethrow return set show static super switch this throw true try typedef var void while with yield int String bool List Map'.split(' '),
    pl: 'my our local if elsif else unless while until for foreach do last next redo return sub use require package die warn print say true false undef and or not eq ne lt gt le ge'.split(' '),
    hs: 'case class data default deriving do else foreign if import in infix infixl infixr instance let module newtype of then type where qualified as hiding'.split(' '),
    ex: 'after alias and case catch cond def defmodule defp defstruct do else end fn for if import in not or raise receive require rescue send spawn throw try true false nil when with use'.split(' '),
    erl: 'after and begin case catch cond end fun if let of receive try when bnot not div rem band and or xor true false undefined ok error'.split(' '),
    sql: 'add all alter and as asc between by case check column constraint create cross default delete distinct drop else end exists foreign from full group having in index inner insert into is join key left like limit not null offset on or order outer primary references right select set table then union unique update using values view when where'.split(' '),
    graphql: 'query mutation subscription fragment on schema type interface union enum input scalar extend directive implements true false null'.split(' '),
    css: []
};

const FORMAT_SYNTAX = {
    json: { family: 'json', keyDelims: ':', keywords: 'json' },
    jsonl: { family: 'json', keyDelims: ':', keywords: 'json' },
    yaml: { family: 'generic', line: ['#'], strings: ['"', "'"], keyDelims: ':' },
    yml: { family: 'generic', line: ['#'], strings: ['"', "'"], keyDelims: ':' },
    toml: { family: 'generic', line: ['#'], strings: ['"', "'"], keyDelims: '=' },
    ini: { family: 'generic', line: ['#', ';'], strings: ['"', "'"], keyDelims: '=' },
    env: { family: 'generic', line: ['#'], strings: ['"', "'"], keyDelims: '=' },
    csv: { family: 'generic', strings: ['"'], numbers: true },
    tsv: { family: 'generic', strings: ['"'], numbers: true },
    tex: { family: 'generic', line: ['%'], strings: ['"'] },
    html: { family: 'markup' },
    xml: { family: 'markup' },
    svg: { family: 'markup' },
    vue: { family: 'markup' },
    svelte: { family: 'markup' },
    css: { family: 'generic', block: ['/*', '*/'], strings: ['"', "'"], keyDelims: ':' },
    sql: { family: 'generic', line: ['--'], block: ['/*', '*/'], strings: ["'", '"'], keywords: 'sql' },
    graphql: { family: 'generic', line: ['#'], strings: ['"'], keywords: 'graphql' },
    js: { family: 'generic', line: ['//'], block: ['/*', '*/'], strings: ['"', "'", '`'], keywords: 'js' },
    ts: { family: 'generic', line: ['//'], block: ['/*', '*/'], strings: ['"', "'", '`'], keywords: 'js' },
    jsx: { family: 'generic', line: ['//'], block: ['/*', '*/'], strings: ['"', "'", '`'], keywords: 'js' },
    tsx: { family: 'generic', line: ['//'], block: ['/*', '*/'], strings: ['"', "'", '`'], keywords: 'js' },
    py: { family: 'generic', line: ['#'], strings: ['"', "'"], keywords: 'py' },
    java: { family: 'generic', line: ['//'], block: ['/*', '*/'], strings: ['"', "'"], keywords: 'java' },
    c: { family: 'generic', line: ['//'], block: ['/*', '*/'], strings: ['"', "'"], keywords: 'c' },
    h: { family: 'generic', line: ['//'], block: ['/*', '*/'], strings: ['"', "'"], keywords: 'c' },
    cpp: { family: 'generic', line: ['//'], block: ['/*', '*/'], strings: ['"', "'"], keywords: 'cpp' },
    hpp: { family: 'generic', line: ['//'], block: ['/*', '*/'], strings: ['"', "'"], keywords: 'cpp' },
    cs: { family: 'generic', line: ['//'], block: ['/*', '*/'], strings: ['"', "'"], keywords: 'cs' },
    go: { family: 'generic', line: ['//'], block: ['/*', '*/'], strings: ['"', "'", '`'], keywords: 'go' },
    rs: { family: 'generic', line: ['//'], block: ['/*', '*/'], strings: ['"', "'"], keywords: 'rs' },
    rb: { family: 'generic', line: ['#'], strings: ['"', "'"], keywords: 'rb' },
    php: { family: 'generic', line: ['//', '#'], block: ['/*', '*/'], strings: ['"', "'"], keywords: 'php' },
    swift: { family: 'generic', line: ['//'], block: ['/*', '*/'], strings: ['"', "'"], keywords: 'swift' },
    kt: { family: 'generic', line: ['//'], block: ['/*', '*/'], strings: ['"', "'"], keywords: 'kt' },
    scala: { family: 'generic', line: ['//'], block: ['/*', '*/'], strings: ['"', "'"], keywords: 'scala' },
    lua: { family: 'generic', line: ['--'], block: ['--[[', ']]'], strings: ['"', "'"], keywords: 'lua' },
    sh: { family: 'generic', line: ['#'], strings: ['"', "'"], keywords: 'sh' },
    bash: { family: 'generic', line: ['#'], strings: ['"', "'"], keywords: 'sh' },
    zsh: { family: 'generic', line: ['#'], strings: ['"', "'"], keywords: 'sh' },
    ps1: { family: 'generic', line: ['#'], block: ['<#', '#>'], strings: ['"', "'"], keywords: 'ps' },
    bat: { family: 'generic', line: ['::', 'rem '], strings: ['"'], keywords: 'bat' },
    r: { family: 'generic', line: ['#'], strings: ['"', "'"], keywords: 'r' },
    dart: { family: 'generic', line: ['//'], block: ['/*', '*/'], strings: ['"', "'"], keywords: 'dart' },
    pl: { family: 'generic', line: ['#'], strings: ['"', "'"], keywords: 'pl' },
    hs: { family: 'generic', line: ['--'], block: ['{-', '-}'], strings: ['"', "'"], keywords: 'hs' },
    ex: { family: 'generic', line: ['#'], strings: ['"', "'"], keywords: 'ex' },
    erl: { family: 'generic', line: ['%'], strings: ['"', "'"], keywords: 'erl' },
    md: { family: 'markdown' },
    rst: { family: 'markdown' }
};

function highlightText(text, ext) {
    const syntax = FORMAT_SYNTAX[ext];
    if (!syntax || !text) return escapeHtml(text || '');
    if (text.length > 200000) return escapeHtml(text);
    if (syntax.family === 'markup') return highlightMarkup(text);
    if (syntax.family === 'markdown') return highlightMarkdown(text);
    return highlightGeneric(text, syntax);
}

function hlSpan(cls, token) {
    return '<span class="hl-' + cls + '">' + escapeHtml(token) + '</span>';
}

function highlightGeneric(text, syntax) {
    const keywords = syntax.keywords
        ? new Set(KEYWORD_SETS[syntax.keywords] || [])
        : null;
    const lineComments = syntax.line || [];
    const block = syntax.block || null;
    const strings = syntax.strings || ['"', "'"];
    const keyDelims = syntax.keyDelims || '';
    const numberRegex = /^(?:0[xX][0-9a-fA-F]+|0[bB][01]+|\d+(?:\.\d+)?(?:[eE][+-]?\d+)?)/;
    const identRegex = /^[A-Za-z_$\u00C0-\uFFFF][\w$\u00C0-\uFFFF]*/;
    let out = '';
    let i = 0;
    const n = text.length;

    while (i < n) {
        const ch = text[i];

        // block comment
        if (block && text.startsWith(block[0], i)) {
            const end = text.indexOf(block[1], i + block[0].length);
            const stop = end < 0 ? n : end + block[1].length;
            out += hlSpan('comment', text.slice(i, stop));
            i = stop;
            continue;
        }
        // line comment
        let matchedLine = false;
        for (const marker of lineComments) {
            if (text.startsWith(marker, i)) {
                let stop = text.indexOf('\n', i);
                if (stop < 0) stop = n;
                out += hlSpan('comment', text.slice(i, stop));
                i = stop;
                matchedLine = true;
                break;
            }
        }
        if (matchedLine) continue;

        // string
        if (strings.includes(ch)) {
            const isBacktick = ch === '`';
            let j = i + 1;
            while (j < n) {
                if (text[j] === '\\') { j += 2; continue; }
                if (text[j] === ch) { j++; break; }
                if (text[j] === '\n' && !isBacktick) break;
                j++;
            }
            const token = text.slice(i, j);
            let cls = 'string';
            if (keyDelims) {
                let k = j;
                while (k < n && (text[k] === ' ' || text[k] === '\t')) k++;
                if (k < n && keyDelims.includes(text[k])) cls = 'key';
            }
            out += hlSpan(cls, token);
            i = j;
            continue;
        }

        // number
        if (ch >= '0' && ch <= '9') {
            const m = numberRegex.exec(text.slice(i, i + 64));
            if (m) {
                out += hlSpan('number', m[0]);
                i += m[0].length;
                continue;
            }
        }

        // identifier
        const im = identRegex.exec(text.slice(i, i + 128));
        if (im) {
            const word = im[0];
            let cls = null;
            if (keywords && keywords.has(word)) {
                cls = 'keyword';
            } else if (keyDelims) {
                let k = i + word.length;
                while (k < n && (text[k] === ' ' || text[k] === '\t')) k++;
                if (k < n && keyDelims.includes(text[k])) cls = 'key';
            }
            out += cls ? hlSpan(cls, word) : escapeHtml(word);
            i += word.length;
            continue;
        }

        out += escapeHtml(ch);
        i++;
    }
    return out;
}

function highlightMarkup(text) {
    let out = '';
    let i = 0;
    const n = text.length;

    while (i < n) {
        if (text.startsWith('<!--', i)) {
            const end = text.indexOf('-->', i + 4);
            const stop = end < 0 ? n : end + 3;
            out += hlSpan('comment', text.slice(i, stop));
            i = stop;
            continue;
        }
        if (text.startsWith('<![CDATA[', i)) {
            const end = text.indexOf(']]>', i + 9);
            const stop = end < 0 ? n : end + 3;
            out += hlSpan('string', text.slice(i, stop));
            i = stop;
            continue;
        }
        if (text[i] === '<') {
            const rest = text.slice(i, i + 64);
            if (/^<[!?]/.test(rest)) {
                const end = text.indexOf('>', i);
                const stop = end < 0 ? n : end + 1;
                out += hlSpan('tag', text.slice(i, stop));
                i = stop;
                continue;
            }
            const head = /^<\/?[A-Za-z][\w:.-]*/.exec(rest);
            if (head) {
                out += hlSpan('tag', head[0]);
                i += head[0].length;
                // attributes until tag close
                while (i < n && text[i] !== '>') {
                    if (text[i] === '"' || text[i] === "'") {
                        const q = text[i];
                        let j = i + 1;
                        while (j < n && text[j] !== q) j++;
                        if (j < n) j++;
                        out += hlSpan('string', text.slice(i, j));
                        i = j;
                    } else if (/\s/.test(text[i])) {
                        out += escapeHtml(text[i]);
                        i++;
                    } else if (text[i] === '=' || text[i] === '/') {
                        out += escapeHtml(text[i]);
                        i++;
                    } else {
                        const attr = /^[^\s=/>]+/.exec(text.slice(i, i + 128));
                        if (attr) {
                            out += hlSpan('attr', attr[0]);
                            i += attr[0].length;
                        } else {
                            out += escapeHtml(text[i]);
                            i++;
                        }
                    }
                }
                if (i < n) {
                    out += hlSpan('tag', text[i]);
                    i++;
                }
                continue;
            }
        }
        let j = text.indexOf('<', i + 1);
        if (j < 0) j = n;
        out += escapeHtml(text.slice(i, j));
        i = j;
    }
    return out;
}

function highlightMarkdown(text) {
    // tokenise line by line: headings, code fences, inline code, links
    const lines = text.split('\n');
    const html = [];
    let inFence = false;
    for (const line of lines) {
        if (/^\s*(```|~~~)/.test(line)) {
            inFence = !inFence;
            html.push(hlSpan('comment', line));
            continue;
        }
        if (inFence) {
            html.push(hlSpan('string', line));
            continue;
        }
        let lineHtml = escapeHtml(line);
        // headings
        lineHtml = lineHtml.replace(/^(\s{0,3}#{1,6}\s.*)$/, '<span class="hl-keyword">$1</span>');
        // inline code
        lineHtml = lineHtml.replace(/`[^`\n]*`/g, m => '<span class="hl-string">' + m + '</span>');
        // bold / italic
        lineHtml = lineHtml.replace(/\*\*[^*\n]+\*\*/g, m => '<span class="hl-key">' + m + '</span>');
        // links
        lineHtml = lineHtml.replace(/\[[^\]\n]*\]\([^)\n]*\)/g, m => '<span class="hl-attr">' + m + '</span>');
        html.push(lineHtml);
    }
    return html.join('\n');
}

let highlightFrame = null;

function renderHighlight() {
    const textArea = document.getElementById('uploadText');
    const codeEl = document.getElementById('uploadHighlightCode');
    const layer = document.getElementById('uploadHighlight');
    if (!textArea || !codeEl || !layer) return;
    const value = textArea.value;
    codeEl.innerHTML = highlightText(value, textFormat) + '\n';
    layer.scrollTop = textArea.scrollTop;
    layer.scrollLeft = textArea.scrollLeft;
}

function scheduleHighlight() {
    if (highlightFrame !== null) return;
    highlightFrame = requestAnimationFrame(function() {
        highlightFrame = null;
        renderHighlight();
    });
}

function syncHighlightScroll() {
    const textArea = document.getElementById('uploadText');
    const layer = document.getElementById('uploadHighlight');
    if (!textArea || !layer) return;
    layer.scrollTop = textArea.scrollTop;
    layer.scrollLeft = textArea.scrollLeft;
}

function initEditorHighlighting() {
    const textArea = document.getElementById('uploadText');
    if (!textArea) return;
    textArea.addEventListener('input', scheduleHighlight);
    textArea.addEventListener('scroll', syncHighlightScroll);
    renderHighlight();
}

// ── Upload ──

async function uploadFile() {
    const fileInput = document.getElementById('fileInput');
    const nameInput = document.getElementById('uploadName');
    const ttlInput = document.getElementById('uploadTtl');

    let file;
    let textName = null;
    const textValue = uploadMode === 'text'
        ? document.getElementById('uploadText').value
        : '';

    if (uploadMode === 'text') {
        if (!textValue) {
            showStatus('Please write some text first', true);
            return;
        }
        const name = nameInput.value.trim();
        textName = textFileName(name);
        const fmt = TEXT_FORMATS[textFormat] || TEXT_FORMATS.txt;
        file = new File([textValue], textName, { type: fmt.mime });
    } else {
        if (!fileInput.files || fileInput.files.length === 0) {
            showStatus('Please select a file first', true);
            return;
        }
        file = fileInput.files[0];
    }

    if (isFileTooLarge(file)) {
        showStatus('File is larger than max size: ' + maxUploadSizeLabel, true);
        return;
    }

    const formData = new FormData();
    formData.append('file', file);
    const name = nameInput.value.trim();
    if (uploadMode === 'text') {
        formData.append('name', textName);
    } else if (name) {
        formData.append('name', name);
    }
    const ttl = parseInt(ttlInput.value) || 0;
    if (ttl > 0) formData.append('ttl', String(ttl));

    try {
        showStatus('Uploading...');
        const resp = await fetch('/api/v0/uploaded-files', {
            method: 'POST',
            body: formData
        });

        if (!resp.ok) {
            const err = await readErrorMessage(resp);
            throw new Error(err || 'Upload failed: ' + resp.status);
        }

        const data = await resp.json();

        // Store locally
        addSessionFile({
            uuid: data.uuid,
            token: data.token,
            name: data.name,
            expiredTime: data.expiredTime
        });

        // Clear form
        if (uploadMode === 'text') {
            document.getElementById('uploadText').value = '';
            renderHighlight();
        } else {
            fileInput.value = '';
            document.getElementById('fileNameDisplay').textContent = '';
            document.getElementById('dropZoneText').style.display = '';
        }
        nameInput.value = '';
        ttlInput.value = '0';
        highlightTtlPreset(0);

        showStatus('File uploaded successfully!');
        openTokenModal(data);
    } catch (err) {
        showStatus('Upload error: ' + err.message, true);
    }
}

// ── Token modal ──

function openTokenModal(data) {
    document.getElementById('modalUuid').textContent = data.uuid;
    document.getElementById('modalToken').textContent = data.token;
    document.getElementById('modalName').textContent = data.name;
    document.getElementById('modalExpires').textContent = formatExpiry(data.expiredTime);
    document.getElementById('modalLink').textContent = buildDownloadUrl(data.uuid, data.token);
    document.getElementById('modalCopyFeedback').textContent = '';
    document.getElementById('tokenModal').style.display = 'flex';
}

function closeTokenModal() {
    document.getElementById('tokenModal').style.display = 'none';
}

function copyCredentials() {
    const uuid = document.getElementById('modalUuid').textContent;
    const token = document.getElementById('modalToken').textContent;
    const text = 'UUID: ' + uuid + '\nToken: ' + token;

    copyToClipboard(text).then(() => {
        const fb = document.getElementById('modalCopyFeedback');
        fb.textContent = 'Credentials copied!';
        fb.style.color = '#80b380';
        setTimeout(() => { fb.textContent = ''; }, 2500);
    }).catch(() => {
        const fb = document.getElementById('modalCopyFeedback');
        fb.textContent = 'Could not copy. Select and copy manually.';
        fb.style.color = '#cc8080';
    });
}

function copyShareLink() {
    const link = document.getElementById('modalLink').textContent;
    const fb = document.getElementById('modalCopyFeedback');

    copyToClipboard(link).then(() => {
        fb.textContent = 'Download link copied!';
        fb.style.color = '#80b380';
        setTimeout(() => { fb.textContent = ''; }, 2500);
    }).catch(() => {
        fb.textContent = 'Could not copy. Select and copy manually.';
        fb.style.color = '#cc8080';
    });
}

// ── Clipboard ──

function copyToClipboard(text) {
    return new Promise((resolve, reject) => {
        if (navigator.clipboard && window.isSecureContext) {
            navigator.clipboard.writeText(text).then(resolve).catch(() => fallbackCopy(text, resolve, reject));
        } else {
            fallbackCopy(text, resolve, reject);
        }
    });
}

function fallbackCopy(text, resolve, reject) {
    try {
        const ta = document.createElement('textarea');
        ta.value = text;
        ta.style.position = 'fixed';
        ta.style.left = '-9999px';
        document.body.appendChild(ta);
        ta.select();
        const ok = document.execCommand('copy');
        document.body.removeChild(ta);
        ok ? resolve() : reject(new Error('execCommand failed'));
    } catch (err) {
        reject(err);
    }
}

// ── My Files tab ──

function renderFilesList() {
    const files = loadSessionFiles();
    const container = document.getElementById('filesList');

    if (files.length === 0) {
        container.innerHTML = '<div class="empty-state">No files uploaded yet in this session.</div>';
        return;
    }

    container.innerHTML = files.map(f => {
        const expires = formatExpiry(f.expiredTime);
        const expired = f.expiredTime > 0 && f.expiredTime < Date.now();
        return `
        <div class="file-card" style="${expired ? 'opacity:0.5;' : ''}">
            <div class="file-card-header">
                <span class="file-card-name">${escapeHtml(f.name)}</span>
                ${expired ? '<span style="color:#cc8080;font-size:0.8rem;">EXPIRED</span>' : ''}
            </div>
            <div class="file-card-meta">
                <span>UUID: ${escapeHtml(f.uuid.substring(0, 8))}…</span>
                <span>Expires: ${expires}</span>
            </div>
            <div class="file-card-actions">
                <button onclick="downloadWithCreds('${f.uuid}','${escapeHtml(f.token)}')">Download</button>
                <button onclick="copyLinkWithCreds('${f.uuid}','${escapeHtml(f.token)}')">Copy link</button>
                <button class="danger" onclick="deleteWithCreds('${f.uuid}','${escapeHtml(f.token)}')">Delete</button>
            </div>
        </div>`;
    }).join('');
}

function downloadWithCreds(uuid, token) {
    window.open(buildDownloadUrl(uuid, token), '_blank');
}

function copyLinkWithCreds(uuid, token) {
    copyToClipboard(buildDownloadUrl(uuid, token))
        .then(() => showStatus('Download link copied!'))
        .catch(() => showStatus('Could not copy link', true));
}

async function deleteWithCreds(uuid, token) {
    if (!confirm('Delete this file permanently?')) return;
    try {
        showStatus('Deleting...');
        const resp = await fetch('/api/v0/uploaded-files/' + uuid + '?token=' + encodeURIComponent(token), {
            method: 'DELETE'
        });
        if (!resp.ok && resp.status !== 204) {
            const err = await resp.text();
            throw new Error(err || 'Delete failed: ' + resp.status);
        }
        removeSessionFile(uuid);
        renderFilesList();
        showStatus('File deleted');
    } catch (err) {
        showStatus('Error: ' + err.message, true);
    }
}

// ── Access File tab ──

function getAccessParams() {
    const uuid = document.getElementById('accessUuid').value.trim();
    const token = document.getElementById('accessToken').value.trim();
    if (!uuid || !token) {
        showStatus('UUID and token are required', true);
        return null;
    }
    return { uuid, token };
}

async function getFileInfo() {
    const p = getAccessParams();
    if (!p) return;

    try {
        showStatus('Loading metadata...');
        const resp = await fetch('/api/v0/uploaded-files/' + p.uuid + '?token=' + encodeURIComponent(p.token));
        if (!resp.ok) {
            const err = await resp.text();
            throw new Error(err || 'Failed: ' + resp.status);
        }
        const data = await resp.json();

        document.getElementById('infoName').textContent = data.name;
        document.getElementById('infoUuid').textContent = data.uuid;
        document.getElementById('infoExpires').textContent = formatExpiry(data.expiredTime);
        document.getElementById('fileInfo').style.display = 'block';
        showStatus('');
    } catch (err) {
        showStatus('Error: ' + err.message, true);
        document.getElementById('fileInfo').style.display = 'none';
    }
}

async function downloadFile() {
    const p = getAccessParams();
    if (!p) return;
    window.open(buildDownloadUrl(p.uuid, p.token), '_blank');
    showStatus('Download started...');
}

async function deleteFile() {
    const p = getAccessParams();
    if (!p) return;
    if (!confirm('Delete this file permanently?')) return;

    try {
        showStatus('Deleting...');
        const resp = await fetch('/api/v0/uploaded-files/' + p.uuid + '?token=' + encodeURIComponent(p.token), {
            method: 'DELETE'
        });
        if (!resp.ok && resp.status !== 204) {
            const err = await resp.text();
            throw new Error(err || 'Delete failed: ' + resp.status);
        }
        removeSessionFile(p.uuid);
        document.getElementById('fileInfo').style.display = 'none';
        document.getElementById('accessUuid').value = '';
        document.getElementById('accessToken').value = '';
        showStatus('File deleted');
        renderFilesList();
    } catch (err) {
        showStatus('Error: ' + err.message, true);
    }
}

// ── Tabs ──

function switchTab(idx) {
    document.querySelectorAll('.tab-btn').forEach((btn, i) => btn.classList.toggle('active', i === idx));
    document.getElementById('uploadTab').style.display = idx === 0 ? 'block' : 'none';
    document.getElementById('filesTab').style.display = idx === 1 ? 'block' : 'none';
    document.getElementById('accessTab').style.display = idx === 2 ? 'block' : 'none';
    document.getElementById('status').textContent = '';
    document.getElementById('fileInfo').style.display = 'none';
    if (idx === 1) renderFilesList();
}

// ── Status ──

let statusTimer;
function showStatus(msg, isError) {
    const el = document.getElementById('status');
    el.textContent = msg;
    el.className = 'status-line' + (isError ? ' err' : msg && msg !== 'Uploading...' ? ' ok' : '');
    clearTimeout(statusTimer);
    if (msg && !isError) {
        statusTimer = setTimeout(() => { el.textContent = ''; el.className = 'status-line'; }, 5000);
    }
}

// ── Helpers ──

async function readErrorMessage(resp) {
    const text = await resp.text();
    if (!text) return '';
    try {
        const data = JSON.parse(text);
        return data.error || text;
    } catch (e) {
        return text;
    }
}

    function escapeHtml(text) {
        const div = document.createElement('div');
        div.textContent = text;
        return div.innerHTML;
    }

    // ── Expose public API ──
    window.switchTab = switchTab;
    window.onFileSelected = onFileSelected;
    window.setUploadMode = setUploadMode;
    window.setTextFormat = setTextFormat;
    window.uploadFile = uploadFile;
    window.setTtlPreset = setTtlPreset;
    window.syncTtlPresets = syncTtlPresets;
    window.copyCredentials = copyCredentials;
    window.copyShareLink = copyShareLink;
    window.closeTokenModal = closeTokenModal;
    window.getFileInfo = getFileInfo;
    window.downloadFile = downloadFile;
    window.deleteFile = deleteFile;
    window.downloadWithCreds = downloadWithCreds;
    window.copyLinkWithCreds = copyLinkWithCreds;
    window.deleteWithCreds = deleteWithCreds;

    // ── Modal overlay click ──
    document.addEventListener('click', function(e) {
        if (e.target.id === 'tokenModal') closeTokenModal();
    });

    // ── Init ──
    window.addEventListener('DOMContentLoaded', function() {
        switchTab(0);
        initTextFormats();
        setUploadMode('file');
        setTextFormat('txt');
        initEditorHighlighting();
        loadMaxUploadSize();
    });
})();

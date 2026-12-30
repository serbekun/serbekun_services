// kanji.js — kanji lookup against /api/v0/kanji. All source text is written
// with textContent: the upstream page is untrusted and must never become HTML.
(function () {
    'use strict';

    const form = document.getElementById('kanjiForm');
    const input = document.getElementById('kanjiInput');
    const button = document.getElementById('lookupBtn');
    const status = document.getElementById('status');
    const result = document.getElementById('result');

    const $ = (id) => document.getElementById(id);

    function el(tag, className, text) {
        const node = document.createElement(tag);
        if (className) node.className = className;
        if (text !== undefined && text !== null) node.textContent = text;
        return node;
    }

    function setStatus(message, isError) {
        status.textContent = message;
        status.classList.toggle('error', !!isError);
    }

    function display(value) {
        if (value === null || value === undefined || value === '') return '—';
        if (Array.isArray(value)) return value.length ? value.join(', ') : '—';
        return String(value);
    }

    function renderReadings(id, values) {
        const box = $(id);
        box.replaceChildren();
        if (!values || !values.length) {
            box.appendChild(el('span', 'empty-note', '—'));
            return;
        }
        for (const reading of values) {
            box.appendChild(el('span', 'reading-chip', reading));
        }
    }

    function render(data) {
        $('kanjiSymbol').textContent = display(data.kanji);
        $('kanjiShort').textContent = display(data.meaningsShort);
        const requested = data.requestedKanji && data.requestedKanji !== data.kanji
            ? 'requested: ' + data.requestedKanji
            : '';
        $('kanjiRequested').textContent = requested;

        const basic = data.basicInfo || {};
        const radical = basic.radical;
        const radicalText = radical
            ? display(radical.kanji) + (radical.reading ? ' (' + radical.reading + ')' : '')
            : '—';
        const fields = [
            ['radical 部首', radicalText],
            ['strokes 画数', display(basic.strokeCount)],
            ['kanji kentei 漢検', display(basic.kankenLevel)],
            ['grade 学年', display(basic.grade)],
            ['categories 種別', display(basic.categories)],
            ['JIS level', display(basic.jisLevel)]
        ];
        const info = $('basicInfo');
        info.replaceChildren();
        for (const [label, value] of fields) {
            const item = el('div', 'info-item');
            item.appendChild(el('dt', null, label));
            item.appendChild(el('dd', null, value));
            info.appendChild(item);
        }

        const readings = data.readings || {};
        renderReadings('onYomi', readings.onYomi);
        renderReadings('kunYomi', readings.kunYomi);

        const meanings = $('meanings');
        meanings.replaceChildren();
        const meaningList = data.meanings || [];
        if (!meaningList.length) {
            meanings.appendChild(el('li', 'empty-note', 'No meanings found.'));
        } else {
            for (const meaning of meaningList) {
                const item = el('li', 'meaning-item');
                item.appendChild(el('span', 'meaning-number', meaning.number !== null && meaning.number !== undefined ? meaning.number + '.' : '•'));
                item.appendChild(el('span', null, meaning.text || ''));
                meanings.appendChild(item);
            }
        }

        const words = $('words');
        words.replaceChildren();
        const wordList = data.words || [];
        if (!wordList.length) {
            words.appendChild(el('p', 'empty-note', 'No example words found.'));
        } else {
            for (const word of wordList) {
                const card = el('div', 'word-card');
                const head = el('div', 'word-head');
                head.appendChild(el('span', 'word-text', word.word || ''));
                if (word.reading) head.appendChild(el('span', 'word-reading', word.reading));
                card.appendChild(head);
                if (word.meaning) card.appendChild(el('div', 'word-meaning', word.meaning));
                words.appendChild(card);
            }
        }

        let meta = 'source: kanji.me';
        if (data.fetchedAt) {
            const date = new Date(data.fetchedAt);
            meta += ' · fetched: ' + (isNaN(date.getTime()) ? data.fetchedAt : date.toLocaleString());
        }
        $('kanjiMeta').textContent = meta;

        result.hidden = false;
    }

    async function lookup(value) {
        result.hidden = true;
        setStatus('looking up…', false);
        button.disabled = true;
        try {
            const res = await fetch('/api/v0/kanji?kanji=' + encodeURIComponent(value));
            const payload = await res.json().catch(() => null);
            if (!res.ok) {
                throw new Error((payload && (payload.message || payload.error)) || 'request failed (' + res.status + ')');
            }
            render(payload);
            setStatus('', false);
        } catch (error) {
            result.hidden = true;
            setStatus(error.message || 'lookup failed', true);
        } finally {
            button.disabled = false;
        }
    }

    form.addEventListener('submit', (event) => {
        event.preventDefault();
        if (button.disabled) return;
        const value = input.value.trim();
        if (![...value].length || [...value].length > 5 || !/^\p{Script=Han}+$/u.test(value)) {
            result.hidden = true;
            setStatus('enter 1–5 kanji characters', true);
            input.focus();
            return;
        }
        lookup(value);
    });
})();

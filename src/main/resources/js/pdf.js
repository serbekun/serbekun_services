(() => {
    'use strict';

    const API = '/api/v0/pdf';
    const PREVIEW_PAGES = 50;
    const MAX_MERGE_FILES = 50;

    const $ = id => document.getElementById(id);

    // region generic helpers

    function make(tag, className, text) {
        const node = document.createElement(tag);
        if (className) node.className = className;
        if (text !== undefined) node.textContent = text;
        return node;
    }

    function setStatus(element, message, kind) {
        element.textContent = message || '';
        element.className = 'status-line' + (kind ? ' ' + kind : '');
    }

    function stem(name) {
        let base = (name || 'document').split(/[\\/]/).pop() || 'document';
        base = base.replace(/\.pdf$/i, '').replace(/[\\/:*?"<>|\u0000-\u001f]+/g, '-').trim();
        return base || 'document';
    }

    function downloadBlob(blob, filename) {
        const url = URL.createObjectURL(blob);
        const link = make('a');
        link.href = url;
        link.download = filename;
        link.style.display = 'none';
        document.body.appendChild(link);
        link.click();
        link.remove();
        setTimeout(() => URL.revokeObjectURL(url), 1000);
    }

    function formatBytes(bytes) {
        if (bytes < 1024) return bytes + ' B';
        if (bytes < 1024 * 1024) return (bytes / 1024).toFixed(1) + ' KB';
        return (bytes / (1024 * 1024)).toFixed(1) + ' MB';
    }

    async function errorFromResponse(response) {
        let message = 'Request failed (' + response.status + ')';
        try {
            const data = await response.json();
            if (data && typeof data.error === 'string') message = data.error;
        } catch (ignored) {
            // Not JSON (for example a proxy's 413 page) — keep the generic text.
        }
        return new Error(message);
    }

    async function readInfo(file) {
        const form = new FormData();
        form.append('file', file, file.name || 'document.pdf');
        const response = await fetch(API + '/info?preview=' + PREVIEW_PAGES, {
            method: 'POST',
            body: form
        });
        if (!response.ok) throw await errorFromResponse(response);
        const info = await response.json();
        if (!info || !Array.isArray(info.pages)) throw new Error('Unexpected response from the PDF service');
        return info;
    }

    async function postPdf(path, form) {
        const response = await fetch(API + path, { method: 'POST', body: form });
        if (!response.ok) throw await errorFromResponse(response);
        return response.blob();
    }

    function mod360(degrees) {
        return ((degrees % 360) + 360) % 360;
    }

    function pagesToRanges(pages) {
        if (!pages.length) return '';
        const parts = [];
        let start = pages[0];
        let previous = pages[0];
        for (let i = 1; i < pages.length; i++) {
            const page = pages[i];
            if (page === previous + 1) {
                previous = page;
            } else {
                parts.push(start === previous ? String(start) : start + '-' + previous);
                start = page;
                previous = page;
            }
        }
        parts.push(start === previous ? String(start) : start + '-' + previous);
        return parts.join(',');
    }

    /**
     * Mirrors the server's one-based page syntax so obvious mistakes are caught
     * before a request. The server still validates everything again.
     */
    function parseSelection(spec, pageCount) {
        const text = (spec || '').trim();
        if (!text) throw new Error('enter at least one page number');

        const selected = [];
        for (const rawPart of text.split(',')) {
            const part = rawPart.trim();
            if (!part) throw new Error('empty page entry in "' + spec + '"');
            const match = part.match(/^(\d+)(?:\s*-\s*(\d+))?$/);
            if (!match) throw new Error('invalid page entry "' + part + '" — use forms like 1 or 3-5');

            const first = Number(match[1]);
            const last = match[2] === undefined ? first : Number(match[2]);
            if (first < 1 || first > pageCount || last < 1 || last > pageCount) {
                throw new Error('page out of range — the document has ' + pageCount + ' ' + (pageCount === 1 ? 'page' : 'pages'));
            }
            if (last < first) throw new Error('range "' + part + '" is reversed');
            for (let page = first; page <= last; page++) selected.push(page - 1);
        }
        return selected;
    }

    function selectionInfoText(selected, extra) {
        if (!selected.size) return 'no pages selected';
        const base = selected.size + ' ' + (selected.size === 1 ? 'page' : 'pages') + ' selected';
        return extra ? base + ' · ' + extra : base;
    }

    function setupDrop(drop, input, onFiles) {
        drop.addEventListener('dragenter', event => {
            event.preventDefault();
            drop.classList.add('dragging');
        });
        drop.addEventListener('dragover', event => {
            event.preventDefault();
            drop.classList.add('dragging');
        });
        drop.addEventListener('dragleave', event => {
            if (!drop.contains(event.relatedTarget)) drop.classList.remove('dragging');
        });
        drop.addEventListener('drop', event => {
            event.preventDefault();
            drop.classList.remove('dragging');
            const files = Array.from(event.dataTransfer ? event.dataTransfer.files : []);
            if (files.length) onFiles(files);
        });
        input.addEventListener('change', () => {
            const files = Array.from(input.files || []);
            input.value = '';
            if (files.length) onFiles(files);
        });
    }

    function buildPageGrid(container, pages, selected, deltas, onToggle) {
        container.replaceChildren();
        pages.forEach((page, index) => {
            const delta = deltas.get(index) || 0;
            const card = make('button', 'page-card' + (selected.has(index) ? ' selected' : ''));
            card.type = 'button';
            card.dataset.index = String(index);
            card.setAttribute('aria-pressed', selected.has(index) ? 'true' : 'false');
            card.setAttribute('aria-label', 'Page ' + page.number + ', select for this operation');

            card.append(make('span', 'page-select-mark', '✓'));

            const thumb = make('span', 'page-thumb');
            if (page.thumbnail) {
                const image = make('img');
                image.src = page.thumbnail;
                image.alt = 'Preview of page ' + page.number;
                image.draggable = false;
                if (delta) image.style.transform = 'rotate(' + delta + 'deg)';
                thumb.append(image);
            } else {
                const placeholder = make('span', 'no-preview');
                placeholder.append(make('strong', '', String(page.number)));
                placeholder.append(make('span', '', 'no preview'));
                thumb.append(placeholder);
            }

            const foot = make('span', 'page-card-foot');
            foot.append(make('span', 'page-number', 'page ' + page.number));
            const total = mod360(page.rotation + delta);
            foot.append(make('span', 'rotation-badge' + (delta ? ' changed' : ''), total + '°'));

            card.append(thumb, foot);
            card.addEventListener('click', () => onToggle(index, card));
            container.append(card);
        });
    }

    // endregion

    // region tabs

    const tabs = Array.from(document.querySelectorAll('.tab-btn'));
    const panels = Array.from(document.querySelectorAll('.panel'));
    tabs.forEach(tab => {
        tab.addEventListener('click', () => {
            tabs.forEach(other => other.classList.toggle('active', other === tab));
            panels.forEach(panel => panel.classList.toggle('active', panel.id === tab.dataset.panel));
        });
    });

    // endregion

    // region rotate

    const rotateState = {
        file: null,
        pages: [],
        selected: new Set(),
        deltas: new Map(),
        busy: false,
        loadId: 0
    };

    const rotateFile = $('rotateFile');
    const rotateDrop = $('rotateDrop');
    const rotateDropText = $('rotateDropText');
    const rotateMeta = $('rotateMeta');
    const rotateControls = $('rotateControls');
    const rotateStatus = $('rotateStatus');
    const rotateDownload = $('rotateDownload');
    const rotatePages = $('rotatePages');

    function updateRotateControls() {
        const changed = rotateState.deltas.size;
        $('rotateSelectionInfo').textContent = selectionInfoText(
            rotateState.selected, changed ? changed + ' with a new angle' : '');
        $('rotateSelectAll').disabled = rotateState.busy || !rotateState.pages.length;
        $('rotateSelectNone').disabled = rotateState.busy || !rotateState.selected.size;
        $('rotateApplyRange').disabled = rotateState.busy || !rotateState.pages.length;
        $('rotateLeft').disabled = rotateState.busy || !rotateState.selected.size;
        $('rotateRight').disabled = rotateState.busy || !rotateState.selected.size;
        $('rotateHalf').disabled = rotateState.busy || !rotateState.selected.size;
        $('rotateReset').disabled = rotateState.busy || !changed;
        rotateDownload.disabled = rotateState.busy || !changed;
    }

    function renderRotatePages() {
        buildPageGrid(
            rotatePages,
            rotateState.pages,
            rotateState.selected,
            rotateState.deltas,
            (index, card) => {
                if (rotateState.busy) return;
                if (rotateState.selected.has(index)) {
                    rotateState.selected.delete(index);
                } else {
                    rotateState.selected.add(index);
                }
                const isSelected = rotateState.selected.has(index);
                card.classList.toggle('selected', isSelected);
                card.setAttribute('aria-pressed', isSelected ? 'true' : 'false');
                updateRotateControls();
            });
    }

    function resetRotate() {
        rotateState.loadId++;
        rotateState.file = null;
        rotateState.pages = [];
        rotateState.selected = new Set();
        rotateState.deltas = new Map();
        rotateState.busy = false;
        rotatePages.replaceChildren();
        rotateMeta.classList.add('hidden');
        rotateControls.classList.add('hidden');
        rotateDrop.classList.remove('filled');
        rotateDropText.textContent = 'drop a PDF here or click to choose';
        setStatus(rotateStatus, '');
        updateRotateControls();
    }

    async function loadRotateFile(file) {
        if (!file || rotateState.busy) return;
        resetRotate();
        rotateState.file = file;
        const loadId = rotateState.loadId;
        setStatus(rotateStatus, 'reading PDF…');

        try {
            const info = await readInfo(file);
            if (loadId !== rotateState.loadId) return;

            rotateState.pages = info.pages;
            $('rotateFileName').textContent = file.name;
            $('rotatePageCount').textContent =
                info.pageCount + ' ' + (info.pageCount === 1 ? 'page' : 'pages') + ' · ' + formatBytes(file.size);
            rotateMeta.classList.remove('hidden');
            rotateControls.classList.remove('hidden');
            rotateDrop.classList.add('filled');
            rotateDropText.textContent = 'drop another PDF or click to replace';
            renderRotatePages();
            updateRotateControls();
            setStatus(rotateStatus, 'select pages, then rotate them');
        } catch (error) {
            if (loadId !== rotateState.loadId) return;
            rotateState.file = null;
            setStatus(rotateStatus, error.message, 'err');
        }
    }

    function applyRotateAngle(angle) {
        if (!rotateState.selected.size) {
            setStatus(rotateStatus, 'select at least one page first', 'err');
            return;
        }
        for (const index of rotateState.selected) {
            const next = mod360((rotateState.deltas.get(index) || 0) + angle);
            if (next === 0) rotateState.deltas.delete(index);
            else rotateState.deltas.set(index, next);
        }
        renderRotatePages();
        updateRotateControls();
        setStatus(rotateStatus, '');
    }

    setupDrop(rotateDrop, rotateFile, files => loadRotateFile(files[0]));

    $('rotateClearFile').addEventListener('click', () => {
        resetRotate();
        rotateFile.value = '';
    });

    $('rotateSelectAll').addEventListener('click', () => {
        if (rotateState.busy) return;
        rotateState.selected = new Set(rotateState.pages.map((_, index) => index));
        renderRotatePages();
        updateRotateControls();
    });

    $('rotateSelectNone').addEventListener('click', () => {
        if (rotateState.busy) return;
        rotateState.selected = new Set();
        renderRotatePages();
        updateRotateControls();
    });

    $('rotateApplyRange').addEventListener('click', () => {
        if (rotateState.busy || !rotateState.pages.length) return;
        const input = $('rotateRange');
        try {
            const indexes = parseSelection(input.value, rotateState.pages.length);
            rotateState.selected = new Set(indexes);
            input.classList.remove('invalid');
            renderRotatePages();
            updateRotateControls();
            setStatus(rotateStatus, '');
        } catch (error) {
            input.classList.add('invalid');
            setStatus(rotateStatus, error.message, 'err');
        }
    });

    $('rotateRange').addEventListener('keydown', event => {
        if (event.key === 'Enter') {
            event.preventDefault();
            $('rotateApplyRange').click();
        }
    });

    $('rotateLeft').addEventListener('click', () => applyRotateAngle(270));
    $('rotateRight').addEventListener('click', () => applyRotateAngle(90));
    $('rotateHalf').addEventListener('click', () => applyRotateAngle(180));

    $('rotateReset').addEventListener('click', () => {
        if (rotateState.busy) return;
        rotateState.deltas.clear();
        renderRotatePages();
        updateRotateControls();
        setStatus(rotateStatus, 'angles reset');
    });

    rotateDownload.addEventListener('click', async () => {
        if (rotateState.busy || !rotateState.file || !rotateState.deltas.size) return;

        rotateState.busy = true;
        updateRotateControls();
        setStatus(rotateStatus, 'building rotated PDF…');

        try {
            const groups = new Map();
            for (const [index, delta] of rotateState.deltas) {
                if (!groups.has(delta)) groups.set(delta, []);
                groups.get(delta).push(index + 1);
            }

            // One request per distinct angle, chained on the previous result.
            // Pages outside a request's selection are untouched, so applying
            // the groups one after another produces exactly the pending state.
            let current = rotateState.file;
            let result = null;
            for (const angle of [90, 180, 270]) {
                const pages = groups.get(angle);
                if (!pages || !pages.length) continue;

                const form = new FormData();
                form.append('file', current, current.name || 'document.pdf');
                form.append('pages', pagesToRanges(pages.sort((a, b) => a - b)));
                form.append('degrees', String(angle));
                result = await postPdf('/rotate', form);
                current = new File([result], 'working.pdf', { type: 'application/pdf' });
            }

            downloadBlob(result, stem(rotateState.file.name) + '-rotated.pdf');
            setStatus(rotateStatus, 'download started — existing signatures, if any, are no longer valid', 'ok');
        } catch (error) {
            setStatus(rotateStatus, error.message, 'err');
        } finally {
            rotateState.busy = false;
            updateRotateControls();
        }
    });

    // endregion

    // region merge

    const mergeState = {
        items: [],
        nextId: 1,
        busy: false,
        loadId: 0
    };

    const mergeFilesInput = $('mergeFiles');
    const mergeDrop = $('mergeDrop');
    const mergeDropText = $('mergeDropText');
    const mergeQueue = $('mergeQueue');
    const mergeQueueHead = $('mergeQueueHead');
    const mergeStatus = $('mergeStatus');
    const mergeDownload = $('mergeDownload');

    function updateMergeControls() {
        mergeDownload.disabled = mergeState.busy || !mergeState.items.length;
        $('mergeClear').disabled = mergeState.busy || !mergeState.items.length;
        mergeQueueHead.classList.toggle('hidden', !mergeState.items.length);
        mergeDrop.classList.toggle('filled', mergeState.items.length > 0);
        mergeDropText.textContent = mergeState.items.length
            ? 'drop more PDFs or click to add files'
            : 'drop PDFs here or click to add files';
    }

    function renderMergeQueue() {
        mergeQueue.replaceChildren();
        mergeState.items.forEach((item, position) => {
            const row = make('div', 'queue-item');
            row.append(make('span', 'queue-order', String(position + 1)));

            const main = make('div', 'queue-main');
            const name = make('span', 'queue-name', item.file.name);
            name.title = item.file.name;
            main.append(name);
            main.append(make('span', 'queue-pages',
                item.pageCount + ' ' + (item.pageCount === 1 ? 'page' : 'pages') + ' · ' + formatBytes(item.file.size)));

            const range = make('input', 'queue-range');
            range.type = 'text';
            range.placeholder = 'all pages (e.g. 1,3-5)';
            range.setAttribute('aria-label', 'Pages from ' + item.file.name);
            range.autocomplete = 'off';
            range.spellcheck = false;
            range.value = item.range;
            range.disabled = mergeState.busy;
            range.addEventListener('input', () => {
                item.range = range.value;
                range.classList.remove('invalid');
                setStatus(mergeStatus, '');
            });
            main.append(range);

            const actions = make('div', 'queue-actions');
            const up = make('button', 'tool-btn icon-btn', '↑');
            up.type = 'button';
            up.title = 'Move up';
            up.setAttribute('aria-label', 'Move ' + item.file.name + ' up');
            up.disabled = position === 0 || mergeState.busy;
            up.addEventListener('click', () => moveMergeItem(item.id, -1));

            const down = make('button', 'tool-btn icon-btn', '↓');
            down.type = 'button';
            down.title = 'Move down';
            down.setAttribute('aria-label', 'Move ' + item.file.name + ' down');
            down.disabled = position === mergeState.items.length - 1 || mergeState.busy;
            down.addEventListener('click', () => moveMergeItem(item.id, 1));

            const remove = make('button', 'tool-btn icon-btn', '×');
            remove.type = 'button';
            remove.title = 'Remove';
            remove.setAttribute('aria-label', 'Remove ' + item.file.name);
            remove.disabled = mergeState.busy;
            remove.addEventListener('click', () => removeMergeItem(item.id));

            actions.append(up, down, remove);
            row.append(main, actions);
            mergeQueue.append(row);
        });
        updateMergeControls();
    }

    function moveMergeItem(id, offset) {
        if (mergeState.busy) return;
        const from = mergeState.items.findIndex(item => item.id === id);
        const to = from + offset;
        if (from < 0 || to < 0 || to >= mergeState.items.length) return;
        const [item] = mergeState.items.splice(from, 1);
        mergeState.items.splice(to, 0, item);
        renderMergeQueue();
        setStatus(mergeStatus, '');
    }

    function removeMergeItem(id) {
        if (mergeState.busy) return;
        mergeState.items = mergeState.items.filter(item => item.id !== id);
        renderMergeQueue();
        setStatus(mergeStatus, '');
    }

    async function addMergeFiles(files) {
        if (mergeState.busy) return;
        const loadId = mergeState.loadId;
        const room = MAX_MERGE_FILES - mergeState.items.length;
        if (room <= 0) {
            setStatus(mergeStatus, 'at most ' + MAX_MERGE_FILES + ' PDFs can be merged at once', 'err');
            return;
        }

        const accepted = files.slice(0, room);
        let hadError = files.length > room;
        if (hadError) {
            setStatus(mergeStatus, 'only the first ' + room + ' file(s) were added — the limit is '
                + MAX_MERGE_FILES + ' PDFs', 'err');
        } else {
            setStatus(mergeStatus, 'reading ' + accepted.length + ' ' + (accepted.length === 1 ? 'file' : 'files') + '…');
        }

        mergeState.busy = true;
        updateMergeControls();
        try {
            for (const file of accepted) {
                try {
                    const info = await readInfo(file);
                    if (loadId !== mergeState.loadId) return;
                    mergeState.items.push({
                        id: mergeState.nextId++,
                        file,
                        pageCount: info.pageCount,
                        range: ''
                    });
                    renderMergeQueue();
                } catch (error) {
                    if (loadId !== mergeState.loadId) return;
                    hadError = true;
                    setStatus(mergeStatus, file.name + ': ' + error.message, 'err');
                }
            }
        } finally {
            if (loadId === mergeState.loadId) {
                mergeState.busy = false;
                renderMergeQueue();
                if (!hadError && mergeState.items.length) {
                    setStatus(mergeStatus, mergeState.items.length + ' '
                        + (mergeState.items.length === 1 ? 'file' : 'files')
                        + ' ready — optional page ranges are applied on download');
                }
            }
        }
    }

    setupDrop(mergeDrop, mergeFilesInput, files => addMergeFiles(files));

    $('mergeClear').addEventListener('click', () => {
        if (mergeState.busy) return;
        mergeState.loadId++;
        mergeState.items = [];
        mergeQueue.replaceChildren();
        updateMergeControls();
        setStatus(mergeStatus, '');
    });

    mergeDownload.addEventListener('click', async () => {
        if (mergeState.busy || !mergeState.items.length) return;

        for (const item of mergeState.items) {
            if (!item.range.trim()) continue;
            try {
                parseSelection(item.range, item.pageCount);
            } catch (error) {
                setStatus(mergeStatus, item.file.name + ': ' + error.message, 'err');
                const rows = mergeQueue.querySelectorAll('.queue-item');
                const position = mergeState.items.indexOf(item);
                const input = rows[position] && rows[position].querySelector('.queue-range');
                if (input) input.classList.add('invalid');
                return;
            }
        }

        mergeState.busy = true;
        renderMergeQueue();
        setStatus(mergeStatus, 'merging PDFs…');

        try {
            const form = new FormData();
            for (const item of mergeState.items) {
                form.append('files', item.file, item.file.name || 'document.pdf');
            }
            if (mergeState.items.some(item => item.range.trim())) {
                form.append('pageRanges', JSON.stringify(
                    mergeState.items.map(item => item.range.trim())));
            }

            const blob = await postPdf('/merge', form);
            downloadBlob(blob, stem(mergeState.items[0].file.name) + '-merged.pdf');
            setStatus(mergeStatus, 'download started — bookmarks, attachments and form fields are not carried over', 'ok');
        } catch (error) {
            setStatus(mergeStatus, error.message, 'err');
        } finally {
            mergeState.busy = false;
            renderMergeQueue();
        }
    });

    // endregion

    // region split

    const splitState = {
        file: null,
        pages: [],
        mode: 'each',
        selected: new Set(),
        groups: [],
        busy: false,
        loadId: 0
    };

    const splitFile = $('splitFile');
    const splitDrop = $('splitDrop');
    const splitDropText = $('splitDropText');
    const splitMeta = $('splitMeta');
    const splitControls = $('splitControls');
    const splitStatus = $('splitStatus');
    const splitDownload = $('splitDownload');
    const splitPages = $('splitPages');

    function splitGroupsAsSpecs() {
        return splitState.groups.map(group =>
            pagesToRanges(group.map(index => index + 1).sort((a, b) => a - b)));
    }

    function updateSplitControls() {
        const loaded = Boolean(splitState.file);
        const groupsMode = splitState.mode === 'groups';
        $('splitEachHint').classList.toggle('hidden', groupsMode);
        $('splitGroupsArea').classList.toggle('hidden', !groupsMode);
        splitPages.classList.toggle('hidden', !groupsMode);

        $('splitSelectAll').disabled = splitState.busy || !splitState.pages.length;
        $('splitSelectNone').disabled = splitState.busy || !splitState.selected.size;
        $('splitAddGroup').disabled = splitState.busy || !splitState.selected.size;
        $('splitSelectionInfo').textContent = selectionInfoText(splitState.selected);

        const count = splitState.groups.length;
        $('splitGroupCount').textContent = count + ' ' + (count === 1 ? 'group' : 'groups');
        $('splitGroupsEmpty').classList.toggle('hidden', count > 0);

        splitDownload.disabled = splitState.busy || !loaded
            || (groupsMode && count === 0);
        $('splitModeEach').disabled = splitState.busy || !loaded;
        $('splitModeGroups').disabled = splitState.busy || !loaded;
    }

    function renderSplitPages() {
        buildPageGrid(
            splitPages,
            splitState.pages,
            splitState.selected,
            new Map(),
            (index, card) => {
                if (splitState.busy) return;
                if (splitState.selected.has(index)) {
                    splitState.selected.delete(index);
                } else {
                    splitState.selected.add(index);
                }
                const isSelected = splitState.selected.has(index);
                card.classList.toggle('selected', isSelected);
                card.setAttribute('aria-pressed', isSelected ? 'true' : 'false');
                updateSplitControls();
            });
    }

    function renderSplitGroups() {
        const list = $('splitGroups');
        list.replaceChildren();

        splitState.groups.forEach((group, position) => {
            const row = make('div', 'group-item');
            row.append(make('span', 'group-index', '#' + (position + 1)));

            const pages = group.map(index => index + 1).sort((a, b) => a - b);
            row.append(make('span', 'group-pages', 'pages ' + pagesToRanges(pages)));

            const actions = make('div', 'group-actions');
            const up = make('button', 'tool-btn icon-btn', '↑');
            up.type = 'button';
            up.title = 'Move group up';
            up.setAttribute('aria-label', 'Move group ' + (position + 1) + ' up');
            up.disabled = position === 0 || splitState.busy;
            up.addEventListener('click', () => moveSplitGroup(position, -1));

            const down = make('button', 'tool-btn icon-btn', '↓');
            down.type = 'button';
            down.title = 'Move group down';
            down.setAttribute('aria-label', 'Move group ' + (position + 1) + ' down');
            down.disabled = position === splitState.groups.length - 1 || splitState.busy;
            down.addEventListener('click', () => moveSplitGroup(position, 1));

            const remove = make('button', 'tool-btn icon-btn', '×');
            remove.type = 'button';
            remove.title = 'Remove group';
            remove.setAttribute('aria-label', 'Remove group ' + (position + 1));
            remove.disabled = splitState.busy;
            remove.addEventListener('click', () => {
                if (splitState.busy) return;
                splitState.groups.splice(position, 1);
                renderSplitGroups();
                updateSplitControls();
                setStatus(splitStatus, '');
            });

            actions.append(up, down, remove);
            row.append(actions);
            list.append(row);
        });
        updateSplitControls();
    }

    function moveSplitGroup(position, offset) {
        if (splitState.busy) return;
        const target = position + offset;
        if (target < 0 || target >= splitState.groups.length) return;
        const [group] = splitState.groups.splice(position, 1);
        splitState.groups.splice(target, 0, group);
        renderSplitGroups();
        setStatus(splitStatus, '');
    }

    function resetSplit() {
        splitState.loadId++;
        splitState.file = null;
        splitState.pages = [];
        splitState.selected = new Set();
        splitState.groups = [];
        splitState.busy = false;
        splitState.mode = 'each';
        $('splitModeEach').checked = true;
        splitPages.replaceChildren();
        $('splitGroups').replaceChildren();
        splitMeta.classList.add('hidden');
        splitControls.classList.add('hidden');
        splitDrop.classList.remove('filled');
        splitDropText.textContent = 'drop a PDF here or click to choose';
        setStatus(splitStatus, '');
        updateSplitControls();
    }

    async function loadSplitFile(file) {
        if (!file || splitState.busy) return;
        resetSplit();
        splitState.file = file;
        const loadId = splitState.loadId;
        setStatus(splitStatus, 'reading PDF…');

        try {
            const info = await readInfo(file);
            if (loadId !== splitState.loadId) return;

            splitState.pages = info.pages;
            $('splitFileName').textContent = file.name;
            $('splitPageCount').textContent =
                info.pageCount + ' ' + (info.pageCount === 1 ? 'page' : 'pages') + ' · ' + formatBytes(file.size);
            splitMeta.classList.remove('hidden');
            splitControls.classList.remove('hidden');
            splitDrop.classList.add('filled');
            splitDropText.textContent = 'drop another PDF or click to replace';
            renderSplitPages();
            renderSplitGroups();
            updateSplitControls();
            setStatus(splitStatus, 'choose how the pages should be split');
        } catch (error) {
            if (loadId !== splitState.loadId) return;
            splitState.file = null;
            setStatus(splitStatus, error.message, 'err');
        }
    }

    setupDrop(splitDrop, splitFile, files => loadSplitFile(files[0]));

    $('splitClearFile').addEventListener('click', () => {
        resetSplit();
        splitFile.value = '';
    });

    Array.from(document.querySelectorAll('input[name="splitMode"]')).forEach(radio => {
        radio.addEventListener('change', () => {
            if (splitState.busy) return;
            splitState.mode = radio.value;
            updateSplitControls();
            setStatus(splitStatus, '');
        });
    });

    $('splitSelectAll').addEventListener('click', () => {
        if (splitState.busy) return;
        splitState.selected = new Set(splitState.pages.map((_, index) => index));
        renderSplitPages();
        updateSplitControls();
    });

    $('splitSelectNone').addEventListener('click', () => {
        if (splitState.busy) return;
        splitState.selected = new Set();
        renderSplitPages();
        updateSplitControls();
    });

    $('splitAddGroup').addEventListener('click', () => {
        if (splitState.busy) return;
        if (!splitState.selected.size) {
            setStatus(splitStatus, 'select at least one page to add a group', 'err');
            return;
        }
        splitState.groups.push(Array.from(splitState.selected).sort((a, b) => a - b));
        splitState.selected = new Set();
        renderSplitPages();
        renderSplitGroups();
        updateSplitControls();
        setStatus(splitStatus, 'group added — each group becomes one PDF in the ZIP');
    });

    splitDownload.addEventListener('click', async () => {
        if (splitState.busy || !splitState.file) return;
        const groupsMode = splitState.mode === 'groups';
        if (groupsMode && !splitState.groups.length) {
            setStatus(splitStatus, 'add at least one group first', 'err');
            return;
        }

        splitState.busy = true;
        updateSplitControls();
        setStatus(splitStatus, 'building ZIP…');

        try {
            const form = new FormData();
            form.append('file', splitState.file, splitState.file.name || 'document.pdf');
            if (groupsMode) {
                form.append('groups', JSON.stringify(splitGroupsAsSpecs()));
            }

            const blob = await postPdf('/split', form);
            downloadBlob(blob, stem(splitState.file.name) + '-split.zip');
            setStatus(splitStatus, 'download started — each PDF inside the ZIP contains only its selected pages', 'ok');
        } catch (error) {
            setStatus(splitStatus, error.message, 'err');
        } finally {
            splitState.busy = false;
            updateSplitControls();
        }
    });

    // endregion

    updateRotateControls();
    updateMergeControls();
    updateSplitControls();
})();

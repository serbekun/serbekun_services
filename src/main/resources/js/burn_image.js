(function () {
    'use strict';

    const DEVICES = ['iphone', 'ipad', 'android', 'windows', 'mac', 'linux'];
    const BROWSERS = ['edge', 'opera', 'firefox', 'chrome', 'safari'];
    const ALLOWED_TYPES = ['image/png', 'image/jpeg', 'image/gif', 'image/webp'];

    let current = null;
    let selectedFile = null;
    let previewUrl = null;

    // ── Option lists ──

    function renderOptions(containerId, values, prefix) {
        const container = document.getElementById(containerId);
        container.innerHTML = values.map((value, i) => `
            <label class="check-item">
                <input type="checkbox" id="${prefix}-${i}" value="${value}">
                <span class="check-box" aria-hidden="true"></span>
                <span class="check-label">${value}</span>
            </label>`).join('');
    }

    function selectedValues(containerId) {
        return Array.from(document.querySelectorAll('#' + containerId + ' input:checked'))
            .map(input => input.value);
    }

    // ── Parsing ──

    function parseList(value) {
        return value.split(/[\n,]+/).map(s => s.trim()).filter(Boolean);
    }

    // ── Image selection ──

    // Accepts a chosen or dropped file, validates its type locally and shows a preview.
    function handleFile(file) {
        if (!file) return;
        if (!ALLOWED_TYPES.includes(file.type)) {
            showStatus('Unsupported image type (allowed: png, jpeg, gif, webp)', true);
            return;
        }
        selectedFile = file;
        if (previewUrl) URL.revokeObjectURL(previewUrl);
        previewUrl = URL.createObjectURL(file);
        document.getElementById('imagePreview').src = previewUrl;
        document.getElementById('imageMeta').textContent =
            file.name + ' — ' + formatBytes(file.size) + ' — ' + file.type;
        document.getElementById('imagePreviewWrap').style.display = 'block';
        document.getElementById('fileDropText').textContent = 'click to choose another image';
        showStatus('');
    }

    function formatBytes(bytes) {
        if (bytes < 1024) return bytes + ' B';
        if (bytes < 1024 * 1024) return (bytes / 1024).toFixed(1) + ' KB';
        return (bytes / (1024 * 1024)).toFixed(2) + ' MB';
    }

    // ── Create ──

    async function createBurnImage() {
        if (!selectedFile) {
            showStatus('Please choose an image first', true);
            return;
        }

        const form = new FormData();
        form.append('file', selectedFile, selectedFile.name);
        form.append('name', selectedFile.name);
        form.append('ttl', String(Number(document.getElementById('burnTtl').value) || 0));

        selectedValues('deviceList').forEach(v => form.append('devices', v));
        selectedValues('browserList').forEach(v => form.append('browsers', v));
        parseList(document.getElementById('ipWhitelist').value)
            .forEach(v => form.append('ipWhitelist', v));
        parseList(document.getElementById('ipBlacklist').value)
            .forEach(v => form.append('ipBlacklist', v));

        try {
            showStatus('Creating...');
            const resp = await fetch('/api/v0/burn-image', {
                method: 'POST',
                body: form
            });

            if (!resp.ok) {
                let message = 'Create failed: ' + resp.status;
                try {
                    const err = await resp.json();
                    if (err && (err.error || err.message)) message = err.error || err.message;
                } catch (e) { /* not json */ }
                throw new Error(message);
            }

            current = await resp.json();
            showStatus('Burn image created!');
            openModal(current);
        } catch (err) {
            showStatus('Error: ' + err.message, true);
        }
    }

    // ── Modal ──

    function openModal(image) {
        document.getElementById('modalLink').textContent = image.url;
        document.getElementById('modalId').textContent = image.id;
        document.getElementById('modalToken').textContent = image.token;
        const expires = image.expiredTime > 0
            ? new Date(image.expiredTime).toLocaleString()
            : 'never (until opened)';
        document.getElementById('modalExpires').textContent = expires;
        document.getElementById('modalFeedback').textContent = '';
        document.getElementById('resultModal').style.display = 'flex';
    }

    function closeModal() {
        document.getElementById('resultModal').style.display = 'none';
    }

    function copyModalLink() {
        if (current) copyWithFeedback(current.url, 'Link copied!');
    }

    function copyCredentials() {
        if (!current) return;
        const text = 'Link: ' + current.url + '\nID: ' + current.id + '\nToken: ' + current.token;
        copyWithFeedback(text, 'Credentials copied!');
    }

    function copyWithFeedback(text, okMessage) {
        copyToClipboard(text).then(() => {
            const fb = document.getElementById('modalFeedback');
            fb.textContent = okMessage;
            fb.style.color = 'var(--ok)';
            setTimeout(() => { fb.textContent = ''; }, 2500);
        }).catch(() => {
            const fb = document.getElementById('modalFeedback');
            fb.textContent = 'Could not copy. Select and copy manually.';
            fb.style.color = 'var(--err)';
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

    // ── TTL presets ──

    // Sets the ttl input to the chosen preset and highlights its button.
    function setTtlPreset(btn, seconds) {
        document.getElementById('burnTtl').value = String(seconds);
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
        const val = parseInt(document.getElementById('burnTtl').value, 10);
        highlightTtlPreset(isNaN(val) ? null : val);
    }

    // ── Status ──

    let statusTimer;
    function showStatus(message, isError) {
        const el = document.getElementById('status');
        el.textContent = message;
        el.className = 'status-line' + (isError ? ' err' : message && !message.endsWith('...') ? ' ok' : '');
        clearTimeout(statusTimer);
        if (message && !isError) {
            statusTimer = setTimeout(() => { el.textContent = ''; el.className = 'status-line'; }, 5000);
        }
    }

    // ── Wiring ──

    function wireDropzone() {
        const drop = document.getElementById('fileDrop');
        const input = document.getElementById('imageFile');

        input.addEventListener('change', function () {
            handleFile(input.files && input.files[0]);
        });

        ['dragenter', 'dragover'].forEach(evt => {
            drop.addEventListener(evt, function (e) {
                e.preventDefault();
                drop.classList.add('dragover');
            });
        });
        ['dragleave', 'drop'].forEach(evt => {
            drop.addEventListener(evt, function (e) {
                e.preventDefault();
                drop.classList.remove('dragover');
            });
        });
        drop.addEventListener('drop', function (e) {
            const files = e.dataTransfer && e.dataTransfer.files;
            handleFile(files && files[0]);
        });

        // Allow dropping onto the whole page as well.
        window.addEventListener('dragover', e => e.preventDefault());
        window.addEventListener('drop', function (e) {
            e.preventDefault();
            const files = e.dataTransfer && e.dataTransfer.files;
            if (files && files.length) handleFile(files[0]);
        });
    }

    window.createBurnImage = createBurnImage;
    window.closeModal = closeModal;
    window.copyModalLink = copyModalLink;
    window.copyCredentials = copyCredentials;
    window.setTtlPreset = setTtlPreset;
    window.syncTtlPresets = syncTtlPresets;

    document.addEventListener('click', function (e) {
        if (e.target.id === 'resultModal') closeModal();
    });

    window.addEventListener('DOMContentLoaded', function () {
        renderOptions('deviceList', DEVICES, 'device');
        renderOptions('browserList', BROWSERS, 'browser');
        highlightTtlPreset(0);
        wireDropzone();
    });
})();

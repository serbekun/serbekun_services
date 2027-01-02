(function () {
    'use strict';

    let objectUrl = null;

    function burnId() {
        return document.body.dataset.burnImageId || '';
    }

    function extensionFor(contentType) {
        switch (contentType) {
            case 'image/png': return 'png';
            case 'image/jpeg': return 'jpg';
            case 'image/gif': return 'gif';
            case 'image/webp': return 'webp';
            default: return 'img';
        }
    }

    async function revealImage() {
        const id = burnId();
        if (!id) {
            showStatus('This link is not valid', true);
            return;
        }

        const btn = document.getElementById('revealBtn');
        btn.disabled = true;
        btn.textContent = 'Revealing...';

        try {
            const resp = await fetch('/api/v0/burn-image/' + encodeURIComponent(id) + '/reveal', {
                method: 'POST'
            });

            if (!resp.ok) {
                // Missing, expired, already opened and blocked are one answer.
                showStatus('This link does not exist or has already been opened', true);
                document.getElementById('revealBox').style.display = 'none';
                return;
            }

            const blob = await resp.blob();
            if (objectUrl) URL.revokeObjectURL(objectUrl);
            objectUrl = URL.createObjectURL(blob);

            const img = document.getElementById('revealedImage');
            img.src = objectUrl;

            const link = document.getElementById('downloadImage');
            link.href = objectUrl;
            link.download = 'burn-image.' + extensionFor(blob.type);

            document.getElementById('revealBox').style.display = 'none';
            document.getElementById('imageBox').style.display = 'block';
        } catch (err) {
            showStatus('Error: ' + err.message, true);
            btn.disabled = false;
            btn.textContent = 'Reveal image';
        }
    }

    function showStatus(message, isError) {
        const el = document.getElementById('status');
        el.textContent = message;
        el.className = 'status-line' + (isError ? ' err' : '');
    }

    window.addEventListener('beforeunload', function () {
        if (objectUrl) URL.revokeObjectURL(objectUrl);
    });

    window.revealImage = revealImage;
})();

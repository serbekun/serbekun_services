/* theme.js — picks the theme from the browser preference and wires the toggle.
   A saved choice wins; otherwise the page follows prefers-color-scheme live,
   including when the OS switches between light and dark while the page is open. */
(function () {
    var root = document.documentElement;
    var media = matchMedia('(prefers-color-scheme: dark)');

    function systemTheme() {
        return media.matches ? 'dark' : 'light';
    }

    function savedTheme() {
        try {
            var saved = localStorage.getItem('theme');
            return saved === 'light' || saved === 'dark' ? saved : null;
        } catch (e) {
            return null;
        }
    }

    function apply(theme) {
        if (theme) {
            root.dataset.theme = theme;
        } else {
            delete root.dataset.theme;
        }
    }

    // Apply before first paint so there is no flash of the wrong theme.
    apply(savedTheme() || systemTheme());

    function onSystemThemeChange() {
        if (!savedTheme()) {
            apply(systemTheme());
        }
    }

    if (media.addEventListener) {
        media.addEventListener('change', onSystemThemeChange);
    } else if (media.addListener) {
        media.addListener(onSystemThemeChange);
    }

    document.addEventListener('DOMContentLoaded', function () {
        var btn = document.querySelector('.theme-toggle');
        if (!btn) return;

        btn.addEventListener('click', function () {
            var current = root.dataset.theme || systemTheme();
            var next = current === 'dark' ? 'light' : 'dark';
            apply(next);
            try { localStorage.setItem('theme', next); } catch (e) {}
        });
    });
})();

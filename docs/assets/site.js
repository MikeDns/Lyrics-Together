(function () {
  var root = document.documentElement, lang = root.lang;
  var theme = document.querySelector('.theme-toggle');
  if (theme) theme.addEventListener('click', function () {
    var dark = root.getAttribute('data-theme') ? root.getAttribute('data-theme') === 'dark' : matchMedia('(prefers-color-scheme: dark)').matches;
    var next = dark ? 'light' : 'dark';
    root.setAttribute('data-theme', next);
    try { localStorage.setItem('lt-site-theme', next); } catch (e) {}
  });
  var toggle = document.querySelector('.nav-toggle'), nav = document.querySelector('.site-nav');
  if (toggle && nav) toggle.addEventListener('click', function () {
    toggle.setAttribute('aria-expanded', nav.classList.toggle('open') ? 'true' : 'false');
  });
  // Les boutons pointent vers la page des versions ; on les fait mener droit au fichier de la dernière.
  var buttons = document.querySelectorAll('[data-download]');
  if (!buttons.length) return;
  fetch('https://api.github.com/repos/MikeDns/Lyrics-Together/releases/latest')
    .then(function (r) { return r.ok ? r.json() : Promise.reject(); })
    .then(function (release) {
      var apk = (release.assets || []).filter(function (a) { return /^Lyrics-Together-[\d.]+\.apk$/.test(a.name); })[0];
      if (!apk) return;
      buttons.forEach(function (a) { a.href = apk.browser_download_url; });
      var size = (apk.size / 1e6).toFixed(1);
      document.querySelectorAll('[data-version]').forEach(function (el) {
        el.textContent = 'Version ' + release.tag_name.replace(/^v/, '') + ', ' + (lang === 'fr' ? size.replace('.', ',') + ' Mo' : size + ' MB');
      });
    })
    .catch(function () {});
})();

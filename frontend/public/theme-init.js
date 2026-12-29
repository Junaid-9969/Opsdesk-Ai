(function () {
  try {
    var stored = window.localStorage.getItem('opsdesk.theme');
    if (stored === 'light' || stored === 'dark') {
      document.documentElement.setAttribute('data-theme', stored);
    }
  } catch (e) {
    /* storage unavailable: follow the operating system */
  }
})();

(() => {
  const root = document.documentElement
  const toggle = document.getElementById('theme-toggle-button')

  if (toggle) {
    toggle.addEventListener('click', () => {
      window.setTimeout(() => {
        const isDark = root.classList.contains('theme-dark')
        try {
          localStorage.setItem('tapik-theme', isDark ? 'dark' : 'light')
          localStorage.setItem('dokka-dark-mode', JSON.stringify(isDark))
        } catch {
          // Keep Dokka's built-in switch working when browser storage is unavailable.
        }
      }, 0)
    })
  }
})()

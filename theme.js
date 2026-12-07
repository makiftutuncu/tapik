(() => {
  const storageKey = 'tapik-theme'
  const root = document.documentElement

  function storedTheme() {
    try {
      const value = localStorage.getItem(storageKey)
      return value === 'light' || value === 'dark' ? value : null
    } catch {
      return null
    }
  }

  function systemTheme() {
    return window.matchMedia?.('(prefers-color-scheme: dark)').matches ? 'dark' : 'light'
  }

  function applyTheme(theme) {
    root.dataset.theme = theme
    const nextTheme = theme === 'dark' ? 'light' : 'dark'
    const label = `Switch to ${nextTheme} theme`
    document.querySelectorAll('[data-theme-toggle]').forEach(button => {
      button.setAttribute('aria-label', label)
      button.setAttribute('title', label)
      const icon = button.querySelector('[data-theme-toggle-icon]')
      const text = button.querySelector('[data-theme-toggle-label]')
      if (icon) icon.textContent = nextTheme === 'dark' ? '☾' : '☀'
      if (text) text.textContent = nextTheme === 'dark' ? 'Dark' : 'Light'
    })
    const color = getComputedStyle(root).getPropertyValue('--tapik-background').trim()
      || getComputedStyle(root).getPropertyValue('--background').trim()
    let meta = document.querySelector('meta[name="theme-color"]')
    if (!meta) {
      meta = document.createElement('meta')
      meta.name = 'theme-color'
      document.head.append(meta)
    }
    meta.content = color
  }

  applyTheme(storedTheme() ?? systemTheme())
  document.querySelectorAll('[data-theme-toggle]').forEach(button => {
    button.addEventListener('click', () => {
      const theme = root.dataset.theme === 'dark' ? 'light' : 'dark'
      try {
        localStorage.setItem(storageKey, theme)
      } catch {
        // Keep the switch working when browser storage is unavailable.
      }
      applyTheme(theme)
    })
  })
})()

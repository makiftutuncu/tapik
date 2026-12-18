;(function () {
  'use strict'

  // The vendored Asciidoctor Tabs script handles only clicks and keeps inactive tabs out of the tab order. This adds
  // the WAI-ARIA tabs keyboard pattern: arrow keys, Home, and End move to and select a tab, and Enter or Space selects
  // the focused tab. Selecting goes through a click so build-tool synchronization and persistence stay in one place.
  var keys = { ArrowLeft: -1, ArrowUp: -1, ArrowRight: 1, ArrowDown: 1 }

  document.addEventListener('keydown', function (event) {
    var tab = event.target
    if (event.altKey || event.ctrlKey || event.metaKey) return
    if (!(tab instanceof Element) || !tab.matches('.tabs .tablist [role="tab"]')) return
    var tabs = Array.prototype.slice.call(tab.closest('[role="tablist"]').querySelectorAll('[role="tab"]'))
    var index = tabs.indexOf(tab)
    var target
    if (event.key in keys) target = tabs[(index + keys[event.key] + tabs.length) % tabs.length]
    else if (event.key === 'Home') target = tabs[0]
    else if (event.key === 'End') target = tabs[tabs.length - 1]
    else if (event.key === 'Enter' || event.key === ' ') target = tab
    else return
    event.preventDefault()
    if (target.getAttribute('aria-selected') !== 'true') target.click()
    target.focus()
  })
})()

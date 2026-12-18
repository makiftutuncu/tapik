import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import { createRequire } from 'node:module'
import path from 'node:path'
import test from 'node:test'

const require = createRequire(import.meta.url)

test('serves the tabs script of the pinned Asciidoctor Tabs extension', async () => {
  const packageDirectory = path.dirname(require.resolve('@asciidoctor/tabs/package.json'))
  const pinned = await readFile(path.join(packageDirectory, 'dist', 'js', 'tabs.js'), 'utf8')
  const served = await readFile(path.resolve('site', 'supplemental-ui', 'js', 'vendor', 'tabs.js'), 'utf8')

  assert.equal(
    served,
    pinned,
    'Copy node_modules/@asciidoctor/tabs/dist/js/tabs.js to site/supplemental-ui/js/vendor/tabs.js after upgrading it.'
  )
})

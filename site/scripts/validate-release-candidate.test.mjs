import assert from 'node:assert/strict'
import test from 'node:test'

import { validateVersionOrder } from './validate-release-candidate.mjs'

test('accepts a new stable version above the latest stable tag', () => {
  assert.equal(validateVersionOrder('v0.6.0', ['v0.5.0', 'v0.4.9', 'v0.6.0-rc.1']), 'v0.5.0')
})

test('rejects a release tag that would reuse or move backwards from a published version', () => {
  assert.throws(() => validateVersionOrder('v0.5.0', ['v0.5.1', 'v0.5.0']), /newer than the latest stable tag v0.5.1/)
  assert.throws(() => validateVersionOrder('v0.4.8', ['v0.5.0']), /newer than the latest stable tag v0.5.0/)
})

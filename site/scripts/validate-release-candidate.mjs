import { execFileSync } from 'node:child_process'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

import { validateReleaseVersion } from './stage-release-documentation.mjs'

const stableTagPattern = /^v(\d+)\.(\d+)\.(\d+)$/

export function validateVersionOrder(releaseTag, existingTags) {
  const requested = parseStableTag(releaseTag)
  const latest = existingTags
    .filter(tag => tag !== releaseTag && stableTagPattern.test(tag))
    .map(tag => ({ tag, version: parseStableTag(tag) }))
    .sort((left, right) => compareVersions(right.version, left.version))[0]

  if (latest && compareVersions(requested, latest.version) <= 0) {
    throw new Error(`Release ${releaseTag} must be newer than the latest stable tag ${latest.tag}.`)
  }
  return latest?.tag ?? null
}

function parseStableTag(tag) {
  const match = stableTagPattern.exec(tag ?? '')
  if (!match) throw new Error(`Expected a stable release tag such as v1.2.3, received ${tag || 'nothing'}.`)
  return match.slice(1).map(Number)
}

function compareVersions(left, right) {
  for (let index = 0; index < left.length; index += 1) {
    if (left[index] !== right[index]) return left[index] - right[index]
  }
  return 0
}

const script = fileURLToPath(import.meta.url)
if (process.argv[1] && path.resolve(process.argv[1]) === script) {
  const repository = path.resolve(path.dirname(script), '..', '..')
  const releaseTag = process.argv[2]
  Promise.all([
    validateReleaseVersion(repository, releaseTag),
    Promise.resolve(execFileSync('git', ['tag', '--list', 'v*'], { cwd: repository, encoding: 'utf8' }))
  ])
    .then(([, tags]) => {
      const latest = validateVersionOrder(releaseTag, tags.split(/\r?\n/).filter(Boolean))
      console.log(`Validated release candidate ${releaseTag}; latest earlier stable tag: ${latest ?? 'none'}.`)
    })
    .catch(cause => {
      console.error(cause.message)
      process.exitCode = 1
    })
}

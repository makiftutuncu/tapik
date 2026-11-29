import path from 'node:path'
import { fileURLToPath } from 'node:url'

import { mavenReleaseArtifacts } from './stage-release-documentation.mjs'

const versionPattern = /^\d+\.\d+\.\d+$/
const gradlePluginCoordinates = [
  { group: 'dev.akif', artifact: 'tapik-plugin-gradle' },
  { group: 'dev.akif.tapik.plugin.gradle', artifact: 'dev.akif.tapik.plugin.gradle.gradle.plugin' }
]

export function centralPomUrl(artifact, version, group = 'dev.akif') {
  const groupPath = group.replaceAll('.', '/')
  return `https://repo.maven.apache.org/maven2/${groupPath}/${artifact}/${version}/${artifact}-${version}.pom`
}

export async function checkCentralArtifacts(repository, version, fetchImpl = fetch) {
  if (!versionPattern.test(version)) throw new Error(`Expected a stable Maven version, received ${version || 'nothing'}.`)
  const artifacts = await mavenReleaseArtifacts(repository, version)
  return Promise.all(artifacts.map(async artifact => {
    const response = await fetchImpl(centralPomUrl(artifact, version), {
      method: 'HEAD',
      signal: AbortSignal.timeout(15_000)
    })
    if (response.status !== 200 && response.status !== 404) {
      throw new Error(`Maven Central returned HTTP ${response.status} for ${artifact}:${version}.`)
    }
    return { artifact, status: response.status }
  }))
}

export async function assertCentralArtifactsAbsent(repository, version, fetchImpl = fetch) {
  const results = await checkCentralArtifacts(repository, version, fetchImpl)
  const existing = results.filter(result => result.status === 200).map(result => result.artifact)
  if (existing.length > 0) {
    throw new Error(`Maven Central already contains ${existing.join(', ')} at version ${version}. Published versions are immutable.`)
  }
  return results.map(result => result.artifact)
}

export async function waitForCentralArtifacts(repository, version, options = {}) {
  const {
    fetchImpl = fetch,
    attempts = 20,
    intervalMs = 30_000,
    pause = ms => new Promise(resolve => setTimeout(resolve, ms))
  } = options

  let missing = []
  for (let attempt = 1; attempt <= attempts; attempt += 1) {
    const results = await checkCentralArtifacts(repository, version, fetchImpl)
    missing = results.filter(result => result.status !== 200).map(result => result.artifact)
    if (missing.length === 0) return results.map(result => result.artifact)
    if (attempt < attempts) await pause(intervalMs)
  }

  throw new Error(
    `Maven Central has not made these tapik ${version} POMs available after ${attempts} checks: ${missing.join(', ')}.`
  )
}

export async function assertGradlePluginArtifactsAbsent(version, fetchImpl = fetch) {
  if (!versionPattern.test(version)) throw new Error(`Expected a stable Maven version, received ${version || 'nothing'}.`)
  const results = await Promise.all(gradlePluginCoordinates.map(async coordinate => {
    const response = await fetchImpl(centralPomUrl(coordinate.artifact, version, coordinate.group), {
      method: 'HEAD',
      signal: AbortSignal.timeout(15_000)
    })
    if (response.status !== 200 && response.status !== 404) {
      throw new Error(`Maven Central returned HTTP ${response.status} for ${coordinate.group}:${coordinate.artifact}:${version}.`)
    }
    return { ...coordinate, status: response.status }
  }))
  const existing = results.filter(result => result.status === 200)
  if (existing.length > 0) {
    throw new Error(
      `Maven Central already contains ${existing.map(({ group, artifact }) => `${group}:${artifact}`).join(', ')} ` +
        `at version ${version}. Published versions are immutable.`
    )
  }
  return results.map(({ group, artifact }) => `${group}:${artifact}`)
}

const script = fileURLToPath(import.meta.url)
if (process.argv[1] && path.resolve(process.argv[1]) === script) {
  const [mode, version] = process.argv.slice(2)
  const repository = path.resolve(path.dirname(script), '..', '..')
  const check =
    mode === '--assert-absent'
      ? assertCentralArtifactsAbsent(repository, version)
      : mode === '--assert-gradle-plugin-absent'
        ? assertGradlePluginArtifactsAbsent(version)
        : mode === '--wait'
          ? waitForCentralArtifacts(repository, version)
          : Promise.reject(new Error('Usage: node check-maven-central.mjs --assert-absent|--assert-gradle-plugin-absent|--wait VERSION'))

  check
    .then(artifacts => console.log(`Maven Central ${mode === '--wait' ? 'contains' : 'does not contain'} ${artifacts.length} tapik artifacts at ${version}.`))
    .catch(cause => {
      console.error(cause.message)
      process.exitCode = 1
    })
}

import assert from 'node:assert/strict'
import { mkdtemp, mkdir, rm, writeFile } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import path from 'node:path'
import test from 'node:test'

import {
  assertCentralArtifactsAbsent,
  assertMultiplatformArtifactsAbsent,
  centralPomUrl,
  waitForMultiplatformArtifacts,
  waitForCentralArtifacts
} from './check-maven-central.mjs'

test('builds Maven Central POM URLs for tapik artifacts', () => {
  assert.equal(
    centralPomUrl('tapik-core', '0.6.0'),
    'https://repo.maven.apache.org/maven2/dev/akif/tapik-core/0.6.0/tapik-core-0.6.0.pom'
  )
})

test('requires every multiplatform variant and its Gradle metadata', async () => {
  const requested = []
  await assert.rejects(
    waitForMultiplatformArtifacts('0.6.0', {
      attempts: 1,
      fetchImpl: async url => {
        requested.push(url)
        return { status: url.endsWith('tapik-outcome-iossimulatorarm64-0.6.0.module') ? 404 : 200 }
      }
    }),
    /tapik-outcome-iossimulatorarm64/
  )
  assert.equal(requested.length, 24)
  assert.ok(requested.some(url => url.endsWith('tapik-value-types-0.6.0.module')))
  assert.ok(requested.some(url => url.endsWith('tapik-value-types-js-0.6.0.pom')))
})

test('rejects publishing a partially visible multiplatform release again', async () => {
  await assert.rejects(
    assertMultiplatformArtifactsAbsent('0.6.0', async url => ({
      status: url.endsWith('tapik-value-types-jvm-0.6.0.pom') ? 200 : 404
    })),
    /already contains tapik-value-types-jvm/
  )
})

test('excludes the Gradle-built JVM variants from the Maven publication check', async () => {
  const repository = await releaseWorkspace()
  try {
    const requested = []
    await assertCentralArtifactsAbsent(repository, '0.6.0', async url => {
      requested.push(url)
      return { status: 404 }
    })
    assert.deepEqual(requested, [
      centralPomUrl('tapik-parent', '0.6.0'),
      centralPomUrl('tapik-core', '0.6.0')
    ])
  } finally {
    await rm(repository, { recursive: true, force: true })
  }
})

test('rejects a Maven version that is already published', async () => {
  const repository = await releaseWorkspace()
  try {
    await assert.rejects(
      assertCentralArtifactsAbsent(repository, '0.6.0', async () => ({ status: 200 })),
      /already contains tapik-parent, tapik-core/
    )
  } finally {
    await rm(repository, { recursive: true, force: true })
  }
})

test('waits until every Maven artifact is visible', async () => {
  const repository = await releaseWorkspace()
  try {
    const requests = new Map()
    const artifacts = await waitForCentralArtifacts(repository, '0.6.0', {
      attempts: 3,
      intervalMs: 0,
      pause: async () => {},
      fetchImpl: async url => {
        const count = (requests.get(url) ?? 0) + 1
        requests.set(url, count)
        return { status: count < 3 ? 404 : 200 }
      }
    })
    assert.deepEqual(artifacts, ['tapik-parent', 'tapik-core'])
    assert.equal([...requests.values()].reduce((sum, count) => sum + count, 0), 6)
  } finally {
    await rm(repository, { recursive: true, force: true })
  }
})

async function releaseWorkspace() {
  const repository = await mkdtemp(path.join(tmpdir(), 'tapik-central-check-'))
  await mkdir(path.join(repository, 'docs'), { recursive: true })
  await Promise.all(['core', 'outcome', 'value-types'].map(module => mkdir(path.join(repository, module))))
  await writeFile(
    path.join(repository, 'pom.xml'),
    '<project><groupId>dev.akif</groupId><artifactId>tapik-parent</artifactId><version>0.6.0</version>' +
      '<modules><module>core</module><module>outcome</module><module>value-types</module></modules></project>'
  )
  await writeFile(
    path.join(repository, 'core', 'pom.xml'),
    '<project><parent><artifactId>tapik-parent</artifactId><version>0.6.0</version></parent>' +
      '<artifactId>tapik-core</artifactId></project>'
  )
  for (const module of ['outcome', 'value-types']) {
    await writeFile(
      path.join(repository, module, 'pom.xml'),
      '<project><parent><artifactId>tapik-parent</artifactId><version>0.6.0</version></parent>' +
        `<artifactId>tapik-${module}-jvm</artifactId></project>`
    )
  }
  return repository
}

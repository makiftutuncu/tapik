import { mkdir, rename, rm, writeFile } from 'node:fs/promises'
import { dirname, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const bundleUrl =
  'https://gitlab.com/antora/antora-ui-default/-/jobs/artifacts/HEAD/raw/build/ui-bundle.zip?job=bundle-stable'
const scriptDirectory = dirname(fileURLToPath(import.meta.url))
const output = resolve(scriptDirectory, '../target/antora-ui-bundle.zip')
const temporaryOutput = `${output}.download`

await mkdir(dirname(output), { recursive: true })
await rm(temporaryOutput, { force: true })

console.log(`Downloading Antora's stable UI bundle from ${bundleUrl}`)
const response = await fetch(bundleUrl, { redirect: 'follow' })
if (!response.ok) {
  throw new Error(`Cannot download Antora UI bundle: ${response.status} ${response.statusText}`)
}

const contents = Buffer.from(await response.arrayBuffer())
if (contents[0] !== 0x50 || contents[1] !== 0x4b) {
  throw new Error('Downloaded Antora UI bundle is not a ZIP archive')
}

await writeFile(temporaryOutput, contents)
await rename(temporaryOutput, output)
console.log(`Downloaded Antora UI bundle to ${output}`)

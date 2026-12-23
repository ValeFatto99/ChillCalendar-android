// Scarica in www/ l'interfaccia pubblicata insieme al sito: è quella con cui parte
// l'app appena installata. Poi si aggiorna da sola (vedi ShellPlugin.java).
import { createHash } from 'node:crypto'
import { mkdirSync, rmSync, writeFileSync } from 'node:fs'
import { dirname, join, normalize } from 'node:path'
import { unzipSync } from 'fflate'

const site = process.env.SITE ?? 'https://chillcalendar.vercel.app'
const get = async path => {
  const r = await fetch(new URL(path, site))
  if (!r.ok) throw new Error(`${path}: ${r.status}`)
  return new Uint8Array(await r.arrayBuffer())
}
const latest = JSON.parse(new TextDecoder().decode(await get('/app/latest.json')))
const zip = await get(latest.file)
if (createHash('sha256').update(zip).digest('hex') !== latest.sha256) throw new Error('Il file scaricato non è integro')

rmSync('www', { recursive: true, force: true })
for (const [name, bytes] of Object.entries(unzipSync(zip))) {
  const file = join('www', normalize(name))
  if (!file.startsWith(join('www', '/'))) throw new Error(`Nome non valido: ${name}`)
  mkdirSync(dirname(file), { recursive: true })
  writeFileSync(file, bytes)
}
writeFileSync('www/bundle.json', JSON.stringify({ id: latest.id }))
console.log(`Interfaccia ${latest.id} in www/`)

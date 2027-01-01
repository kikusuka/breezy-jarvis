// World headlines from Wikipedia's "In the news". This is outside text: it is only
// ever shown and read aloud, never treated as something you asked for.
const hosts = ['https://en.wikipedia.org/api/rest_v1/feed/featured/', 'https://api.wikimedia.org/feed/v1/wikipedia/en/featured/']

const who = 'BreezyAssistant/0.15 (https://github.com/kikusuka/breezy-jarvis)'
const agent = { 'User-Agent': who, 'Api-User-Agent': who }
const entities = { amp: '&', quot: '"', apos: "'", nbsp: ' ', lt: '<', gt: '>' }
const plain = html => String(html)
  .replace(/<!--[\s\S]*?-->/g, '')
  .replace(/<[^>]*>/g, '')
  .replace(/&(#\d+|\w+);/g, (all, e) => e[0] === '#' ? String.fromCodePoint(Math.min(Number(e.slice(1)), 0x10FFFF)) : entities[e] ?? all)
  .replace(/\s*\([^()]*\bpictured\b[^()]*\)/gi, '')
  .replace(/\s+/g, ' ').replace(/ +(?=[.,;:!?])/g, '').trim()

const good = c => c && Math.abs(c.lat) <= 90 && Math.abs(c.lon) <= 180
const nameOf = l => String(l.titles?.normalized || l.title || '').replace(/_/g, ' ')

/** The feed often leaves places out, so ask Wikipedia about the pages each story links to. */
async function locate (feed, fetch) {
  const lost = (feed.news || []).slice(0, 8).filter(n => !(n.links || []).some(l => good(l.coordinates)))
  const names = [...new Set(lost.flatMap(n => (n.links || []).map(nameOf)).filter(t => t && !t.includes('|')))].slice(0, 50)
  if (!names.length) return
  const url = 'https://en.wikipedia.org/w/api.php?action=query&format=json&formatversion=2&prop=coordinates&colimit=max&coprimary=all&titles=' + encodeURIComponent(names.join('|'))
  try {
    const reply = await fetch(url, { signal: AbortSignal.timeout(10000), headers: agent })
    if (!reply.ok) return
    const at = new Map((await reply.json()).query.pages.filter(p => p.coordinates).map(p => [p.title, p.coordinates[0]]))
    for (const l of lost.flatMap(n => n.links || [])) if (at.has(nameOf(l))) l.coordinates = at.get(nameOf(l))
  } catch {} // the headlines still get told, the plane just stays put
}

const countries = require('./countries.json') // made from Natural Earth
/** The first country a headline names, longest name first so "South Sudan" beats "Sudan". */
function named (text) {
  const found = Object.keys(countries).sort((a, b) => b.length - a.length)
    .map(name => ({ name, at: text.search(new RegExp('\\b' + name.replace(/\./g, '\\.') + '\\b')), size: name.length }))
    .filter(f => f.at >= 0)
  const first = found.filter(f => !found.some(o => o.size > f.size && f.at >= o.at && f.at < o.at + o.size)).sort((a, b) => a.at - b.at)[0]
  return first && { lat: countries[first.name][0], lon: countries[first.name][1] }
}

/** Up to five stories, each with a place when Wikipedia gives one. */
function read (feed) {
  return (Array.isArray(feed?.news) ? feed.news : []).map(item => {
    const at = (item.links || []).map(l => l.coordinates).find(good)
    const text = plain(item.story || '').slice(0, 300)
    const where = at || named(text)
    return { text, ...(where ? { lat: where.lat, lon: where.lon } : {}) }
  }).filter(s => s.text).slice(0, 5)
}

async function headlines (fetch, now = new Date()) {
  const day = now.toISOString().slice(0, 10).replace(/-/g, '/')
  for (const host of hosts) {
    try {
      const reply = await fetch(host + day, { signal: AbortSignal.timeout(15000), headers: agent })
      if (!reply.ok) continue
      const feed = await reply.json()
      await locate(feed, fetch)
      const stories = read(feed)
      if (stories.length) return stories
    } catch {}
  }
  return []
}

module.exports = { headlines, read, locate, agent }

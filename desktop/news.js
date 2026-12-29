// World headlines from Wikipedia's "In the news". This is outside text: it is only
// ever shown and read aloud, never treated as something you asked for.
const hosts = ['https://en.wikipedia.org/api/rest_v1/feed/featured/', 'https://api.wikimedia.org/feed/v1/wikipedia/en/featured/']

const entities = { amp: '&', quot: '"', apos: "'", nbsp: ' ', lt: '<', gt: '>' }
const plain = html => String(html)
  .replace(/<!--[\s\S]*?-->/g, '')
  .replace(/<[^>]*>/g, '')
  .replace(/&(#\d+|\w+);/g, (all, e) => e[0] === '#' ? String.fromCodePoint(Math.min(Number(e.slice(1)), 0x10FFFF)) : entities[e] ?? all)
  .replace(/\s*\([^()]*\bpictured\b[^()]*\)/gi, '')
  .replace(/\s+/g, ' ').trim()

/** Up to five stories, each with a place when Wikipedia gives one. */
function read (feed) {
  return (Array.isArray(feed?.news) ? feed.news : []).map(item => {
    const at = (item.links || []).map(l => l.coordinates).find(c => c && Math.abs(c.lat) <= 90 && Math.abs(c.lon) <= 180)
    return { text: plain(item.story || '').slice(0, 300), ...(at ? { lat: at.lat, lon: at.lon } : {}) }
  }).filter(s => s.text).slice(0, 5)
}

async function headlines (fetch, now = new Date()) {
  const day = now.toISOString().slice(0, 10).replace(/-/g, '/')
  for (const host of hosts) {
    try {
      const reply = await fetch(host + day, { signal: AbortSignal.timeout(15000), headers: { 'Api-User-Agent': 'BreezyAssistant (https://github.com/kikusuka/breezy-jarvis)' } })
      const stories = reply.ok ? read(await reply.json()) : []
      if (stories.length) return stories
    } catch {}
  }
  return []
}

module.exports = { headlines, read }

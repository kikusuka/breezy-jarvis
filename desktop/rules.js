// What Breezy does without asking any AI. Only your own words reach this file.
const sites = {
  youtube: 'https://www.youtube.com', google: 'https://www.google.com', gmail: 'https://mail.google.com',
  github: 'https://github.com', whatsapp: 'https://web.whatsapp.com', spotify: 'https://open.spotify.com'
}

// Tools that can change the system are never opened by voice or text
const offLimits = /uninstall|command prompt|powershell|terminal|registry|regedit|\bcmd\b|disk (management|cleanup)|reset/i

function parse (input) {
  const t = input.trim().replace(/[.!?]+$/, '')
    .replace(/^(hey |ok |okay )?breezy\b[,.!? ]*/i, '').replace(/^(please|can you|could you)\s+/i, '').trim()
  const q = encodeURIComponent
  let m
  if ((m = t.match(/^play (.+?)(?: on youtube)?$/i))) {
    return { type: 'url', url: 'https://www.youtube.com/results?search_query=' + q(m[1]), say: `Opening YouTube for ${m[1]}.` }
  }
  if ((m = t.match(/^(?:google|search(?: the web| online| google)? for) (.+)$/i))) {
    return { type: 'url', url: 'https://www.google.com/search?q=' + q(m[1]), say: `Searching for ${m[1]}.` }
  }
  if ((m = t.match(/^(?:navigate|directions|take me)(?: to)? (.+)$/i))) {
    return { type: 'url', url: 'https://www.google.com/maps/search/' + q(m[1]), say: `Opening a map for ${m[1]}.` }
  }
  if ((m = t.match(/^(?:open|launch|start) (?:the )?(.+?)(?: app)?$/i))) {
    const name = m[1].toLowerCase()
    if (offLimits.test(name)) return { type: 'say', say: "I don't open system tools." }
    return { type: 'app', name, url: Object.hasOwn(sites, name) ? sites[name] : null }
  }
  return { type: 'chat' }
}

/** Picks the Start menu shortcut that matches a spoken name, if exactly one is clearly it. */
function pickShortcut (name, shortcuts) {
  const allowed = shortcuts.filter(s => !offLimits.test(s.name))
  const exact = allowed.find(s => s.name.toLowerCase() === name)
  if (exact) return exact
  const near = allowed.filter(s => s.name.toLowerCase().split(/\s+/).join(' ').includes(name))
  return near.sort((a, b) => a.name.length - b.name.length)[0] || null
}

module.exports = { parse, pickShortcut }

// Runs on the build machine: are real headlines still arriving?
const { headlines } = require('./news')
headlines(fetch).then(stories => {
  if (!stories.length) { console.log('::error::No headlines came back from Wikipedia'); process.exit(1) }
  console.log(`::notice::${stories.length} headlines, ${stories.filter(s => 'lat' in s).length} with a place. First: ${stories[0].text}`)
})

headlines(fetch).then(stories => {
  console.log('::notice::Places: ' + stories.map(s => ('lat' in s ? `[${s.lat.toFixed(0)},${s.lon.toFixed(0)}] ` : '[none] ') + s.text.slice(0, 60)).join(' | '))
})

// Says why places are missing, if they are
const probe = 'https://en.wikipedia.org/w/api.php?action=query&format=json&formatversion=2&prop=coordinates&colimit=max&coprimary=all&titles=Guyana%7CIsrael%7CFrance'
fetch(probe, { headers: { 'Api-User-Agent': 'BreezyAssistant (https://github.com/kikusuka/breezy-jarvis)' } })
  .then(async r => console.log(`::notice::Place lookup ${r.status}: ${(await r.text()).slice(0, 400)}`))
  .catch(e => console.log('::notice::Place lookup failed: ' + e.message))
const day = new Date().toISOString().slice(0, 10).replace(/-/g, '/')
fetch('https://en.wikipedia.org/api/rest_v1/feed/featured/' + day).then(async r => {
  const n = r.ok ? (await r.json()).news || [] : []
  console.log(`::notice::Feed ${r.status}, links of story 2: ${JSON.stringify((n[1]?.links || []).map(l => [l.titles?.normalized, l.coordinates || null]))}`)
})

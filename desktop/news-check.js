// Runs on the build machine: are real headlines still arriving?
const { headlines, agent } = require('./news')
headlines(fetch).then(stories => {
  if (!stories.length) { console.log('::error::No headlines came back from Wikipedia'); process.exit(1) }
  console.log(`::notice::${stories.length} headlines, ${stories.filter(s => 'lat' in s).length} with a place. First: ${stories[0].text}`)
})

// Says why places are missing, if they are
const probe = 'https://en.wikipedia.org/w/api.php?action=query&format=json&formatversion=2&prop=coordinates&colimit=max&coprimary=all&titles=Guyana%7CIsrael%7CFrance'
fetch(probe, { headers: agent })
  .then(async r => console.log(`::notice::Place lookup ${r.status}: ${(await r.text()).slice(0, 200)}`))
  .catch(e => console.log('::notice::Place lookup failed: ' + e.message))

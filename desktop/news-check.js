// Runs on the build machine: are real headlines still arriving?
const { headlines } = require('./news')
headlines(fetch).then(stories => {
  if (!stories.length) { console.log('::error::No headlines came back from Wikipedia'); process.exit(1) }
  console.log(`::notice::${stories.length} headlines, ${stories.filter(s => 'lat' in s).length} with a place. First: ${stories[0].text}`)
})


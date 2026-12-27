// You paste a key; this works out whose it is and which model to use.
const providers = [
  { name: 'OpenRouter', is: /^sk-or-/, url: 'https://openrouter.ai/api/v1', like: [/^openrouter\/auto$/] },
  { name: 'Anthropic', is: /^sk-ant-/, url: 'https://api.anthropic.com/v1', like: [/haiku/, /sonnet/] },
  { name: 'Groq', is: /^gsk_/, url: 'https://api.groq.com/openai/v1', like: [/llama.*versatile/, /llama.*instant/, /llama/] },
  { name: 'Google Gemini', is: /^(AIza|AQ\.)/, url: 'https://generativelanguage.googleapis.com/v1beta/openai', like: [/^gemini-[\d.]+-flash$/, /^gemini-[\d.]+-flash-lite$/, /^gemini-flash-latest$/] },
  { name: 'OpenAI', is: /^sk-/, url: 'https://api.openai.com/v1', like: [/^gpt-[\d.]+-mini$/, /^gpt-[\d.]+o?-mini$/, /^gpt-[\d.]+$/] }
]

const whose = key => providers.find(p => p.is.test(key)) || null

function pickModel (provider, ids) {
  const names = ids.map(id => id.replace(/^models\//, ''))
  for (const pattern of provider.like) {
    const found = names.filter(n => pattern.test(n)).sort((a, b) => b.localeCompare(a, 'en', { numeric: true }))
    if (found.length) return found[0]
  }
  return provider.name === 'OpenRouter' ? 'openrouter/auto' : null
}

/** Other models of the same service, best first, for when one is busy, retired or out of free quota. */
function others (provider, ids, not) {
  const names = ids.map(id => id.replace(/^models\//, ''))
  return [...new Set(provider.like.flatMap(p => names.filter(n => p.test(n)).sort((a, b) => b.localeCompare(a, 'en', { numeric: true }))))]
    .filter(n => n !== not).slice(0, 4)
}

async function spares (key, not, get = fetch) {
  const provider = whose(key)
  if (!provider) return []
  const headers = provider.name === 'Anthropic' ? { 'x-api-key': key, 'anthropic-version': '2023-06-01' } : { Authorization: 'Bearer ' + key }
  try {
    const reply = await get(provider.url + '/models', { headers, redirect: 'error', signal: AbortSignal.timeout(20000) })
    return reply.ok ? others(provider, (await reply.json()).data.map(m => m.id), not) : []
  } catch { return [] }
}

/** Asks the key's own service which models it has. The key goes nowhere else. */
async function connect (key, get = fetch) {
  const provider = whose(key)
  if (!provider) return { problem: "I don't recognise that key. Open 'another service' below and fill in the address." }
  const headers = provider.name === 'Anthropic' ? { 'x-api-key': key, 'anthropic-version': '2023-06-01' } : { Authorization: 'Bearer ' + key }
  try {
    const reply = await get(provider.url + '/models', { headers, redirect: 'error', signal: AbortSignal.timeout(20000) })
    if (!reply.ok) return { problem: `${provider.name} didn't accept that key (error ${reply.status}).` }
    const model = pickModel(provider, (await reply.json()).data.map(m => m.id))
    return model ? { name: provider.name, url: provider.url, model } : { problem: `I couldn't choose a model from ${provider.name}. Set one below.` }
  } catch {
    return { problem: `I couldn't reach ${provider.name}.` }
  }
}

module.exports = { whose, pickModel, others, spares, connect }

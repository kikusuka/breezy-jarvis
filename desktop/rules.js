// What Breezy does without asking any AI. Only your own words reach this file.
const sites = {
  youtube: 'https://www.youtube.com', google: 'https://www.google.com', gmail: 'https://mail.google.com',
  github: 'https://github.com', whatsapp: 'https://web.whatsapp.com', spotify: 'https://open.spotify.com'
}

// Tools that can change the system are never opened by voice or text
const offLimits = /uninstall|command prompt|powershell|terminal|registry|regedit|\bcmd\b|disk (management|cleanup)|reset/i

function parse (input) {
  const t = input.trim().replace(/[.!?]+$/, '')
    .replace(/^(hey |hi |ok |okay )?breezy\b[,.!? ]*/i, '')
    .replace(/^(hey|hi|ok|okay)[, ]+(?=(can|could|would|will) you |please |open )/i, '')
    .replace(/^((can|could|would|will) you |please )+/i, '').replace(/( (for me|please))+$/i, '')
    .replace(/\s+(?:on|of|in) (?:this|my|the) (?:laptop|pc|computer)$/i, '').trim()
  const q = encodeURIComponent
  const daily = routine(t)
  if (daily) return daily
  if (/^(?:delete|remove|stop|clear|cancel) (?:all )?(?:my |the )?routines$/i.test(t)) return { type: 'routines', clear: true }
  if (!t && /breezy/i.test(input)) return { type: 'say', say: "Yes, I'm here." }
  let m
  const units = { second: 1000, minute: 60000, hour: 3600000 }
  if ((m = t.match(/^(?:set (?:a )?)?timer (?:for )?(\d+) (second|minute|hour)s?$/i))) {
    return { type: 'timer', ms: m[1] * units[m[2].toLowerCase()], about: `Your ${m[1]} ${m[2]} timer is done.` }
  }
  if ((m = t.match(/^remind me in (\d+) (second|minute|hour)s? (?:to |about )?(.+)$/i))) {
    return { type: 'timer', ms: m[1] * units[m[2].toLowerCase()], about: `Reminder: ${m[3]}` }
  }
  if ((m = t.match(/^(?:find|search for|where is|where's) (?:my |the |a )?(?:file (?:(?:called|nam+ed) )?)?(.+?) file$/i)) ||
      (m = t.match(/^find (?:my |the |a )?file (?:(?:called|nam+ed) )?(.+)$/i))) return { type: 'files', words: m[1] }
  const pc = (action, extra) => ({ type: 'pc', action, ...extra })
  const fix = action => ({ type: 'fix', action })
  if (/^(?:fix|check up on|diagnose|speed up) (?:my |the )?(?:laptop|pc|computer)$|^why is (?:my |the )?(?:laptop|pc|computer) (?:so )?slow$|^(?:my )?(?:laptop|pc|computer) is (?:so )?slow$/i.test(t)) return fix('diagnose')
  if (/^(?:clean|clear|delete)(?: up| out)?(?: my| the)? (?:temp(?:orary)? files|junk(?: files)?)$/i.test(t)) return fix('temp')
  if (/^empty (?:my |the )?(?:recycle )?bin$/i.test(t)) return fix('bin')
  if (/^fix (?:my |the )?(?:internet|wi-?fi|network|connection)$|^(?:i have )?no internet$/i.test(t)) return fix('internet')
  if ((m = t.match(/^(?:open )?(?:the )?(startup|storage|network|sound|update|bluetooth)(?: apps| settings)?$/i)) && /^open|apps|settings/i.test(t)) return { type: 'fix', action: 'page', page: m[1].toLowerCase() }
  if (/^(?:fix (?:my |the )?sound|(?:i have )?no sound)$/i.test(t)) return fix('sound')
  if (/^fix (?:my |the )?bluetooth$|^bluetooth (?:is not|isn'?t) working$/i.test(t)) return fix('bluetooth')
  if (/^(?:fix|check) (?:what'?s|what is) wrong(?: with (?:my |the )?(?:laptop|pc|computer))?$|^what'?s wrong with (?:my |the )?(?:laptop|pc|computer)$/i.test(t)) return fix('diagnose')
  if (/\b(volume|sound)\b.*\b(on|of) (my|the) (mobile|phone)$/i.test(t)) return { type: 'say', say: "I can't control your phone from here yet. Say it to me on the phone." }
  if (/^(?:(?:turn|make|keep|put|set) )?(?:(?:the|my) )?(?:volume|sound) (?:a (?:bit|little) )?(?:down|low|lower|quieter|softer)$|^(?:lower|reduce|decrease|turn down) (?:(?:the|my) )?(?:volume|sound)$/i.test(t)) return pc('quieter')
  if (/^(?:(?:turn|make|keep|put|set) )?(?:(?:the|my) )?(?:volume|sound) (?:a (?:bit|little) )?(?:up|high|higher|louder)$|^(?:raise|increase|turn up) (?:(?:the|my) )?(?:volume|sound)$/i.test(t)) return pc('louder')
  if (/^(volume up|louder|turn (it|the volume|volume) up|turn up (the )?volume|increase (the )?volume)$/i.test(t)) return pc('louder')
  if (/^(volume down|quieter|turn (it|the volume|volume) down|turn down (the )?volume|(lower|decrease) (the )?volume)$/i.test(t)) return pc('quieter')
  if (/^(un)?mute( it| the (volume|sound))?$/i.test(t)) return pc('mute')
  if (/^(pause|resume|play|stop)( the| my)?( music| video| song)?$/i.test(t)) return pc('pause')
  if (/^(next|skip)( song| track| video)?$/i.test(t)) return pc('next')
  if (/^previous( song| track| video)?$/i.test(t)) return pc('previous')
  if ((m = t.match(/^(?:set )?(?:the )?brightness (?:to )?(\d{1,3}) ?%?$/i))) return pc('brightness', { level: Number(m[1]) })
  if (/^(take (a )?)?screenshot$/i.test(t)) return pc('screenshot')
  if (/^lock( (my|the))?( (laptop|pc|computer|screen))?$/i.test(t)) return pc('lock')
  if (/^(shut ?down|turn off|restart|reboot)( (my|the))?( (laptop|pc|computer))?$/i.test(t)) return pc(/^re/i.test(t) ? 'restart' : 'shutdown')
  if (/^cancel( the)? (shut ?down|restart)$/i.test(t)) return pc('cancel')
  if ((m = t.match(/^(?:close|quit|exit) (?:the )?(.+?)(?: app)?$/i))) return pc('close', { name: m[1] })
  if ((m = t.match(/^open (?:my |the )?(desktop|downloads|documents|pictures|music|videos)(?: folder)?$/i))) return pc('folder', { folder: m[1].toLowerCase() })
  if ((m = t.match(/^(?:organi[sz]e|tidy(?: up)?|clean up|sort(?: out)?)(?: my| the)? ?(desktop|downloads|documents|files)?(?: folder| files)?$/i))) {
    const where = (m[1] || '').toLowerCase()
    return { type: 'organise', folder: !where || where === 'files' ? 'downloads' : where }
  }
  if (/^undo( that| it)?$/i.test(t)) return { type: 'undo' }
  if ((m = t.match(/^(?:delete|remove|trash|bin)\b ?(.*)$/i))) return { type: 'trash', words: m[1] }
  if (/^(how'?s|how is) my (laptop|pc|computer)( doing)?$|^(laptop|system) status$/i.test(t)) return { type: 'health' }
  if (/^(good morning|brief me|what'?s (on )?my day)( breezy)?$/i.test(t)) return { type: 'briefing' }
  if (/^(?:what'?s|what is) (?:happening|going on)(?: in the world| today)?$|^(?:what'?s the |world |today'?s )?news$|^brief me on the world$/i.test(t)) return { type: 'news' }
  if (/^(?:what are |show |list )?(?:my )?routines$/i.test(t)) return { type: 'routines' }
  if (/^(?:check|scan|look through) (?:all )?(?:my )?files\b|^(?:find|any) (?:junk|useless files)\b|^what (?:can|should) i delete$/i.test(t)) return { type: 'checkup' }
  if (/^what do you remember( about me)?$/i.test(t)) return { type: 'recall' }
  if ((m = t.match(/^remember (?:that )?(.+)$/i))) return { type: 'remember', note: m[1] }
  if ((m = t.match(/^forget (?:about |that )?(.+)$/i))) return { type: 'forget', words: m[1] }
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

// "volume down at 10 pm every day". Only harmless things can repeat.
function routine (t) {
  const every = t.match(/\b(every ?day|daily|every night|every morning|every evening)\b/i)
  const at = t.match(/\bat (\d{1,2})(?:[:.](\d{2}))? ?(am|pm|a\.m|p\.m)?(?![a-z0-9])/i)
  if (!every || !at) return null
  let hour = Number(at[1])
  const minute = Number(at[2] || 0)
  let half = (at[3] || '').toLowerCase().replace(/\./g, '')
  if (!half && /morning/i.test(every[1])) half = 'am'
  if (!half && /night|evening/i.test(every[1])) half = 'pm'
  const no = say => ({ type: 'say', say })
  if (hour > 23 || minute > 59 || (half && (hour < 1 || hour > 12))) return no("That time doesn't look right.")
  if (!half && hour >= 1 && hour <= 12) return no('AM or PM? Say it again with that.')
  if (half) hour = hour % 12 + (half === 'pm' ? 12 : 0)
  const words = t.replace(at[0], ' ').replace(every[0], ' ').replace(/\s+/g, ' ').replace(/^[ ,]+|[ ,]+$/g, '')
  if (!repeatable(parse(words))) return no('Daily routines can change volume or brightness, pause music, lock, open something or tell you the news.')
  return { type: 'routine', hour, minute, words }
}

const repeatable = c => ['app', 'url', 'news', 'briefing'].includes(c.type) || (c.type === 'pc' && ['louder', 'quieter', 'mute', 'pause', 'brightness', 'lock'].includes(c.action))

/** Picks the Start menu shortcut that matches a spoken name, if exactly one is clearly it. */
function pickShortcut (name, shortcuts) {
  const allowed = shortcuts.filter(s => !offLimits.test(s.name))
  const exact = allowed.find(s => s.name.toLowerCase() === name)
  if (exact) return exact
  const near = allowed.filter(s => s.name.toLowerCase().split(/\s+/).join(' ').includes(name))
  return near.sort((a, b) => a.name.length - b.name.length)[0] || null
}

module.exports = { parse, pickShortcut, repeatable }

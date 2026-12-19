// NODE_PATH=.../node_modules node design/checks/layout.cjs [home month more ...]
// Uses Playwright Chromium. Set CHROMIUM_EXECUTABLE_PATH to select a browser.
const { chromium } = require('playwright')
const { existsSync } = require('node:fs')
const { homedir } = require('node:os')
const path = require('node:path')
const { pathToFileURL } = require('node:url')

const artifact = pathToFileURL(path.resolve(__dirname, '../FinBuddy.html')).href
const cached = path.join(homedir(), 'Library/Caches/ms-playwright/chromium_headless_shell-1259/chrome-headless-shell-mac-arm64/chrome-headless-shell')
const executablePath = process.env.CHROMIUM_EXECUTABLE_PATH || (existsSync(cached) ? cached : undefined)
const requested = [...new Set(process.argv.slice(2).flatMap(arg => arg.split(',')).filter(Boolean))]
const variants = [[360, 740, 'light'], [402, 874, 'light'], [402, 874, 'dark'], [320, 640, 'light']]
const failures = []
const actions = new Map()
const counts = { screens: 0, layouts: 0, controls: 0, keyboardDismissals: 0, reducedMotion: 0 }

// Text can escape a nested card even when the screen's scrollWidth looks fine.
function inspect({ key, theme }) {
  mode = theme
  jump(key, true)
  const dialog = layer.querySelector('.sheet')
  const root = dialog || scene.lastElementChild
  const issues = []
  const clean = str => (str || '').replace(/\s+/g, ' ').trim().slice(0, 90)
  const label = el => clean(el.innerText || el.getAttribute('aria-label') || el.className)
  const title = root.querySelector(dialog ? 'h2' : 'h1, .homebar .brand, .camera header b')
  if (!title || !clean(title.innerText) || !title.clientHeight) issues.push('Missing title')
  if (!clean(root.innerText.replace(title?.innerText || '', ''))) issues.push('Missing content')
  if (phone.classList.contains('dark') !== (theme === 'dark')) issues.push('Unexpected theme')

  const clipped = new Set()
  const targets = []
  for (const panel of dialog ? [dialog] : [root, dock]) {
    panel.querySelectorAll('details').forEach(item => { item.open = true })
    for (const el of panel.querySelectorAll('[data-go]')) {
      targets.push({ target: el.dataset.go, text: label(el) })
    }
    if (panel.scrollWidth > panel.clientWidth + 1) {
      issues.push((panel.id || panel.className) + ' overflows by ' + (panel.scrollWidth - panel.clientWidth) + 'px')
    }
    const walker = document.createTreeWalker(panel, NodeFilter.SHOW_TEXT)
    const range = document.createRange()
    for (let node = walker.nextNode(); node; node = walker.nextNode()) {
      const text = clean(node.textContent)
      if (!text || node.parentElement.closest('svg, select')) continue
      range.selectNodeContents(node)
      let left = 0, right = innerWidth
      for (let el = node.parentElement; el && el !== phone; el = el.parentElement) {
        if (getComputedStyle(el).overflowX === 'visible') continue
        const bounds = el.getBoundingClientRect()
        left = Math.max(left, bounds.left)
        right = Math.min(right, bounds.right)
      }
      if ([...range.getClientRects()].some(r => r.left < left - 1 || r.right > right + 1)) clipped.add(text)
    }
  }
  if (clipped.size) issues.push('Clipped text: ' + [...clipped].join(' | '))
  return { issues, targets }
}

async function checkKeyboard(page, variant) {
  await page.emulateMedia({ reducedMotion: 'reduce' })
  await page.evaluate(() => jump('home', true))
  await page.locator('#scene [data-go="month"]').press('Enter', { timeout: 2000 })
  const opened = await page.evaluate(() => ({
    focused: !!document.activeElement.closest('.sheet') && scene.inert && dock.inert,
    calm: reduced() && !phone.getAnimations({ subtree: true }).length
  }))
  await page.keyboard.press('Escape')
  const closed = await page.evaluate(() => ({
    dismissed: document.activeElement.dataset?.go === 'month' && current === 'home' && !layer.children.length && !scene.inert && !dock.inert,
    calm: reduced() && !phone.getAnimations({ subtree: true }).length
  }))
  if (opened.focused && closed.dismissed) counts.keyboardDismissals++
  else failures.push({ variant, key: 'month', error: 'Enter / Escape dialog check failed', opened, closed })
  if (opened.calm && closed.calm) counts.reducedMotion++
  else failures.push({ variant, key: 'month', error: 'Motion detected despite reduced motion', opened, closed })
}

async function run() {
  const browser = await chromium.launch({ executablePath })
  try {
    for (const [width, height, theme] of variants) {
      const variant = width + 'x' + height + '-' + theme
      let active = 'startup'
      const page = await browser.newPage({ viewport: { width, height }, offline: true, serviceWorkers: 'block' })
      page.on('pageerror', err => failures.push({ variant, key: active, error: err.message }))
      await page.route(/^https?:/, route => {
        failures.push({ variant, key: active, error: 'External request blocked' })
        return route.abort()
      })
      await page.goto(artifact)
      await page.evaluate(() => document.fonts.ready)
      const { all, hasExpenses } = await page.evaluate(() => ({ all: keys, hasExpenses: typeof handleExpense === 'function' }))
      const selected = requested.length ? requested : all
      counts.screens = selected.length
      for (const key of selected) {
        active = key
        counts.layouts++
        try {
          if (!all.includes(key)) throw Error('Unknown screen')
          const { issues, targets } = await page.evaluate(inspect, { key, theme })
          for (const error of issues) failures.push({ variant, key, error })
          counts.controls += targets.length
          for (const { target, text } of targets) {
            if (all.includes(target)) continue
            if (!target.trim() || target !== target.trim() || target === 'toast:' ||
                (target.startsWith('mode:') && !/^mode:(light|dark|system)$/.test(target))) {
              failures.push({ variant, key, target, text, error: 'Malformed data-go' })
            }
            else if (!actions.has(target)) actions.set(target, { key, text })
          }
        } catch (err) {
          failures.push({ variant, key, error: err.message.split('\n')[0] })
        }
      }
      active = 'keyboard'
      try {
        await checkKeyboard(page, variant)
      } catch (err) {
        failures.push({ variant, key: active, error: err.message.split('\n')[0] })
      }
      // Try non-routing actions once, after all layout checks. Isolate simulated edits
      // by reloading the local artifact. A typo falls through to the missing-view error.
      if (width === variants.at(-1)[0] && height === variants.at(-1)[1]) {
        for (const [target, { key, text }] of actions) {
          if (['restart', 'prev', 'next', 'back', 'analytics', 'hide'].includes(target)) continue
          if (/^toast:.+|^mode:(light|dark|system)$/.test(target)) continue
          if (requested.length && !hasExpenses && /^(bill|entry):/.test(target)) continue
          active = key
          try {
            await page.reload()
            await page.evaluate(({ key, target }) => { jump(key, true); go(target) }, { key, target })
          } catch (err) {
            failures.push({ key, target, text, error: err.message.split('\n')[0] })
          }
        }
      }
      await page.close()
    }
  } finally {
    await browser.close()
  }
}

run().catch(err => failures.push({ error: err.message })).finally(() => {
  const nonKeyActions = [...new Set([...actions.keys()].map(key => key.startsWith('toast:') ? 'toast:*' : key))].sort()
  console.log(JSON.stringify({ counts, nonKeyActions, failures }, null, 2))
  if (failures.length) process.exitCode = 1
})

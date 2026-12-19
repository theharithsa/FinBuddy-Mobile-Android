// Build the offline review file from design frames. No SDKs, services or network calls.
const fs = require('node:fs')
process.chdir(__dirname+'/..')
const read = name => fs.readFileSync(name, 'utf8')
const embed = name => fs.readFileSync('assets/'+name).toString('base64')
const frames = ['landscape','main','expenses','planning','secondary','review'].map(name=>fs.existsSync('source/'+name+'.js') ? read('source/'+name+'.js') : '').join('\n')
const out = `<!DOCTYPE html><html lang="en"><head><meta charset="UTF-8"><meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover"><title>FinBuddy • Android design review</title><style>
@font-face{font-family:Buddy;src:url(data:font/woff2;base64,${embed('google-sans-latin-wght-normal.woff2')}) format('woff2');font-weight:100 1000}
.mark{mask:url(data:image/png;base64,${embed('buddy-mark-v2.png')}) center/contain no-repeat;background:var(--accent)}
${read('source/style.css')}</style></head>
<body><main id="review"><aside id="guide"></aside><div id="frame"><div id="phone"><div id="system"></div><div id="scene"></div><div id="dock"></div><div id="gesture"></div><div id="layer"></div><div id="toast" role="status"></div><div id="tap"></div></div></div></main>
<script>'use strict';
const glyphs=${read('assets/glyphs.json')};
const google='data:image/png;base64,${embed('google-g.png')}';
${frames}
</script><!--${['google-sans.txt','material-symbols.txt','FinBuddy-LICENSE.txt'].map(f=>read('assets/'+f).replace(/--/g,'- -')).join('\n')}--></body></html>`
fs.writeFileSync('FinBuddy.html',out)

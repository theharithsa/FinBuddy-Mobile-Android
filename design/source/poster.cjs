const {chromium}=require('playwright')
const {pathToFileURL}=require('node:url'),path=require('node:path'),fs=require('node:fs')
const cached=path.join(require('node:os').homedir(),'Library/Caches/ms-playwright/chromium_headless_shell-1259/chrome-headless-shell-mac-arm64/chrome-headless-shell')
const executablePath=process.env.CHROMIUM_EXECUTABLE_PATH||(fs.existsSync(cached)?cached:undefined)
;(async()=>{
 const b=await chromium.launch({executablePath})
 try{
 const p=await b.newPage({viewport:{width:1430,height:1020},deviceScaleFactor:1.5,offline:true})
 await p.goto(pathToFileURL(path.resolve(__dirname,'../FinBuddy.html')).href+'?movie=1')
 await p.evaluate(async()=>{
  await document.fonts.ready
  const views=['add','home','vision'].map(k=>{
   jump(k,true)
   const copy=phone.cloneNode(true);copy.inert=true
   copy.style.cssText='position:relative;transform-origin:center;transform:scale('+(k==='home'?1:.915)+')'
   return copy
  })
  document.activeElement.blur()
  $('#review').replaceChildren(...views)
  $('#review').style.gap='29px'
  document.body.style.background='radial-gradient(ellipse at 21% 6%,#fff5eb,transparent 52%),linear-gradient(145deg,#f4f0ff,#d2caf4)'
 })
 await p.screenshot({path:path.resolve(__dirname,'../Preview.png')})
 }finally{await b.close()}
})()

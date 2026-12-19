// Deterministically scrub the same Web Animations used by the interactive review.
const {chromium}=require('playwright')
const fs=require('node:fs'),path=require('node:path'),{pathToFileURL}=require('node:url'),{spawn}=require('node:child_process'),{once}=require('node:events')
const {strict:assert}=require('node:assert')
const dry=process.argv.includes('--check')
const file=path.resolve(__dirname,'../FinBuddy.html')
const out=path.resolve(process.argv[2]||'FinBuddy-Android.mp4')
const fps=60
const steps=[
 [0,'welcome'],[2.3,'home'],[5.4,'add'],[7.8,'scan'],[10.5,'review'],[13.6,'saveExpense'],
 [16.5,'bills'],[18.9,'bill:0'],[21.8,'recordBill'],[24.2,'home'],[26.4,'calculation'],[29.2,'back'],
 [30.1,'expenses'],[32.9,'overview'],[35.8,'budgets'],[38.6,'savings'],[41.7,'vision'],
 [45.3,'rd'],[47.9,'draft:9500'],[50.4,'updateForecast'],[53.6,'more'],[56.2,'profiles'],[58.6,'members'],
 [60.9,'permissions'],[63.5,'more'],[64.9,'settings'],[67.1,'mode:dark'],[69.4,'home'],[73,null]
]
const cached=path.join(require('node:os').homedir(),'Library/Caches/ms-playwright/chromium_headless_shell-1259/chrome-headless-shell-mac-arm64/chrome-headless-shell')
const executablePath=process.env.CHROMIUM_EXECUTABLE_PATH||(fs.existsSync(cached)?cached:undefined)
async function play(){
 const b=await chromium.launch({executablePath})
 let encoder,done,frames=0,captures=0,errors=[]
 try{
 const p=await b.newPage({viewport:{width:480,height:960},deviceScaleFactor:2,offline:true})
 p.on('pageerror',e=>errors.push(e.message))
 await p.goto(pathToFileURL(file).href+'?movie=1#welcome')
 await p.evaluate(()=>document.fonts.ready)
 const c=await p.context().newCDPSession(p)
 if(!dry){
 encoder=spawn(process.env.FFMPEG||require('@ffmpeg-installer/ffmpeg').path,['-nostdin','-hide_banner','-loglevel','error','-y','-f','image2pipe','-framerate',String(fps),'-vcodec','mjpeg','-i','pipe:0','-an','-vf','scale=in_range=full:out_range=tv:in_color_matrix=bt601:out_color_matrix=bt709,format=yuv420p','-c:v','libx264','-preset','veryfast','-crf','15','-threads','6','-g','120','-colorspace','bt709','-color_primaries','bt709','-color_trc','bt709','-movflags','+faststart','-metadata','title=FinBuddy • Android design walkthrough',out],{stdio:['pipe','ignore','inherit']})
 done=once(encoder,'close')
 }
 async function paint(count=1){
 const buf=Buffer.from((await c.send('Page.captureScreenshot',{format:'jpeg',quality:98,fromSurface:true,clip:{x:0,y:0,width:480,height:960,scale:2.25}})).data,'base64')
 captures++
 for(let n=0;n<count;n++){if(!encoder.stdin.write(buf))await once(encoder.stdin,'drain');frames++}
 }
 for(let i=0;i<steps.length-1;i++){
 const [start,t]=steps[i],[end,target]=steps[i+1]
 const info=await p.evaluate(({t,i})=>{
  if(i)go(t)
  const result={screen:current,spent:spent(),due:due(),left:left(),projection:forecast(10),theme:mode}
  const list=playing.map(a=>a.effect.getComputedTiming().endTime)
  return {...result,duration:Math.max(0,...list)}
 },{t,i})
 if(t==='saveExpense'){assert.equal(info.left,44310);assert.equal(info.spent,13990)}
 if(t==='recordBill'){assert.equal(info.left,44310);assert.equal(info.due,22500);assert.equal(info.spent,17190)}
 if(t==='vision')assert.equal(info.projection,76622.97)
 if(t==='updateForecast')assert(info.projection>120000)
 const duration=Math.round((end-start)*fps),tapFrames=target?12:0
 const limit=Math.ceil(info.duration*fps/1000)
 if(!dry)for(let f=0;f<limit;f++){
  await p.evaluate(ms=>{for(const a of playing)a.currentTime=ms},1000*f/fps)
  await paint()
 }
 const point=await p.evaluate(target=>{
  for(const a of playing)a.currentTime=a.effect.getComputedTiming().endTime
  playing=[]
  stale?.remove()
  if(layer.firstChild?.inert)layer.replaceChildren()
  document.querySelectorAll('.veil').forEach(el=>el.remove())
  if(!target)return null
  const root=layer.children.length?layer:phone
  const controls=[...root.querySelectorAll('[data-go]')].filter(e=>e.dataset.go===target&&(current!=='welcome'||e.matches('.secondary'))&&(current!=='scan'||e.matches('.shutter'))&&!e.closest('[inert]')&&!e.matches('.scrim')).map(e=>e.getBoundingClientRect())
  const box=phone.getBoundingClientRect()
  const chosen=controls.find(r=>r.top>=box.top&&r.bottom<=box.bottom&&r.width&&r.height)
  if(!chosen)throw Error('Cannot tap '+target+' from '+current)
  const x=chosen.x+chosen.width/2,y=chosen.y+chosen.height/2
  const hit=document.elementFromPoint(x,y)?.closest('[data-go]')?.dataset.go
  if(hit!==target)throw Error('Expected '+target+', found '+hit+' in '+current)
  Object.assign($('#tap').style,{left:(x-box.left-19.5)+'px',top:(y-box.top-19.5)+'px'})
  return [Math.round(x),Math.round(y)]
 },target)
 assert(duration>limit+tapFrames)
 if(!dry){
  await paint(duration-limit-tapFrames)
  for(let f=0;f<tapFrames;f++){
   await p.evaluate(x=>{const dot=$('#tap');dot.style.opacity=String(Math.sin(Math.PI*x)**.75);dot.style.transform='scale('+(.53+.75*x)+')'},(f+1)/tapFrames)
   await paint()
  }
  await p.evaluate(()=>$('#tap').style.opacity='0')
 }
 console.log(start,t,info.screen,info.left,info.projection,point,frames)
 }
 assert.deepEqual(errors,[])
 if(!dry){
 encoder.stdin.end();const [code]=await done;assert.equal(code,0)
 assert.equal(frames,steps.at(-1)[0]*fps)
 console.log({frames,captures,bytes:fs.statSync(out).size})
 }
 }finally{if(encoder&&!encoder.stdin.writableEnded)encoder.stdin.end();await b.close()}
}
play().catch(e=>{console.error(e);process.exitCode=1})

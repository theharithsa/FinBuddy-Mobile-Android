// Navigation for the design board. The money records live only in this tab.
const groups={
 'Monthly check-in':{home:'Home',calculation:'Left after bills',month:'Month picker',november:'Previous month',income:'Income',newIncome:'Record income',editIncome:'Edit income'},
 'Expenses':{add:'Add an expense',scan:'Scan a sample bill',review:'Check a scan',details:'More details',addMethod:'New payment app',uncertain:'Uncertain amount',expenses:'Expense ledger',filters:'Filters',entry:'Expense details',editExpense:'Edit expense',receipt:'Receipt',deleteExpense:'Remove expense',templateExpense:'Use a template'},
 'Bills & EMIs':{bills:'Upcoming bills',bill:'Record payment',link:'Link an expense',paidBills:'Paid bills',schedules:'Schedules',newBill:'Add bill',editBill:'Edit bill'},
 'Monthly review':{overview:'Overview',budgets:'Budgets',budget:'Category budget',newBudget:'Set a limit',templates:'Recurring',newTemplate:'New template'},
 'Savings & FinVision':{savings:'Savings',holding:'Update value',newHolding:'Add holding',vision:'FinVision',projection:'Monthly projection',goal:'Goal details',newGoal:'New goal',rd:'Recurring deposit',sip:'Monthly SIP',transfer:'Existing plan',pilot:'Planning unavailable'},
 'Your workspace':{more:'More',categories:'Categories',people:'People',newLabel:'New label',community:'Community',profiles:'Profiles',newProfile:'New profile',members:'Members',invite:'Invite',inbox:'Invitations',permissions:'Permissions',archived:'Archived profiles',readonly:'View only'},
 'Preferences & help':{settings:'Settings',privacy:'Privacy',developer:'Developer Options',newToken:'New token',revoke:'Revoke token',help:'Help center',coming:'Coming soon'},
 'Sign-in':{welcome:'Welcome',email:'Sign in',register:'Create account',reset:'Reset password',magic:'Email link',confirm:'Confirm email'},
 'Other states':{empty:'Empty month',loading:'Opening',offline:'Retry',denied:'Access changed'}
}
const names=Object.assign({},...Object.values(groups)),keys=Object.keys(names)
const textGuide=[
 ['Your month in one look.','Check what’s left after bills. Tap a number to see where it came from, or use the eye to hide amounts.'],
 ['From receipt to record.','Try the purple plus, scan the sample bill and check the details before saving. Home and Expenses update together.'],
 ['Count each bill once.','Record a payment you’ve made or link an expense. Watch the amount move from due to spent.'],
 ['Follow the spending.','Compare the same days in each month, check a category limit and reuse a regular expense.'],
 ['See a goal take shape.','Follow the family’s emergency fund and try a different monthly deposit. Recorded balances stay separate from estimates.'],
 ['A place for each profile.','Switch between personal, household and business records. Preview invitations and access for each tool.'],
 ['Make it yours.','Try the dark theme, review optional analytics and see where to manage API access.'],
 ['A simple way in.','Preview the entry options or open a fictional household without an account.'],
 ['When plans change.','Check first use, loading and recovery screens. The preview keeps all data local.']
]
const qs=new URLSearchParams(location.search),movie=qs.has('movie'),phoneOnly=qs.has('phone')
const reduced=()=>!movie&&matchMedia('(prefers-reduced-motion:reduce)').matches
const $guide=$('#guide')
let current='',under='',historyStack=[],focusBefore=null,timer,playing=[],directMode=false,stale
const animate=(el,frames,ms=390,delay=0,easing='cubic-bezier(.2,.82,.24,1)')=>{
 if(!el||reduced()||directMode)return
 const a=el.animate(frames,{duration:ms,easing,delay,fill:'both'})
 if(movie){a.pause();a.currentTime=0;playing.push(a)}
 return a
}
function notice(msg){
 clearTimeout(timer)
 const el=$('#toast')
 el.innerHTML=icon('Check',18);el.append(document.createTextNode(msg))
 animate(el,[{opacity:0,translate:'0 12px'},{opacity:1,offset:.11,translate:'0 0'},{opacity:1,offset:.84},{opacity:0}],1760,0,'linear')
 if(!movie)timer=setTimeout(()=>el.replaceChildren(),1765)
}
function size(){
 const small=!movie&&(innerWidth<760||phoneOnly)
 document.body.classList.toggle('standalone',small)
 document.body.classList.toggle('movie',movie)
 const scale=movie?1:Math.min(1.07,(innerHeight-64)/874,(innerWidth-430)/402)
 phone.style.transform='scale('+scale+')'
 $('#frame').style.width=(402*scale)+'px';$('#frame').style.height=(874*scale)+'px'
}
function guide(k){
 if(movie||phoneOnly)return
 const groupIdx=Object.values(groups).findIndex(g=>k in g)
 const [title,desc]=textGuide[Math.max(groupIdx,0)]
 const prev=$guide.querySelector('select')===document.activeElement
 $guide.innerHTML=brand()+`<div class="eyebrow">ANDROID DESIGN REVIEW</div><h1>${title}</h1><p>${desc}</p><label for="choices">Jump to a screen</label><select id="choices">${Object.entries(groups).map(([g,items])=>`<optgroup label="${g}">${Object.entries(items).map(([id,label])=>`<option value="${id}" ${id===k?'selected':''}>${label}</option>`).join('')}</optgroup>`).join('')}</select><div class="line"><button class="mini" aria-label="Previous screen" data-go="prev">${icon('ArrowLeft')}</button><span class="muted">${keys.indexOf(k)+1} of ${keys.length}</span><button class="mini" data-go="next" aria-label="Next screen">${icon('ArrowRight')}</button></div><small class="muted">Fictional data · Changes reset on reload.<br>Sign-in, scanning and sharing are simulated.</small><button id="reset" class="link" data-go="restart">${icon('RefreshCw',18)} Reset preview</button>`
 $('#choices').onchange=e=>jump(e.target.value)
 if(prev)$('#choices').focus()
}
function nav(k){
 const noNav=['readonly','welcome','email','register','reset','magic','confirm','loading','scan','denied']
 if(noNav.includes(k))return ''
 const selected=k==='home'||['income','november','empty','editIncome','newIncome'].includes(k)?'home':(['expenses','entry','receipt','editExpense','offline'].includes(k)?'expenses':(['savings','holding','newHolding','vision','projection','goal','newGoal','rd','sip','transfer','pilot'].includes(k)?'savings':'more'))
 return [['home','House','Home'],['expenses','ReceiptText','Expenses'],['add','Plus','Add expense'],['savings','Landmark','Savings'],['more','LayoutDashboard','More']].map(([id,n,label])=>id==='add'?`<button data-go="add" aria-label="Add expense" class="addfab">${icon('Plus',31)}</button>`:`<button data-go="${id}" class="nav ${selected===id?'active':''}" ${selected===id?'aria-current="page"':''}><span>${icon(n,23)}</span>${label}</button>`).join('')
}
function frame(k){
 const content=base(k)||(typeof expenses==='function'&&expenses(k))||(typeof planning==='function'&&planning(k))||secondary(k)
 if(!content)throw Error('No view for '+k)
 return content
}
const sheetParents={calculation:'home',month:'home',add:'home',templateExpense:'home',filters:'expenses',deleteExpense:'entry',bill:'bills',link:'bills',review:'home',details:'home',addMethod:'home',uncertain:'home'}
function show(k,{back=false,instant=false}={}){
 directMode=instant;const old=current;current=k
 phone.classList.toggle('dark',dark())
 $('#toast').replaceChildren()
 const content=frame(k),isSheet=content.includes('class="scrim"')
 const wasOpen=!!layer.children.length&&!layer.firstChild.inert
 if(isSheet&&!wasOpen)focusBefore=document.activeElement
 const mainKey=isSheet?(sheetParents[k]&&(!under||['scan','welcome'].includes(under))?sheetParents[k]:under||'home'):k
 const oldScene=scene.lastElementChild
 if(!isSheet||under!==mainKey||!oldScene){
  const next=document.createElement('div');next.className='screen';next.innerHTML=isSheet?frame(mainKey):content
  const scroll=mainKey===under&&oldScene?oldScene.scrollTop:0
  if(stale)stale.remove()
  scene.append(next);next.scrollTop=scroll
  if(oldScene){
   stale=oldScene;oldScene.inert=true
   if(!instant&&!reduced()&&under!==mainKey&&!wasOpen){
    const direction=back?-1:1
    const a=animate(oldScene,[{opacity:1},{opacity:0,transform:'translateX('+(-28*direction)+'px)'}],300)
    animate(next,[{opacity:0,transform:'translateX('+(42*direction)+'px)'},{opacity:1,transform:'none'}],370)
    if(!movie&&a)a.onfinish=()=>oldScene.remove()
   }else oldScene.remove()
  }
  dock.innerHTML=nav(mainKey);under=mainKey
  if(old!==mainKey&&!wasOpen){
   animate(dock.querySelector('.active span'),[{transform:'scale(.7)'},{transform:'scale(1.06)',offset:.7},{transform:'scale(1)'}],360)
   animate(next.querySelector('.sunrise'),[{transform:'translateY(20px)',opacity:.2},{transform:'translateY(0)',opacity:1}],680)
   animate(next.querySelector('.birds'),[{transform:'translate(-16px,8px)'},{transform:'translate(0,0)'}],750)
   next.querySelectorAll('.fill,.bar').forEach((e,i)=>animate(e,[{scale:e.matches('.bar')?'1 0':'0 1'},{scale:'1 1'}],460,Math.min(i*18,200)))
   animate(next.querySelector('.donut'),[{rotate:'-48deg',scale:'.75',opacity:0},{rotate:'0deg',scale:'1',opacity:1}],580)
   animate(next.querySelector('.beam'),[{top:'9%'},{top:'90%'}],1520,300,'ease-in-out')
   animate(next.querySelector('.stroke'),[{strokeDashoffset:1},{strokeDashoffset:0}],720)
  }
 }
 if(isSheet){
  layer.innerHTML=content
  animate(layer.firstChild,[{opacity:wasOpen?1:0},{opacity:1}],250)
  animate(layer.lastChild,[{transform:wasOpen?'translateY(42px)':'translateY(100%)',opacity:wasOpen?0:1},{transform:'translateY(0)',opacity:1}],wasOpen?315:420)
  layer.querySelector('button')?.focus({preventScroll:true})
 }else if(wasOpen){
  const els=[...layer.children]
  const a=animate(els[1],[{transform:'translateY(0)'},{transform:'translateY(102%)'}],280,0,'cubic-bezier(.5,0,.8,.5)')
  animate(els[0],[{opacity:1},{opacity:0}],280)
  els.forEach(e=>e.inert=true)
  if(!a)layer.replaceChildren()
  else if(!movie)a.onfinish=()=>els.forEach(e=>e.remove())
 }
 dock.inert=scene.inert=isSheet
 if(wasOpen&&!isSheet&&focusBefore?.dataset?.go){
  const restored=Array.from(phone.querySelectorAll('.screen:last-child [data-go],#dock [data-go]')).find(el=>el.dataset.go===focusBefore.dataset.go)
  if(restored)restored.focus({preventScroll:true})
 }
 if(!isSheet&&wasOpen&&mainKey==='home'&&old==='review')animate($('.screen:last-child .balance'),[{transform:'translateY(5px)',opacity:.5},{transform:'none',opacity:1}],400,110)
 guide(k);directMode=false
}
function jump(k,instant=false){
 historyStack=[];under='';hidden=false;amount=''
 if(k==='bill'&&paidIds.has(selectedBill))selectedBill=Math.max(0,bills.findIndex((_,i)=>!paidIds.has(i)))
 if(k in sheetParents)historyStack.push(sheetParents[k])
 show(k,{instant})
}
function go(t){
 if(!t)return
 const [action,v]=t.split(':')
 if(t==='restart')return location.reload()
 if(t==='prev'||t==='next')return jump(keys[(keys.indexOf(current)+keys.length+(t==='prev'?-1:1))%keys.length])
 if(t==='back'){if(current==='home'&&!historyStack.length)return;return show(historyStack.pop()||'home',{back:true})}
 if(t==='hide'){hidden=!hidden;return show(current,{instant:true})}
 if(action==='toast')return notice(t.slice(6))
 if(action==='mode'){
  const veil=phone.cloneNode(true)
  mode=v;show(current,{instant:true})
  if(!reduced()){
   veil.removeAttribute('id');veil.setAttribute('aria-hidden','true')
   veil.className='veil '+(veil.classList.contains('dark')?'dark':'')
   veil.inert=true;veil.style.transform='none'
   phone.parentElement.append(veil)
   const fade=animate(veil,[{opacity:1},{opacity:0}],420)
   if(!movie)fade.onfinish=()=>veil.remove()
  }
  return
 }
 if(t==='analytics'){analytics=!analytics;return show(current,{instant:true})}
 if(typeof handleExpense==='function'&&handleExpense(t,action,v))return
 if(typeof handlePlan==='function'&&handlePlan(t,action,v))return
 if(['home','expenses','savings','more','welcome'].includes(t))historyStack=[]
 else if(current&&current!==t)historyStack.push(current)
 show(t)
}
document.addEventListener('click',e=>{const b=e.target.closest('[data-go]');if(b)go(b.dataset.go)})
document.addEventListener('keydown',e=>{
 if(e.key==='Escape')go('back')
 if(e.key==='Tab'&&layer.querySelector('.sheet')){
 const all=layer.querySelectorAll('button,[tabindex="0"],input,select')
 if(e.shiftKey&&document.activeElement===all[0]){e.preventDefault();all[all.length-1]?.focus()}
 else if(!e.shiftKey&&document.activeElement===all[all.length-1]){e.preventDefault();all[0]?.focus()}
 }
})
addEventListener('resize',size)
$('#system').innerHTML='<span>9:41</span><svg width="61" height="16" viewBox="0 0 61 16" fill="currentColor" aria-hidden="true"><path d="M0 5Q8-1 16 5L8 15ZM18 14L31 2V14Z"/><rect x="37" y="2" width="21" height="12" rx="3" fill="none" stroke="currentColor" stroke-width="1.2"/><path d="M60 6h1v4h-1z"/><rect x="39" y="4" width="15" height="8" rx="1.5"/></svg>'
size()
jump(keys.includes(location.hash.slice(1))?location.hash.slice(1):'home',true)

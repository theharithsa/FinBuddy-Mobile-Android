const $=s=>document.querySelector(s)
const phone=$('#phone'),scene=$('#scene'),dock=$('#dock'),layer=$('#layer')
let mode='light',analytics=false,hidden=false,selectedBill=0,edited=0,amount='',editedHolding=0
const dark=()=>mode==='dark'||(mode==='system'&&matchMedia('(prefers-color-scheme:dark)').matches)
const glyph=(n)=>{if(!glyphs[n]) throw Error('Missing icon '+n);return glyphs[n]}
const icon=(n,s=22)=>n?`<svg aria-hidden="true" width="${s}" height="${s}" viewBox="${glyph(n)[1]}" fill="currentColor"><path d="${glyph(n)[0]}"/></svg>`:''
const money=v=>hidden?'₹ ••••':new Intl.NumberFormat('en-IN',{style:'currency',currency:'INR',minimumFractionDigits:Number.isInteger(v)?0:2, maximumFractionDigits:2}).format(v)
const topBtn=(n,target,label)=>`<button class="tap" data-go="${target}" aria-label="${label}">${icon(n,24)}</button>`
const brand=()=>'<div class="brand"><i class="mark"></i>FinBuddy</div>'
const avatar=()=>'<button class="tap" aria-label="Switch profiles" data-go="profiles"><span class="avatar">AR</span></button>'
const row=(n,title,sub='',target='',value='',tone='purple')=>{const el=target?'button':'div';return `<${el} class="wide" ${target?'data-go="'+target+'"':''}>${n?'<span class="tile '+tone+'">'+icon(n,23)+'</span>':''}<span class="grow"><b>${title}</b>${sub?'<small>'+sub+'</small>':''}</span>${value?'<span class="value">'+value+'</span>':''}${target&&!value?'<span class="chev">'+icon('ChevronRight',19)+'</span>':''}</${el}>`}
const group=html=>`<div class="group">${html}</div>`
const section=(title,action='',target='')=>`<div class="between section"><h2>${title}</h2>${action?'<button data-go="'+target+'">'+action+icon('ChevronRight',17)+'</button>':''}</div>`
const btn=(text,target,n='',variant='primary')=>`<button class="cta ${variant}" data-go="${target}">${icon(n)}${text}</button>`
const field=(label,value,n='',target='')=>`<${target?'button data-go="'+target+'"':'div'} class="field">${icon(n)}<span><small>${label}</small><strong>${value}</strong></span></${target?'button':'div'}>`
const tabs=(pairs,sel=0)=>`<div class="tabs">${pairs.map(([label,t],i)=>`<button data-go="${t}" class="${sel===i?'selected':''}" aria-pressed="${sel===i}">${label}</button>`).join('')}</div>`
const card=(html,tone='')=>`<div class="card${tone?' '+tone:''}">${html}</div>`
const note=(text,n='CircleHelp')=>`<div class="note">${icon(n,18)}<span>${text}</span></div>`
const chip=(label,t,sel=false)=>`<button class="pill ${sel?'chosen':''}" data-go="${t}">${label}</button>`
const sw=(label,on,t)=>`<button class="between" style="width:100%;min-height:52px" role="switch" aria-checked="${on}" data-go="${t}">${label}<span class="switch ${on?'on':''}"></span></button>`
const page=(title,body,back='more',action='')=>`<header class="pagebar">${back?topBtn('ArrowLeft','back','Go back'):''}<h1>${title}</h1>${action}</header>${body}`
const stack=html=>`<div class="stack">${html}</div>`
const pair=(l,v)=>`<div class="between"><span class="muted">${l}</span><b>${v}</b></div>`
const sheet=(title,body)=>`<div class="scrim" data-go="back"></div><div role="dialog" aria-modal="true" aria-label="${title}" class="sheet"><div class="handle"></div><header style="margin:0 -10px 13px 0"><h2 style="font-size:24px">${title}</h2>${topBtn('X','back','Close')}</header>${body}</div>`
const records=[
 ['Dining','Chai and breakfast','Food & Dining',240,9,'peach'],
 ['Transport','Fuel and travel','Transportation',3480,7,'blue'],
 ['Wifi','Broadband','Bills & Utilities',750,5,'purple'],
 ['Shopping','Household groceries','Shopping',8270,4,'mint']
]
const bills=[['Bike','Two-wheeler EMI','Monthly',3200,23,'blue'],['Education','School fees','One time',4500,26,'peach'],['House','Rent','Monthly',18000,31,'purple']]
const paidIds=new Set()
const due=()=>bills.reduce((s,b,i)=>s+(paidIds.has(i)?0:b[3]),0)
const spent=(list=records)=>list.reduce((total,r)=>total+r[3],0)
const left=()=>84000-spent()-due()
const expenseRow=(r,i,short=false)=>row(r[0],r[1],short?(r[4]===13?'Today':r[4]+' Dec')+' · '+r[2]:r[2]+(r[6]?' · '+r[6]:''),'entry:'+i,'−'+money(r[3]),r[5])
function home(){
 const m=(n,label,amt,color,t)=>`<button data-go="${t}"><span><i style="color:${color}">${icon(n,17)}</i>${label}</span><b>${money(amt)}</b></button>`
 const next=bills.findIndex((_,i)=>!paidIds.has(i)), b=bills[next]
 return `<header class="homebar">${brand()}<div class="line">${topBtn(hidden?'EyeOff':'Eye','hide','Toggle amounts')}${avatar()}</div></header>
 <div class="hero"><div class="scenery">${valley()}<button class="monthpick" data-go="month">December 2026${icon('ChevronDown',19)}</button><div class="balance">${money(left())}</div><button class="explain" data-go="calculation">Left after bills ${icon('CircleHelp',16)}</button></div>
 <div class="metrics">${m('ArrowDownLeft','Income',84000,'var(--green)','income')+m('ArrowDownRight','Spent',spent(),'var(--red)','expenses')+m('CalendarDays','Bills due',due(),'var(--accent)','bills')}</div></div>
 ${section('Up next','Bills & EMIs','bills')}
 ${b?`<button class="next" data-go="bill:${next}"><span class="date"><b>${b[4]}</b><span>DEC</span></span><span class="grow"><b>${b[1]}</b><small class="muted">Due in ${b[4]-13} days</small></span><b>${money(b[3])}</b>${icon('ChevronRight',18)}</button>`:card('All bills recorded for December','mint')}
 ${section('Recent expenses','See all','expenses')}
 ${group(records.slice(0,3).map((r,i)=>expenseRow(r,i,true)).join(''))}
 ${section('Set aside','Savings','savings')}
 ${card(row('Landmark','Recorded savings','3 holdings','savings',money(225000),'mint')+row('Target','Family emergency fund','View your goal in FinVision','vision'))}
 ${section('This month','Overview','overview')+row('CircleGauge','Category budgets','Check your remaining limits','budgets')+row('Wallet','Income','1 record','income',money(84000),'mint')}`
}
function base(k){
 const form=(title,content,cta,target,desc='')=>page(title,stack(content+(desc?note(desc):'')+btn(cta,target)))
 switch(k){
 case 'home': return home()
 case 'calculation': return sheet('Left after bills',stack(pair('Income received',money(84000))+pair('Expenses logged','−'+money(spent()))+pair('Unpaid bills','−'+money(due()))+'<hr>'+pair('December estimate',money(left()))+note('Based on what you’ve recorded. Savings are tracked separately. When you record a bill payment, it moves from due to spent.')+btn('Got it','back')))
 case 'month':return sheet('Choose a month',group(row('CalendarDays','December 2026','Current month','home',icon('Check'))+row('CalendarDays','November 2026','Previous month','november')+row('CalendarDays','October 2026','No entries','empty')))
 case 'november':return page('November 2026',card(stack('<div class="amount">'+money(71400)+'</div>Left after bills'+pair('Income',money(82000))+pair('Expenses',money(10600))+pair('Due',money(0))),'purple')+section('November expenses')+group(row('Fuel','Fuel','2 Nov','',money(3200),'blue')+row('Shopping','Household groceries','1 Nov','',money(7400),'mint'))+btn('Back to December','home','','secondary'))
 case 'income':return page('Income',stack(card('<div class="small">Received in December</div><div class="amount">'+money(84000)+'</div>','mint')+row('Wallet','Salary','1 Dec 2026','editIncome',money(84000),'mint')+btn('Add income','newIncome','Plus')))
 case 'newIncome':case 'editIncome':return form(k==='newIncome'?'Add income':'Edit income',field('Amount',k==='newIncome'?'₹0':'₹84,000','Wallet')+field('Label','Salary')+field('Received on',k==='newIncome'?'Today, 13 Dec':'1 Dec 2026','CalendarDays'),'Save income','income','Only include money you’ve already received.')
 case 'empty':return page('October 2026','<div class="empty"><span class="tile mint">'+icon('Wallet',36)+'</span><h2>What came in this month?</h2><p class="muted">Record income to see what’s left after expenses and bills.</p>'+btn('Add income','newIncome','Plus')+btn('Back to December','home','','secondary')+'</div>')
 case 'offline':case 'denied':return page('Expenses','<div class="empty"><span class="tile peach">'+icon(k==='denied'?'LockKeyhole':'Wifi',34)+'</span><h2>'+(k==='denied'?'Access has changed':'You’re offline')+'</h2><p class="muted">'+(k==='denied'?'Ask the profile owner for access or switch profiles.':'Your expense hasn’t synced. Keep this draft and try again when you’re connected.')+'</p>'+(k==='denied'?btn('Switch profiles','profiles'):btn('Try again','review')+btn('Keep draft','add','','secondary'))+'</div>')
 case 'loading':return page('FinBuddy','<div class="empty"><i class="mark" style="width:84px;height:84px"></i><h2>Opening your household…</h2></div>')
 case 'welcome':return `<div class="welcome">${brand()}<div class="introart">${valley()}<h1>Your month,<br>in view.</h1></div>${stack(btn('<img src="'+google+'" width="22" alt="">Continue with Google','home','','outlined')+btn('Sign in with email','email','ArrowRight')+btn('Explore sample household','home','','secondary')+'<div class="between"><button class="link" data-go="register">Create account</button><button class="link" data-go="vision">Try a savings goal</button></div>')}<p class="small muted center">Design preview · Uses fictional data</p></div>`
 case 'email':case 'register':case 'reset':case 'magic':{
  const s=['email','register','reset','magic'].indexOf(k)
  return form(['Sign in','Create account','Reset password','Email sign-in'][s],field('Email address','asha@example.com','User')+(s<2?field('Password','••••••••••','LockKeyhole'):'')+(s===0?'<div class="between"><button class="link" data-go="reset">Forgot password?</button><button class="link" data-go="magic">Use a sign-in link</button></div>':''),['Sign in','Create account','Send reset link','Send sign-in link'][s],s>1?'confirm':'home','Preview only. No credentials are collected and no emails are sent.')
 }
 case 'confirm':return page('Check your email',stack(note('Open the link sent to asha@example.com. If you opened it on a different device, confirm your email address.')+field('Confirm email','asha@example.com')+btn('Continue','home')+btn('Back to sign in','welcome','','secondary')))
 }
}

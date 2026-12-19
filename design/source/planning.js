const holdings=[['Shield','Emergency savings','Savings',75000,'mint'],['TrendingUp','Monthly SIP','Mutual fund',100000,'purple'],['Landmark','Bank fixed deposit','FD / RD',50000,'peach']]
let monthly=5000,draft=5000,budgetIndex=1
const limits=[4500,10000,5000]
function bars(pc,tone='purple'){
 return `<div class="track ${tone}"><div class="fill" style="width:${Math.min(pc,100)}%"></div></div>`
}
function forecast(n,m=monthly){
 const l=Math.log1p(.07/4)/3
 return 25000+Math.round(m*100*Math.expm1(n*l)/Math.expm1(l)*Math.exp(l))/100
}
function chart(){
 const pos=i=>[7+30.6*i,(131-forecast(i)/130000*127).toFixed(1)]
 const points=Array.from({length:11},(_,i)=>pos(i))
 const d='M'+points.map(p=>p.join(',')).join(' L')
 return `<svg viewBox="0 0 320 156" style="width:100%" role="img" aria-label="Forecast from ${money(25000)} now to ${money(forecast(10))} in September 2027">
 <defs><linearGradient id="area" x2="0" y2="1"><stop stop-color="var(--accent)" stop-opacity=".34"/><stop offset="1" stop-color="var(--accent)" stop-opacity=".01"/></linearGradient></defs>
 <g fill="var(--muted)" font-family="Buddy" font-size="11.5"><text x="6" y="10">${money(120000)} target</text><text x="6" y="149">Now</text><text x="123" y="149" text-anchor="middle">Mar</text><text x="218" y="149" text-anchor="middle">Jun</text><text x="314" y="149" text-anchor="end">Sep ’27</text></g>
 <path d="M7 15H313" stroke="var(--muted)" stroke-dasharray="5 5"/><path d="M7 73H313M7 130H313" stroke="var(--line)"/>
 <path d="${d}V130H7Z" fill="url(#area)"/><path class="stroke" pathLength="1" d="${d}" stroke-dasharray="1" stroke-width="3.5" stroke="var(--accent)" stroke-linecap="round" fill="none"/>
 ${[0,4,7,10].map(i=>`<circle cx="${pos(i)[0]}" cy="${pos(i)[1]}" r="4.5" fill="var(--surface)" stroke="var(--accent)" stroke-width="3"/>`).join('')}
 </svg>`
}
function ring(){
 let total=0
 return `<div class="donut"><svg width="124" height="124" viewBox="0 0 124 124" aria-hidden="true"><g transform="rotate(-90 62 62)">${holdings.map(h=>{
 const size=h[3]/225000*100,start=total;total+=size
 return `<circle class="${h[4]}" cx="62" cy="62" r="51" fill="none" stroke="var(--bar)" stroke-width="17" pathLength="100" stroke-dasharray="${size-1.35} 100" stroke-dashoffset="${-start}"/>`
 }).join('')}</g></svg><span>${icon('Landmark',29)}</span></div>`
}
function planning(k){
 const v=forecast(10),gap=Math.max(0,Math.round((120000-v)*100)/100)
 const h=holdings[editedHolding],categoryTotals=cats.map(c=>spent(records.filter(r=>r[2]===c[1])))
 const [ic,label,tone]=cats[budgetIndex]
 const budgetTotal=categoryTotals.slice(0,3).reduce((a,b)=>a+b,0)
 const target='Family emergency fund',expected='Estimate for Sep 2027'
 const preview=m=>stack(pair('Linked savings',money(25000))+pair('10 deposits',money(m*10))+pair('Estimated interest',money(+(forecast(10,m)-m*10-25000).toFixed(2)))+'<hr>'+pair('Projected balance',money(forecast(10,m))))
 const budgetCard=i=>{
 const used=categoryTotals[i],limit=limits[i], [n,label,t]=cats[i]
 return `<button class="budgetrow" data-go="budget:${i}"><span class="line"><i class="tile ${t}">${icon(n)}</i><b class="grow">${label}</b><b>${Math.round(100*used/limit)}%</b></span>${bars(100*used/limit,t)}<span class="between small muted"><span>${money(used)} of ${money(limit)}</span><span>${money(Math.abs(limit-used))} ${used>limit?'over':'left'}</span></span></button>`
 }
 switch(k){
 case 'savings':return page('Savings',`<div class="panel between"><div class="grow"><div class="muted">Recorded value</div><div class="amount" style="margin:7px 0;font-size:clamp(26px,8vw,34px)">${money(225000)}</div><span class="small muted">As of 13 Dec 2026</span></div>${ring()}</div>
 ${section('Your holdings','Add','newHolding')}
 ${group(holdings.map(([n,title,kind,v,t],i)=>row(n,title,kind+' · 13 Dec','holding:'+i,money(v),t)).join(''))}
 ${section('Goals','FinVision','vision')}
 <button data-go="vision" class="goaltile"><span class="between"><b>${target}</b>${icon('ArrowRight')}</span><span class="small">${money(25000)} saved of ${money(120000)}</span>${bars(100*25000/120000)}<span class="small">Target · Sep 2027</span></button>${note('Update values when you check your balances. Savings stay separate from monthly spending.')}`,'',topBtn('Plus','newHolding','Add a holding'))
 case 'holding':case 'newHolding':return page(k==='holding'?'Update value':'Add a holding',stack(field('Name',k==='holding'?h[1]:'Travel fund',h[0])+field('Latest value',k==='holding'?money(h[3]):money(15000),'Rupee')+field('Type',k==='holding'?h[2]:'Savings','Landmark')+field('As of','Today, 13 Dec','CalendarDays')+note('Recording a value won’t change your monthly income or expenses.')+btn('Save value','savings')))
 case 'vision':return page('FinVision',`<div class="stack"><div class="between"><h2>${target}</h2>${topBtn('Pencil','goal','Edit goal')}</div>
 <div class="panel stack"><div><p class="muted">${expected}</p><div class="amount" style="margin-top:5px">${money(v)}</div></div>${chart()}
 <div class="between"><span class="tag ${gap?'peach':'mint'}">${gap?money(gap)+' gap':'Target covered'}</span><button class="link" data-go="projection">Projection ${icon('ChevronRight',16)}</button></div></div>
 <div class="stack" style="padding:5px">${pair('Linked savings',money(25000))+pair('Planned deposits',money(monthly*10))+pair('Estimated interest',money(+(v-25000-monthly*10).toFixed(2)))}</div>
 ${btn('Adjust monthly deposit','rd','SlidersHorizontal')}
 ${note(gap?'An extra '+money(Math.ceil(gap*100/10)/100)+' each month would cover this estimated gap before any extra interest.':'Projection based on your assumed rate. Actual returns may vary.','Lightbulb')}</div>
 ${section('Your plan','Add goal','newGoal')+group(row('Repeat2','Family recurring deposit','10 months · 7% assumed','rd',money(monthly))+row('Plus','Add SIP','Plan a monthly investment','sip')+row('Layers','Review existing plan','Personal profile','transfer'))}`,'savings',topBtn('Plus','newGoal','New goal'))
 case 'projection':return page('Projection',stack(card(stack('<h3>'+target+'</h3>'+chart()),'purple')+preview(monthly)+section('Balance by month')+['Dec 2026','Jan 2027','Feb 2027','Mar 2027','Apr 2027','May 2027','Jun 2027','Jul 2027','Aug 2027','Sep 2027'].map((s,i)=>pair(s,money(forecast(i+1)))).join('')+note('The projection assumes a deposit at the start of each month. Actual returns can differ.')))
 case 'rd':return page('Recurring deposit',stack(`<div class="panel stack"><div class="center muted">Monthly deposit</div><div class="between">${topBtn('ChevronLeft','decrease','Reduce deposit')}<div class="amount">${money(draft)}</div>${topBtn('ChevronRight','increase','Increase deposit')}</div>
 <div class="between">${[5000,7500,9500].map(n=>chip(money(n),'draft:'+n,n===draft)).join('')}</div></div>
 ${field('Goal',target,'Target')}<div class="line">${field('First month','Dec 2026')+field('Instalments','10')+field('Est. rate','7% p.a.')}</div>
 ${card(preview(draft),'purple')}${note('Assumes quarterly compounding. This changes your forecast only.','CircleHelp')}${btn('Update forecast','updateForecast','Check')}`))
 case 'goal':case 'newGoal':return page(k==='goal'?'Goal details':'New goal',stack(field('Name',k==='goal'?target:'School fees','Target')+field('Target amount',money(120000),'Rupee')+field('Target month',k==='goal'?'Sep 2027':'May 2028','CalendarDays')+section('Link savings')+card(stack(pair('Bank fixed deposit',money(50000))+bars(50)+pair('Allocated · 50%',money(25000))))+btn('Save goal','vision')+btn('Add a contribution','rd','','secondary')))
 case 'sip':return page('Monthly SIP',stack(field('Goal',target,'Target')+field('Contribution','₹2,000 / month','TrendingUp')+field('Start month','Dec 2026','CalendarDays')+field('Annual growth estimate','8%')+field('Already in your balance','No earlier instalments')+note('Check earlier instalments against the balance date to avoid including them twice.')+btn('Save plan','vision')))
 case 'transfer':return page('Review plan',stack(card('<h2>Existing FinVision plan</h2><p>Personal profile · 1 goal</p>','purple')+row('Education','School fees','Target · May 2028','',money(120000),'blue')+note('Review the linked savings and deposit dates before bringing this plan into your personal profile.')+btn('Bring in plan','toast:Transfer preview')+btn('Keep separate','vision','','secondary')))
 case 'pilot':return page('FinVision','<div class="empty"><span class="tile">'+icon('Target')+'</span><h2>Planning is paused</h2><p class="muted">You can still review and update the values you’ve recorded in Savings.</p>'+btn('View savings','savings')+'</div>')
 case 'overview':{
 const sum=spent(),prev=10600,biggest=records.slice().sort((a,b)=>b[3]-a[3])[0],sorted=[0,1,2,3].sort((a,b)=>categoryTotals[b]-categoryTotals[a])
 const daySums=Array.from({length:13},(_,i)=>spent(records.filter(r=>r[4]===i+1)))
 return page('Overview',`<div class="panel"><div class="between"><span class="muted">1 – 13 December</span><span class="tag ${sum>prev?'peach':'mint'}">${sum>prev?'+':'−'}${money(Math.abs(sum-prev))} vs Nov</span></div><div class="amount" style="margin-top:9px">${money(sum)}</div>
 <div class="plot">${daySums.map((v,i)=>`<div class="barcol"><span class="bar" style="height:${v?Math.max(8,90*v/Math.max(...daySums)):4}%;background:${v?'var(--accent)':'var(--line)'}"></span><small>${i+1}</small></div>`).join('')}</div></div>
 <div style="margin:15px 0" class="stack">${pair('Daily average',money(+(sum/13).toFixed(2)))+pair('Largest expense',money(biggest?.[3]||0))+pair('Top category',cats[sorted[0]][1])}</div>
 ${section('By category','Budgets','budgets')+group(sorted.map(i=>row(cats[i][0],cats[i][1],Math.round(categoryTotals[i]/sum*100)+'% of spending','catLedger:'+i,money(categoryTotals[i]),cats[i][2])).join(''))}${note('Compares the first 13 days of each month.')}`)
 }
 case 'budgets':return page('Budgets',card(stack('<span>Left in December budgets</span><div class="amount">'+money(19500-budgetTotal)+'</div>'+bars(budgetTotal/195,'mint')+pair('Spent '+money(budgetTotal),'of '+money(19500))),'mint')+section('Category limits','Add','newBudget')+[1,2,0].map(budgetCard).join('')+note('Only expenses in budgeted categories count towards these limits.'))
 case 'budget':case 'newBudget':return page(k==='budget'?label:'New budget',stack(field('Category',k==='budget'?label:'Healthcare',k==='budget'?ic:'Health')+field('Monthly limit',k==='budget'?money(limits[budgetIndex]):money(3000),'Wallet')+field('Month','December 2026','CalendarDays')+(k==='budget'?card(stack(pair('Spent',money(categoryTotals[budgetIndex]))+bars(100*categoryTotals[budgetIndex]/limits[budgetIndex],tone)+btn('See expenses','catLedger:'+budgetIndex,'ReceiptText','secondary'))):note('Set a monthly limit for this category.'))+btn('Save limit','budgets')))
 }
}
function handlePlan(t,a,v){
 if(['holding','budget'].includes(a)&&v!==undefined){if(a==='holding')editedHolding=+v;else budgetIndex=+v;historyStack.push(current);show(a);return true}
 if(a==='catLedger'){filter=+v;historyStack.push(current);q='';show('expenses');return true}
 if(a==='rd')draft=monthly
 if(['draft','increase','decrease'].includes(a)){draft=a==='draft'?+v:Math.min(9500,Math.max(500,draft+(a==='increase'?500:-500)));show('rd',{instant:true});animate(scene.lastElementChild.querySelector('.amount'),[{scale:'.89'},{scale:'1.05',offset:.65},{scale:'1'}],330);return true}
 if(a==='updateForecast'){monthly=draft;historyStack=['savings'];show('vision');notice('Forecast updated');return true}
 return false
}
